package mod.chiselsandbits.retro.client;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.api.multistate.accessor.IAreaAccessor;
import mod.chiselsandbits.api.multistate.accessor.IStateEntryInfo;
import mod.chiselsandbits.blockinformation.BlockInformation;
import mod.chiselsandbits.client.culling.ICullTest;
import mod.chiselsandbits.client.model.baked.chiseled.ChiselRenderType;
import mod.chiselsandbits.client.model.baked.chiseled.ChiseledBlockModelBuilder;
import mod.chiselsandbits.client.util.QuadGenerationUtils;
import mod.chiselsandbits.retro.fine.BlockInformationIds;
import mod.chiselsandbits.retro.fine.FineCells;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Chisels &amp; Bits Retro: quads of the split cells of a block (the 1/16 mesher skips them). Faces are found per fine
 * bit, then merged per plane into rectangles (greedy). Faces on the block border go to the cull face lists like the
 * 1/16 edge faces.
 */
public final class FineMesher
{
    private FineMesher()
    {
    }

    public static void mesh(
      final ChiseledBlockModelBuilder builder,
      final IAreaAccessor accessor,
      final FineCells fine,
      final ChiselRenderType renderType,
      final Function<Vec3, IBlockInformation> neighborStateSupplier,
      final long seed)
    {
        final int sub = fine.getSubdivision();
        final int r = 16 * sub;
        final ICullTest test = renderType.getTest();

        // 1/16 states of the block, by cell index.
        final int[] coarse = new int[FineCells.CELLS];
        accessor.stream().forEach(entry -> {
            final Vec3 p = entry.getStartPoint().scale(16);
            final int c = FineCells.cellIndex((int) Math.round(p.x), (int) Math.round(p.y), (int) Math.round(p.z));
            if (c >= 0 && c < FineCells.CELLS)
            {
                coarse[c] = BlockInformationIds.id(entry.getBlockInformation());
            }
        });

        final Map<Long, int[]> planes = new HashMap<>();
        final Map<Long, IBlockInformation> outside = new HashMap<>();
        final Direction[] directions = Direction.values();
        final Entry entry = new Entry();

        fine.forEachSplitCell(cell -> {
            final int bx = FineCells.cellX(cell) * sub, by = FineCells.cellY(cell) * sub, bz = FineCells.cellZ(cell) * sub;
            for (int lx = 0; lx < sub; lx++)
            {
                for (int ly = 0; ly < sub; ly++)
                {
                    for (int lz = 0; lz < sub; lz++)
                    {
                        final int id = fine.getInCell(cell, lx, ly, lz);
                        if (id == 0)
                        {
                            continue;
                        }

                        final IBlockInformation information = BlockInformationIds.get(id);
                        if (!renderType.isRequiredForRendering(information))
                        {
                            continue;
                        }

                        final int gx = bx + lx, gy = by + ly, gz = bz + lz;
                        entry.set(information, gx, gy, gz, r);

                        for (final Direction d : directions)
                        {
                            final int nx = gx + d.getStepX(), ny = gy + d.getStepY(), nz = gz + d.getStepZ();
                            final IBlockInformation neighbor;
                            if (nx < 0 || ny < 0 || nz < 0 || nx >= r || ny >= r || nz >= r)
                            {
                                final long key = ((long) d.ordinal() << 40) | ((long) Math.floorDiv(nx, sub) + 32 << 20) | ((long) Math.floorDiv(ny, sub) + 32 << 10) | (Math.floorDiv(nz, sub) + 32);
                                neighbor = outside.computeIfAbsent(key, k -> {
                                    final IBlockInformation n = neighborStateSupplier.apply(new Vec3((nx + 0.5) / r, (ny + 0.5) / r, (nz + 0.5) / r));
                                    return n == null ? BlockInformation.AIR : n;
                                });
                            }
                            else
                            {
                                final int nc = FineCells.cellIndex(nx / sub, ny / sub, nz / sub);
                                final int nid = fine.isSplit(nc) ? fine.getInCell(nc, nx % sub, ny % sub, nz % sub) : coarse[nc];
                                neighbor = BlockInformationIds.get(nid);
                            }

                            if (!test.isVisible(entry, neighbor, d))
                            {
                                continue;
                            }

                            final int axis = d.getAxis().ordinal();
                            final int g = axis == 0 ? gx : axis == 1 ? gy : gz;
                            final int plane = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? g + 1 : g;
                            final int u = axis == 0 ? gy : gx;
                            final int v = axis == 2 ? gy : gz;
                            final long planeKey = ((long) d.ordinal() << 16) | plane;
                            planes.computeIfAbsent(planeKey, k -> new int[r * r])[u * r + v] = id;
                        }
                    }
                }
            }
        });

        planes.forEach((planeKey, mask) -> {
            final Direction d = directions[(int) (planeKey >> 16)];
            final int plane = (int) (planeKey & 0xffff);
            final boolean edge = plane == 0 || plane == r;
            final List<BakedQuad> target = builder.getList(edge ? d : null);
            greedy(mask, r, (u0, v0, u1, v1, id) -> {
                final int axis = d.getAxis().ordinal();
                final float p = plane / (float) r;
                final float a0 = u0 / (float) r, a1 = u1 / (float) r, b0 = v0 / (float) r, b1 = v1 / (float) r;
                final Vector3f from, to;
                if (axis == 0)
                {
                    from = new Vector3f(p, a0, b0);
                    to = new Vector3f(p, a1, b1);
                }
                else if (axis == 1)
                {
                    from = new Vector3f(a0, p, b0);
                    to = new Vector3f(a1, p, b1);
                }
                else
                {
                    from = new Vector3f(a0, b0, p);
                    to = new Vector3f(a1, b1, p);
                }
                QuadGenerationUtils.generateQuads(target, seed, renderType.layer, BlockInformationIds.get(id), d, from, to);
            });
        });
    }

