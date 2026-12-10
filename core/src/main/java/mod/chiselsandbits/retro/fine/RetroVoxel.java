package mod.chiselsandbits.retro.fine;

import mod.chiselsandbits.api.block.storage.IStateEntryStorage;
import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.block.entities.storage.SimpleStateEntryStorage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Chisels &amp; Bits Retro: the contents of one block outside the world (text templates): 1/16 states plus fine cells,
 * with the operations of the Retro VoxelBlob (turn, shift, merge, subtract).
 * <p>
 * States are {@link BlockInformationIds} ids, cells are indexed x * 256 + y * 16 + z. The 1/16 state of a split cell is
 * its main state (most common non air bit), like in the block storage.
 */
public final class RetroVoxel
{
    public final int[]     coarse;
    public       FineCells fine;

    public RetroVoxel()
    {
        this.coarse = new int[FineCells.CELLS];
    }

    private RetroVoxel(final int[] coarse, final FineCells fine)
    {
        this.coarse = coarse;
        this.fine = fine;
    }

    public RetroVoxel copy()
    {
        return new RetroVoxel(coarse.clone(), fine == null ? null : fine.copy());
    }

    public static RetroVoxel fromStorage(final IStateEntryStorage storage)
    {
        final RetroVoxel out = new RetroVoxel();
        for (int x = 0; x < 16; x++)
        {
            for (int y = 0; y < 16; y++)
            {
                for (int z = 0; z < 16; z++)
                {
                    out.coarse[FineCells.cellIndex(x, y, z)] = BlockInformationIds.id(storage.getBlockInformation(x, y, z));
                }
            }
        }

        if (storage instanceof final SimpleStateEntryStorage simple && simple.getFineCells() != null)
        {
            out.fine = simple.getFineCells().copy();
        }
        return out;
    }

    public SimpleStateEntryStorage toStorage()
    {
        final SimpleStateEntryStorage storage = new SimpleStateEntryStorage(16);
        for (int c = 0; c < FineCells.CELLS; c++)
        {
            if (coarse[c] != 0)
            {
                storage.setBlockInformation(FineCells.cellX(c), FineCells.cellY(c), FineCells.cellZ(c), BlockInformationIds.get(coarse[c]));
            }
        }

        storage.setFineCells(fine == null ? null : fine.copy());
        return storage;
    }

