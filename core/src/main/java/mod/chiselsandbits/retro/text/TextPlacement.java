package mod.chiselsandbits.retro.text;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.api.change.IChangeTrackerManager;
import mod.chiselsandbits.api.chiseling.conversion.IConversionManager;
import mod.chiselsandbits.api.chiseling.eligibility.IEligibilityManager;
import mod.chiselsandbits.api.inventory.bit.IBitInventory;
import mod.chiselsandbits.api.inventory.management.IBitInventoryManager;
import mod.chiselsandbits.api.multistate.snapshot.IMultiStateSnapshot;
import mod.chiselsandbits.api.util.IBatchMutation;
import mod.chiselsandbits.block.entities.ChiseledBlockEntity;
import mod.chiselsandbits.blockinformation.BlockInformation;
import mod.chiselsandbits.multistate.mutator.ChiselAdaptingWorldMutator;
import mod.chiselsandbits.retro.RetroConfig;
import mod.chiselsandbits.retro.fine.BlockInformationIds;
import mod.chiselsandbits.retro.fine.FineTransforms;
import mod.chiselsandbits.retro.fine.RetroVoxel;
import mod.chiselsandbits.utils.BitInventoryUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Chisels &amp; Bits Retro: where and how a text template goes, the same on client (ghost, checks) and server.
 * <p>
 * On a wall the text faces out of the clicked side, upright. On a floor or ceiling it lies flat, its top pointing where
 * the player looks. It is centred left / right on the clicked block. Sneaking lines it up with the 1/16 bit under the
 * cursor instead of the block.
 */
public final class TextPlacement
{
    /**
     * row major 3x3: canonical text axes to world axes.
     */
    public final int[]        matrix;
    public final BlockPos[]   positions;
    public final boolean      engrave;
    /**
     * shift in 1/16 bits (sneak placement), world axes.
     */
    public final int[]        bitOffset;
    /**
     * the contents for each position, set by {@link #resolve}.
     */
    public final RetroVoxel[] voxels;

    private TextPlacement(final int[] matrix, final BlockPos[] positions, final boolean engrave, final int[] bitOffset, final RetroVoxel[] voxels)
    {
        this.matrix = matrix;
        this.positions = positions;
        this.engrave = engrave;
        this.bitOffset = bitOffset;
        this.voxels = voxels;
    }

    private static int[] vec(final Direction f)
    {
        return new int[] {f.getStepX(), f.getStepY(), f.getStepZ()};
    }