    private interface RectConsumer
    {
        void accept(int u0, int v0, int u1, int v1, int id);
    }

    /**
     * Greedy rectangles of equal ids, mask[u * r + v]; consumes the mask.
     */
    private static void greedy(final int[] mask, final int r, final RectConsumer consumer)
    {
        for (int u = 0; u < r; u++)
        {
            for (int v = 0; v < r; )
            {
                final int id = mask[u * r + v];
                if (id == 0)
                {
                    v++;
                    continue;
                }

                int w = 1;
                while (v + w < r && mask[u * r + v + w] == id)
                {
                    w++;
                }

                int h = 1;
                outer:
                while (u + h < r)
                {
                    for (int k = 0; k < w; k++)
                    {
                        if (mask[(u + h) * r + v + k] != id)
                        {
                            break outer;
                        }
                    }
                    h++;
                }

                for (int du = 0; du < h; du++)
                {
                    for (int k = 0; k < w; k++)
                    {
                        mask[(u + du) * r + v + k] = 0;
                    }
                }

                consumer.accept(u, v, u + h, v + w, id);
                v += w;
            }
        }
    }

    private static final class Entry implements IStateEntryInfo
    {
        private IBlockInformation information;
        private Vec3              start;
        private Vec3              end;

        void set(final IBlockInformation information, final int x, final int y, final int z, final int r)
        {
            this.information = information;
            this.start = new Vec3(x / (double) r, y / (double) r, z / (double) r);
            this.end = new Vec3((x + 1) / (double) r, (y + 1) / (double) r, (z + 1) / (double) r);
        }

        @Override
        public @NotNull IBlockInformation getBlockInformation()
        {
            return information;
        }

        @Override
        public @NotNull Vec3 getStartPoint()
        {
            return start;
        }

        @Override
        public @NotNull Vec3 getEndPoint()
        {
            return end;
        }
    }
}