    public byte[] toBytes()
    {
        try
        {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            NbtIo.writeCompressed(toStorage().serializeNBT(), out);
            return out.toByteArray();
        }
        catch (final IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    public static RetroVoxel fromBytes(final byte[] data) throws IOException
    {
        final CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(data));
        final SimpleStateEntryStorage storage = new SimpleStateEntryStorage(16);
        storage.deserializeNBT(tag);
        return fromStorage(storage);
    }

    public boolean isEmpty()
    {
        for (final int c : coarse)
        {
            if (c != 0)
            {
                return false;
            }
        }
        return true;
    }

    public int getSubdivision()
    {
        return fine == null ? 1 : fine.getSubdivision();
    }

    public int getFineCellCount()
    {
        return fine == null ? 0 : fine.getCount();
    }

    /**
     * Sets a bit at resolution 16 * s. Call {@link #normalize()} when done.
     */
    public void set(final int s, final int fx, final int fy, final int fz, final int state)
    {
        if (s <= 1)
        {
            final int c = FineCells.cellIndex(fx, fy, fz);
            coarse[c] = state;
            if (fine != null)
            {
                fine.removeCell(c);
            }
            return;
        }

        if (fine == null)
        {
            fine = new FineCells(s);
        }
        fine.set(s, fx, fy, fz, state, c -> coarse[c]);
    }

    /**
     * Restores the main states of the split cells and collapses uniform ones.
     */
    public void normalize()
    {
        if (fine == null)
        {
            return;
        }

        final FineCells f = fine;
        final int[] split = splitCells();
        for (final int c : split)
        {
            coarse[c] = f.normalizeCell(c);
        }

        if (f.getCount() == 0)
        {
            fine = null;
        }
        else
        {
            f.compactPalette();
        }
    }

    private int[] splitCells()
    {
        if (fine == null)
        {
            return new int[0];
        }

        final int[] out = new int[fine.getCount()];
        final int[] i = {0};
        fine.forEachSplitCell(c -> out[i[0]++] = c);
        return out;
    }

    /**
     * The bits of a cell at resolution 16 * s (s at least this voxel's subdivision).
     */
    private int[] cellBits(final int c, final int s)
    {
        if (fine != null && fine.isSplit(c))
        {
            return fine.cellStates(c, s);
        }

        final int[] out = new int[s * s * s];
        Arrays.fill(out, coarse[c]);
        return out;
    }

    private boolean isSplit(final int c)
    {
        return fine != null && fine.isSplit(c);
    }

    /**
     * Writes a cell from bits at resolution 16 * s and normalizes it.
     */
    private void putCellBits(final int c, final int s, final int[] bits)
    {
        if (s <= 1)
        {
            coarse[c] = bits[0];
            return;
        }

        if (fine == null)
        {
            fine = new FineCells(s);
        }
        fine.ensureSubdivision(s);
        final int sub = fine.getSubdivision();
        if (sub != s)
        {
            // the voxel is finer: scale the bits up.
            final int f = sub / s;
            final int[] scaled = new int[sub * sub * sub];
            for (int x = 0; x < sub; x++)
            {
                for (int y = 0; y < sub; y++)
                {
                    for (int z = 0; z < sub; z++)
                    {
                        scaled[(x * sub + y) * sub + z] = bits[((x / f) * s + y / f) * s + z / f];
                    }
                }
            }
            fine.putCell(c, scaled);
        }
        else
        {
            fine.putCell(c, bits);
        }

        coarse[c] = fine.normalizeCell(c);
        if (fine.getCount() == 0)
        {
            fine = null;
        }
    }

    /**
     * Turned / mirrored around the block centre.
     */
    public RetroVoxel transformed(final int[] m)
    {
        if (FineTransforms.isIdentity(m))
        {
            return copy();
        }

        final RetroVoxel out = new RetroVoxel();
        for (int c = 0; c < FineCells.CELLS; c++)
        {
            final int x = FineCells.cellX(c), y = FineCells.cellY(c), z = FineCells.cellZ(c);
            out.coarse[FineCells.cellIndex(FineCells.map(m, 0, x, y, z, 16), FineCells.map(m, 1, x, y, z, 16), FineCells.map(m, 2, x, y, z, 16))] = coarse[c];
        }
        out.fine = fine == null ? null : fine.transformed(m);
        return out;
    }

    /**
     * Shifted by whole 1/16 bits (fine detail moves with its cells), bits leaving the block are dropped.
     */
    public RetroVoxel offset(final int dx, final int dy, final int dz)
    {
        final RetroVoxel out = new RetroVoxel();
        final int s = getSubdivision();
        for (int c = 0; c < FineCells.CELLS; c++)
        {
            if (coarse[c] == 0)
            {
                continue;
            }

            final int nx = FineCells.cellX(c) + dx, ny = FineCells.cellY(c) + dy, nz = FineCells.cellZ(c) + dz;
            if (nx < 0 || ny < 0 || nz < 0 || nx >= 16 || ny >= 16 || nz >= 16)
            {
                continue;
            }

            final int n = FineCells.cellIndex(nx, ny, nz);
            out.coarse[n] = coarse[c];
            if (isSplit(c))
            {
                if (out.fine == null)
                {
                    out.fine = new FineCells(s);
                }
                out.fine.putCell(n, fine.cellStates(c, s));
            }
        }
        return out;
    }

    /**
     * @return false when both voxels have a bit at the same place.
     */
    public boolean canMerge(final RetroVoxel other)
    {
        final int s = Math.max(getSubdivision(), other.getSubdivision());
        for (int c = 0; c < FineCells.CELLS; c++)
        {
            if (coarse[c] == 0 || other.coarse[c] == 0)
            {
                continue;
            }

            if (!isSplit(c) && !other.isSplit(c))
            {
                return false;
            }

            final int[] a = cellBits(c, s), b = other.cellBits(c, s);
            for (int i = 0; i < a.length; i++)
            {
                if (a[i] != 0 && b[i] != 0)
                {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * The other voxel's bits added where this one is air.
     */
    public RetroVoxel merge(final RetroVoxel other)
    {
        final RetroVoxel out = copy();
        final int s = Math.max(getSubdivision(), other.getSubdivision());
        for (int c = 0; c < FineCells.CELLS; c++)
        {
            if (other.coarse[c] == 0)
            {
                continue;
            }

            if (coarse[c] == 0 && !other.isSplit(c))
            {
                out.coarse[c] = other.coarse[c];
                if (out.fine != null)
                {
                    out.fine.removeCell(c);
                }
                continue;
            }

            final int[] a = out.cellBits(c, s), b = other.cellBits(c, s);
            for (int i = 0; i < a.length; i++)
            {
                if (a[i] == 0)
                {
                    a[i] = b[i];
                }
            }
            out.putCellBits(c, s, a);
        }
        if (out.fine != null && out.fine.getCount() == 0)
        {
            out.fine = null;
        }
        return out;
    }

    /**
     * This voxel with every bit of the mask removed.
     */
    public RetroVoxel subtract(final RetroVoxel mask)
    {
        final RetroVoxel out = copy();
        final int s = Math.max(getSubdivision(), mask.getSubdivision());
        for (int c = 0; c < FineCells.CELLS; c++)
        {
            if (mask.coarse[c] == 0 || coarse[c] == 0)
            {
                continue;
            }

            if (!mask.isSplit(c))
            {
                out.coarse[c] = 0;
                if (out.fine != null)
                {
                    out.fine.removeCell(c);
                }
                continue;
            }

            final int[] a = out.cellBits(c, s), b = mask.cellBits(c, s);
            for (int i = 0; i < a.length; i++)
            {
                if (b[i] != 0)
                {
                    a[i] = 0;
                }
            }
            out.putCellBits(c, s, a);
        }
        if (out.fine != null && out.fine.getCount() == 0)
        {
            out.fine = null;
        }
        return out;
    }

    /**
     * 1/16 bits per state (a split cell counts as one bit of its main state, like Retro), air left out.
     */
    public Map<Integer, Integer> counts()
    {
        final Map<Integer, Integer> out = new HashMap<>();
        for (final int c : coarse)
        {
            if (c != 0)
            {
                out.merge(c, 1, Integer::sum);
            }
        }
        return out;
    }

    /**
     * The most common state, 0 when empty.
     */
    public int mainState()
    {
        int best = 0, bestCount = 0;
        for (final Map.Entry<Integer, Integer> e : counts().entrySet())
        {
            if (e.getValue() > bestCount)
            {
                best = e.getKey();
                bestCount = e.getValue();
            }
        }
        return best;
    }

    public IBlockInformation information(final int id)
    {
        return BlockInformationIds.get(id);
    }

    /**
     * Every state used, air left out.
     */
    public java.util.Set<Integer> allStates()
    {
        final java.util.Set<Integer> out = new java.util.HashSet<>(counts().keySet());
        if (fine != null)
        {
            for (final int id : fine.usedStates())
            {
                if (id != 0)
                {
                    out.add(id);
                }
            }
        }
        return out;
    }
}