    private static int[] cross(final int[] a, final int[] b)
    {
        return new int[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /**
     * @param hit  the clicked point inside the clicked block (0 - 1).
     * @param fine sneaking: line the text up with the bit under the cursor instead of the block.
     */
    public static TextPlacement compute(final TextTemplate t, final BlockPos click, final Direction face, final float yaw, final boolean fine, final Vec3 hit)
    {
        final Direction looking = Direction.from2DDataValue(Mth.floor(yaw * 4.0f / 360.0f + 0.5) & 3);

        final int[] out = vec(face);
        final int[] up = face.getAxis() == Direction.Axis.Y ? vec(looking) : new int[] {0, 1, 0};
        final int[] right = cross(up, out);

        final int[] m = new int[9];
        for (int r = 0; r < 3; r++)
        {
            m[r * 3] = right[r];
            m[r * 3 + 1] = up[r];
            m[r * 3 + 2] = out[r];
        }

        // engraving goes into the clicked block (its front layer is the last z block of the template), everything
        // else in front of it.
        final int bx = t.engrave ? click.getX() : click.getX() + out[0];
        final int by = t.engrave ? click.getY() : click.getY() + out[1];
        final int bz = t.engrave ? click.getZ() : click.getZ() + out[2];
        final int zShift = t.engrave ? 1 - t.sizeZ : 0;
        final int shift = t.sizeX / 2;

        final BlockPos[] pos = new BlockPos[t.blockCount()];
        for (int z = 0; z < t.sizeZ; z++)
        {
            for (int y = 0; y < t.sizeY; y++)
            {
                for (int x = 0; x < t.sizeX; x++)
                {
                    final int i = x - shift;
                    final int k = z + zShift;
                    pos[t.index(x, y, z)] = new BlockPos(
                      bx + i * right[0] + y * up[0] + k * out[0],
                      by + i * right[1] + y * up[1] + k * out[1],
                      bz + i * right[2] + y * up[2] + k * out[2]);
                }
            }
        }

        // sneaking: centre left / right on the bit under the cursor, bottom at it.
        final int[] off = new int[3];
        if (fine)
        {
            final int[] h = new int[] {bit(hit.x), bit(hit.y), bit(hit.z)};
            final int dr = along(right, h) - 8;
            final int du = along(up, h);
            for (int c = 0; c < 3; c++)
            {
                off[c] = dr * right[c] + du * up[c];
            }
        }

        return new TextPlacement(m, pos, t.engrave, off, null);
    }

    private static int bit(final double hit)
    {
        return Math.max(0, Math.min(15, (int) Math.floor(hit * 16)));
    }

    private static int along(final int[] axis, final int[] hit)
    {
        for (int c = 0; c < 3; c++)
        {
            if (axis[c] != 0)
            {
                return axis[c] > 0 ? hit[c] : 15 - hit[c];
            }
        }
        return 0;
    }

    /**
     * Final positions and contents: the turned blocks, shifted by the sneak offset. A shifted block spreads over up to
     * 8 blocks, pieces landing in the same block are merged (fine detail moves with its cells).
     */
    public TextPlacement resolve(final RetroVoxel[] turned)
    {
        if (bitOffset[0] == 0 && bitOffset[1] == 0 && bitOffset[2] == 0)
        {
            return new TextPlacement(matrix, positions, engrave, bitOffset, turned);
        }

        final int[] whole = new int[3], rem = new int[3];
        for (int c = 0; c < 3; c++)
        {
            whole[c] = Math.floorDiv(bitOffset[c], 16);
            rem[c] = Math.floorMod(bitOffset[c], 16);
        }

        final LinkedHashMap<BlockPos, RetroVoxel> acc = new LinkedHashMap<>();
        for (int i = 0; i < turned.length; i++)
        {
            if (turned[i] == null)
            {
                continue;
            }

            final BlockPos p = positions[i];
            for (int cx = 0; cx <= (rem[0] > 0 ? 1 : 0); cx++)
            {
                for (int cy = 0; cy <= (rem[1] > 0 ? 1 : 0); cy++)
                {
                    for (int cz = 0; cz <= (rem[2] > 0 ? 1 : 0); cz++)
                    {
                        final RetroVoxel piece = turned[i].offset(rem[0] - 16 * cx, rem[1] - 16 * cy, rem[2] - 16 * cz);
                        if (piece.isEmpty())
                        {
                            continue;
                        }

                        final BlockPos at = new BlockPos(p.getX() + whole[0] + cx, p.getY() + whole[1] + cy, p.getZ() + whole[2] + cz);
                        final RetroVoxel had = acc.get(at);
                        acc.put(at, had == null ? piece : had.merge(piece));
                    }
                }
            }
        }

        return new TextPlacement(matrix, acc.keySet().toArray(new BlockPos[0]), engrave, bitOffset, acc.values().toArray(new RetroVoxel[0]));
    }

    /**
     * The template's blocks turned to this placement, cached by the caller.
     */
    public RetroVoxel[] turnedVoxels(final TextTemplate t)
    {
        final RetroVoxel[] out = new RetroVoxel[t.blockCount()];
        final boolean identity = FineTransforms.isIdentity(matrix);
        for (int i = 0; i < out.length; i++)
        {
            final RetroVoxel v = t.voxel(i);
            out[i] = v == null ? null : identity ? v : v.transformed(matrix);
        }
        return out;
    }

    private static boolean isFineLocked(final BlockEntity blockEntity)
    {
        return blockEntity instanceof final ChiseledBlockEntity chiseled && chiseled.getRetroFineCells() != null && !RetroConfig.fineEnabled();
    }

    /**
     * @return null when every block fits, else a translation key saying why not.
     */
    public String check(final Level level, final Player player)
    {
        for (int i = 0; i < voxels.length; i++)
        {
            if (voxels[i] == null)
            {
                continue;
            }

            final BlockPos p = positions[i];
            if (p.getY() < level.getMinBuildHeight() || p.getY() >= level.getMaxBuildHeight())
            {
                return "mod.chiselsandbits.retro.text.outOfWorld";
            }

            if (!level.mayInteract(player, p) || !player.mayUseItemAt(p, Direction.UP, ItemStack.EMPTY))
            {
                return "mod.chiselsandbits.retro.text.protected";
            }

            final BlockState state = level.getBlockState(p);
            final BlockEntity blockEntity = level.getBlockEntity(p);

            if (engrave)
            {
                // air: nothing to carve there. chiseled or chiselable: fine.
                if (state.isAir())
                {
                    continue;
                }

                if (blockEntity instanceof ChiseledBlockEntity)
                {
                    if (isFineLocked(blockEntity))
                    {
                        return "mod.chiselsandbits.retro.fineLocked";
                    }
                    continue;
                }

                if (IEligibilityManager.getInstance().canBeChiseled(new BlockInformation(state, Optional.empty())))
                {
                    continue;
                }

                return "mod.chiselsandbits.retro.text.cannotEngrave";
            }

            if (state.canBeReplaced())
            {
                continue;
            }

            if (blockEntity instanceof final ChiseledBlockEntity chiseled)
            {
                if (!isFineLocked(blockEntity) && chiseled.retroVoxel().canMerge(voxels[i]))
                {
                    continue;
                }
            }

            return "mod.chiselsandbits.retro.text.blocked";
        }

        return null;
    }

    /**
     * Places everything (call {@link #check} first). Survival players pay the bits from their inventory and bags. One
     * undo step for the whole text.
     *
     * @return null on success, else a translation key saying why not.
     */
    public String place(final Level level, final Player player, final TextTemplate t)
    {
        if (!player.isCreative() && t.subdivision > 1)
        {
            return "mod.chiselsandbits.retro.text.creativeOnly";
        }

        if (engrave)
        {
            return engrave(level, player);
        }

        if (!player.isCreative())
        {
            final Map<Integer, Integer> cost = t.bitCost();
            final IBitInventory inventory = IBitInventoryManager.getInstance().create(player);
            for (final Map.Entry<Integer, Integer> e : cost.entrySet())
            {
                if (!inventory.canExtract(BlockInformationIds.get(e.getKey()), e.getValue()))
                {
                    return "mod.chiselsandbits.retro.text.notEnoughBits";
                }
            }
            if (!level.isClientSide())
            {
                for (final Map.Entry<Integer, Integer> e : cost.entrySet())
                {
                    inventory.extract(BlockInformationIds.get(e.getKey()), e.getValue());
                }
            }
        }

        final Map<BlockPos, IMultiStateSnapshot> before = snapshots(level);
        for (int i = 0; i < voxels.length; i++)
        {
            final RetroVoxel v = voxels[i];
            if (v == null)
            {
                continue;
            }

            final BlockPos p = positions[i];
            if (level.getBlockEntity(p) instanceof final ChiseledBlockEntity chiseled)
            {
                chiseled.retroSetVoxel(chiseled.retroVoxel().merge(v));
                continue;
            }

            final IBlockInformation main = BlockInformationIds.get(v.mainState());
            final Optional<Block> chiseledBlock = IConversionManager.getInstance().getChiseledVariantOf(main.isAir() ? Blocks.STONE.defaultBlockState() : main.getBlockState());
            if (chiseledBlock.isEmpty())
            {
                continue;
            }

            level.setBlock(p, chiseledBlock.get().defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(p) instanceof final ChiseledBlockEntity chiseled)
            {
                chiseled.retroSetVoxel(v);
            }
        }

        track(level, player, before);
        return null;
    }

    /**
     * Removes the letter shape from what is there. Survival players get the removed bits back.
     */
    private String engrave(final Level level, final Player player)
    {
        final Map<Integer, Integer> removed = new HashMap<>();
        final Map<BlockPos, IMultiStateSnapshot> before = snapshots(level);

        for (int i = 0; i < voxels.length; i++)
        {
            if (voxels[i] == null)
            {
                continue;
            }

            final BlockPos p = positions[i];
            final BlockState state = level.getBlockState(p);
            if (state.isAir())
            {
                continue;
            }

            BlockInformation convertFrom = null;
            if (!(level.getBlockEntity(p) instanceof ChiseledBlockEntity))
            {
                final BlockInformation information = new BlockInformation(state, Optional.empty());
                if (!IEligibilityManager.getInstance().canBeChiseled(information))
                {
                    continue;
                }

                final Optional<Block> chiseledBlock = IConversionManager.getInstance().getChiseledVariantOf(state);
                if (chiseledBlock.isEmpty())
                {
                    continue;
                }

                level.setBlock(p, chiseledBlock.get().defaultBlockState(), Block.UPDATE_ALL);
                convertFrom = information;
            }

            if (!(level.getBlockEntity(p) instanceof final ChiseledBlockEntity chiseled))
            {
                continue;
            }

            // one batch: a freshly converted block is a full block until the letters are cut out of it, which
            // would turn it straight back into the plain block.
            try (IBatchMutation ignored = chiseled.batch())
            {
                if (convertFrom != null)
                {
                    chiseled.initializeWith(convertFrom);
                }

                final RetroVoxel had = chiseled.retroVoxel();
                final RetroVoxel after = had.subtract(voxels[i]);
                final Map<Integer, Integer> left = after.counts();
                had.counts().forEach((s, count) -> {
                    final int gone = count - left.getOrDefault(s, 0);
                    if (gone > 0)
                    {
                        removed.merge(s, gone, Integer::sum);
                    }
                });
                chiseled.retroSetVoxel(after);
            }
        }

        track(level, player, before);

        if (!player.isCreative() && !level.isClientSide())
        {
            removed.forEach((s, count) -> BitInventoryUtils.insertIntoOrSpawn(player, BlockInformationIds.get(s), count));
        }

        return null;
    }

    private Map<BlockPos, IMultiStateSnapshot> snapshots(final Level level)
    {
        final Map<BlockPos, IMultiStateSnapshot> out = new LinkedHashMap<>();
        for (int i = 0; i < positions.length; i++)
        {
            if (voxels[i] != null)
            {
                out.put(positions[i], new ChiselAdaptingWorldMutator(level, positions[i]).createSnapshot());
            }
        }
        return out;
    }

    private void track(final Level level, final Player player, final Map<BlockPos, IMultiStateSnapshot> before)
    {
        if (level.isClientSide())
        {
            return;
        }

        IChangeTrackerManager.getInstance().getChangeTracker(player).onBlocksUpdated(before, snapshots(level));
    }
}
