package mod.chiselsandbits.retro.fine;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.blockinformation.BlockInformation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * Chisels &amp; Bits Retro: fine detail of one block. A 1/16 cell can be split into sub^3 smaller bits
 * (sub 2 / 4 / 8 = 1/32 / 1/64 / 1/128). One subdivision per block, one palette shared by every split cell
 * (same design as the 1.7.10 / 1.12.2 Retro VoxelBlob).
 * <p>
 * The 1/16 storage keeps the cell's main state (its most common non air bit), so statistics, light, collision and
 * every 1/16 reader keep working; a 1/16 write replaces the whole cell.
 * <p>
 * Cells are indexed like the 1/16 storage: x * 256 + y * 16 + z. Bits inside a cell: (lx * sub + ly) * sub + lz.
 * States are {@link BlockInformationIds} ids, 0 = air.
 */
public final class FineCells
{
    public static final int MAX_SUBDIVISION = 8;
    public static final int CELLS           = 4096;
    public static final String NBT_KEY      = "retro_fine";

    private int      sub;
    private byte[][] cells;
    private int      count;
    private int[]    palette;
    private int      paletteSize;

    public FineCells(final int sub)
    {
        if (sub < 2 || sub > MAX_SUBDIVISION || Integer.bitCount(sub) != 1)
        {
            throw new IllegalArgumentException("subdivision " + sub);
        }

        this.sub = sub;
        this.cells = new byte[CELLS][];
        this.palette = new int[8];
        this.paletteSize = 1;
    }

    private FineCells(final FineCells source)
    {
        this.sub = source.sub;
        this.cells = new byte[CELLS][];
        for (int c = 0; c < CELLS; c++)
        {
            if (source.cells[c] != null)
            {
                this.cells[c] = source.cells[c].clone();
            }
        }
        this.count = source.count;
        this.palette = source.palette.clone();
        this.paletteSize = source.paletteSize;
    }

    public static int cellIndex(final int x, final int y, final int z)
    {
        return x * 256 + y * 16 + z;
    }

    public static int cellX(final int cell)
    {
        return cell >> 8;
    }

    public static int cellY(final int cell)
    {
        return (cell >> 4) & 15;
    }

    public static int cellZ(final int cell)
    {
        return cell & 15;
    }

    public FineCells copy()
    {
        return new FineCells(this);
    }

    /**
     * @return 2, 4 or 8.
     */
    public int getSubdivision()
    {
        return sub;
    }

    /**
     * @return how many 1/16 cells are split.
     */
    public int getCount()
    {
        return count;
    }

    public boolean isSplit(final int cell)
    {
        return cells[cell] != null;
    }

    private int local(final int lx, final int ly, final int lz)
    {
        return (lx * sub + ly) * sub + lz;
    }

    /**
     * One bit of a split cell at this block's own subdivision.
     */
    public int getInCell(final int cell, final int lx, final int ly, final int lz)
    {
        return palette[cells[cell][local(lx, ly, lz)] & 0xff];
    }

    /**
     * A bit at resolution 16 * s inside a cell: a finer request reads the bit containing it, a coarser one the first
     * bit of its area.
     *
     * @param coarse the cell's 1/16 state, returned for cells that are not split.
     */
    public int stateInCellAt(final int cell, final int s, final int lx, final int ly, final int lz, final int coarse)
    {
        final byte[] d = cells[cell];
        if (d == null)
        {
            return coarse;
        }

        if (s >= sub)
        {
            final int f = s / sub;
            return palette[d[local(lx / f, ly / f, lz / f)] & 0xff];
        }

        final int f = sub / s;
        return palette[d[local(lx * f, ly * f, lz * f)] & 0xff];
    }

    /**
     * Sets one bit at resolution 16 * s (s 2 - 8), (fx, fy, fz) in [0, 16 * s). Call {@link #normalizeCell(int)} on
     * the touched cell afterwards.
     *
     * @param coarseOfCell the 1/16 state of a cell, used to fill a cell when it is split.
     */
    public void set(final int s, final int fx, final int fy, final int fz, final int state, final IntUnaryOperator coarseOfCell)
    {
        if (s > MAX_SUBDIVISION || s < 2 || Integer.bitCount(s) != 1)
        {
            throw new IllegalArgumentException("subdivision " + s);
        }

        ensureSubdivision(s);

        // a coarser request than the block covers several bits.
        final int f = sub / s;
        for (int dx = 0; dx < f; dx++)
        {
            for (int dy = 0; dy < f; dy++)
            {
                for (int dz = 0; dz < f; dz++)
                {
                    setRaw(fx * f + dx, fy * f + dy, fz * f + dz, state, coarseOfCell);
                }
            }
        }
    }

    private void setRaw(final int gx, final int gy, final int gz, final int state, final IntUnaryOperator coarseOfCell)
    {
        final int c = cellIndex(gx / sub, gy / sub, gz / sub);
        byte[] d = cells[c];

        if (d == null)
        {
            final int coarse = coarseOfCell.applyAsInt(c);
            if (coarse == state)
            {
                return;
            }

            d = new byte[sub * sub * sub];
            Arrays.fill(d, paletteIndex(coarse));
            cells[c] = d;
            count++;
        }

        d[local(gx % sub, gy % sub, gz % sub)] = paletteIndex(state);
    }

    /**
     * Makes sure bits of resolution 16 * s fit, splitting the existing cells further when needed.
     */
    public void ensureSubdivision(final int s)
    {
        if (s <= sub)
        {
            return;
        }

        final int f = s / sub;
        for (int c = 0; c < CELLS; c++)
        {
            final byte[] d = cells[c];
            if (d == null)
            {
                continue;
            }

            final byte[] n = new byte[s * s * s];
            for (int x = 0; x < s; x++)
            {
                for (int y = 0; y < s; y++)
                {
                    for (int z = 0; z < s; z++)
                    {
                        n[(x * s + y) * s + z] = d[local(x / f, y / f, z / f)];
                    }
                }
            }
            cells[c] = n;
        }

        sub = s;
    }

    /**
     * Replaces a cell with the given bits at this block's subdivision ((lx * sub + ly) * sub + lz).
     */
    public void putCell(final int cell, final int[] states)
    {
        if (states.length != sub * sub * sub)
        {
            throw new IllegalArgumentException("cell size " + states.length);
        }

        final byte[] d = new byte[states.length];
        for (int i = 0; i < d.length; i++)
        {
            d[i] = paletteIndex(states[i]);
        }

        if (cells[cell] == null)
        {
            count++;
        }
        cells[cell] = d;
    }

    /**
     * The bits of one cell at resolution 16 * s (s &gt;= this subdivision), null if the cell is not split.
     */
    public int[] cellStates(final int cell, final int s)
    {
        final byte[] d = cells[cell];
        if (d == null)
        {
            return null;
        }

        final int[] out = new int[s * s * s];
        for (int x = 0; x < s; x++)
        {
            for (int y = 0; y < s; y++)
            {
                for (int z = 0; z < s; z++)
                {
                    out[(x * s + y) * s + z] = stateInCellAt(cell, s, x, y, z, 0);
                }
            }
        }
        return out;
    }

    public void removeCell(final int cell)
    {
        if (cells[cell] != null)
        {
            cells[cell] = null;
            count--;
        }
    }

    private byte paletteIndex(final int state)
    {
        for (int i = 0; i < paletteSize; i++)
        {
            if (palette[i] == state)
            {
                return (byte) i;
            }
        }

        if (paletteSize == 256)
        {
            compactPalette();
            if (paletteSize == 256)
            {
                throw new IllegalStateException("more than 256 states in the fine bits of one block");
            }
        }

        if (paletteSize == palette.length)
        {
            palette = Arrays.copyOf(palette, Math.min(256, palette.length * 2));
        }

        palette[paletteSize] = state;
        return (byte) paletteSize++;
    }

    /**
     * Drops palette entries no cell uses (and merges duplicates).
     */
    public void compactPalette()
    {
        final int[] remap = new int[paletteSize];
        final int[] newPalette = new int[Math.max(8, paletteSize)];
        int newSize = 1; // air stays 0.

        final boolean[] used = new boolean[paletteSize];
        for (final byte[] d : cells)
        {
            if (d != null)
            {
                for (final byte b : d)
                {
                    used[b & 0xff] = true;
                }
            }
        }

        for (int i = 0; i < paletteSize; i++)
        {
            if (!used[i])
            {
                continue;
            }

            int found = -1;
            for (int j = 0; j < newSize; j++)
            {
                if (newPalette[j] == palette[i])
                {
                    found = j;
                    break;
                }
            }

            if (found < 0)
            {
                found = newSize;
                newPalette[newSize++] = palette[i];
            }

            remap[i] = found;
        }

        for (final byte[] d : cells)
        {
            if (d != null)
            {
                for (int i = 0; i < d.length; i++)
                {
                    d[i] = (byte) remap[d[i] & 0xff];
                }
            }
        }

        palette = newPalette;
        paletteSize = newSize;
    }

    /**
     * Restores the invariant for one cell after fine edits: a uniform split cell becomes a plain cell again.
     *
     * @return the cell's 1/16 state: the uniform state of a cell that is no longer split, else the most common non air
     * state of the split cell.
     */
    public int normalizeCell(final int cell)
    {
        final byte[] d = cells[cell];
        if (d == null)
        {
            throw new IllegalStateException("cell " + cell + " is not split");
        }

        final int[] counts = new int[paletteSize];
        for (final byte b : d)
        {
            counts[b & 0xff]++;
        }

        int distinctState = Integer.MIN_VALUE;
        boolean uniform = true;
        int best = 0, bestCount = 0;
        for (int i = 0; i < paletteSize; i++)
        {
            if (counts[i] == 0)
            {
                continue;
            }

            if (distinctState == Integer.MIN_VALUE)
            {
                distinctState = palette[i];
            }
            else if (distinctState != palette[i])
            {
                uniform = false;
            }

            if (palette[i] != 0 && counts[i] > bestCount)
            {
                best = palette[i];
                bestCount = counts[i];
            }
        }

        if (uniform)
        {
            cells[cell] = null;
            count--;
            return distinctState;
        }

        return best;
    }

    /**
     * Turns / mirrors around the block centre.
     *
     * @param m row major 3x3 signed permutation matrix, output = m * input.
     */
    public FineCells transformed(final int[] m)
    {
        final FineCells out = new FineCells(sub);
        out.palette = palette.clone();
        out.paletteSize = paletteSize;

        final int s = sub, r = 16 * s;
        for (int c = 0; c < CELLS; c++)
        {
            final byte[] d = cells[c];
            if (d == null)
            {
                continue;
            }

            final int x = cellX(c), y = cellY(c), z = cellZ(c);
            final int nx0 = map(m, 0, x, y, z, 16), ny0 = map(m, 1, x, y, z, 16), nz0 = map(m, 2, x, y, z, 16);
            final int nc = cellIndex(nx0, ny0, nz0);
            final byte[] n = new byte[d.length];

            for (int lx = 0; lx < s; lx++)
            {
                for (int ly = 0; ly < s; ly++)
                {
                    for (int lz = 0; lz < s; lz++)
                    {
                        final int gx = x * s + lx, gy = y * s + ly, gz = z * s + lz;
                        final int tx = map(m, 0, gx, gy, gz, r) - nx0 * s;
                        final int ty = map(m, 1, gx, gy, gz, r) - ny0 * s;
                        final int tz = map(m, 2, gx, gy, gz, r) - nz0 * s;
                        n[(tx * s + ty) * s + tz] = d[(lx * s + ly) * s + lz];
                    }
                }
            }

            out.cells[nc] = n;
            out.count++;
        }

        return out;
    }

    /**
     * One output coordinate of m * p, around the centre of a grid of size n.
     */
    public static int map(final int[] m, final int row, final int x, final int y, final int z, final int n)
    {
        final int d = n - 1;
        final int v = m[row * 3] * (2 * x - d) + m[row * 3 + 1] * (2 * y - d) + m[row * 3 + 2] * (2 * z - d);
        return (v + d) / 2;
    }

    /**
     * Every state used by a split cell.
     */
    public int[] usedStates()
    {
        compactPalette();
        return Arrays.copyOf(palette, paletteSize);
    }

    /**
     * Calls the consumer for every split cell.
     */
    public void forEachSplitCell(final java.util.function.IntConsumer consumer)
    {
        for (int c = 0; c < CELLS; c++)
        {
            if (cells[c] != null)
            {
                consumer.accept(c);
            }
        }
    }

    // ------------------------------------------------------------------
    // serialization

    public CompoundTag serializeNBT()
    {
        compactPalette();

        final CompoundTag tag = new CompoundTag();
        tag.putByte("sub", (byte) sub);

        final ListTag paletteTag = new ListTag();
        for (int i = 0; i < paletteSize; i++)
        {
            paletteTag.add(BlockInformationIds.get(palette[i]).serializeNBT());
        }
        tag.put("palette", paletteTag);

        final int[] index = new int[count];
        final byte[] data = new byte[count * sub * sub * sub];
        int i = 0;
        for (int c = 0; c < CELLS; c++)
        {
            if (cells[c] != null)
            {
                System.arraycopy(cells[c], 0, data, i * cells[c].length, cells[c].length);
                index[i++] = c;
            }
        }
        tag.putIntArray("cells", index);
        tag.putByteArray("data", data);
        return tag;
    }

    /**
     * @return the fine cells, null when the tag holds none or is broken.
     */
    public static FineCells deserializeNBT(final CompoundTag tag)
    {
        final int s = tag.getByte("sub");
        if (s < 2 || s > MAX_SUBDIVISION || Integer.bitCount(s) != 1)
        {
            return null;
        }

        final ListTag paletteTag = tag.getList("palette", Tag.TAG_COMPOUND);
        if (paletteTag.isEmpty() || paletteTag.size() > 256)
        {
            return null;
        }

        final FineCells out = new FineCells(s);
        out.palette = new int[Math.max(8, paletteTag.size())];
        for (int i = 0; i < paletteTag.size(); i++)
        {
            out.palette[i] = BlockInformationIds.id(new BlockInformation(paletteTag.getCompound(i)));
        }
        out.paletteSize = paletteTag.size();

        final int[] index = tag.getIntArray("cells");
        final byte[] data = tag.getByteArray("data");
        final int size = s * s * s;
        if (data.length != index.length * size)
        {
            return null;
        }

        for (int i = 0; i < index.length; i++)
        {
            final int c = index[i];
            if (c < 0 || c >= CELLS)
            {
                return null;
            }

            final byte[] d = Arrays.copyOfRange(data, i * size, (i + 1) * size);
            for (final byte b : d)
            {
                if ((b & 0xff) >= out.paletteSize)
                {
                    return null;
                }
            }

            if (out.cells[c] == null)
            {
                out.count++;
            }
            out.cells[c] = d;
        }

        return out.count == 0 ? null : out;
    }

    public void serializeInto(final FriendlyByteBuf buffer)
    {
        compactPalette();

        buffer.writeVarInt(sub);
        buffer.writeVarInt(paletteSize);
        for (int i = 0; i < paletteSize; i++)
        {
            BlockInformationIds.get(palette[i]).serializeInto(buffer);
        }

        buffer.writeVarInt(count);
        int last = -1;
        for (int c = 0; c < CELLS; c++)
        {
            if (cells[c] != null)
            {
                buffer.writeVarInt(c - last);
                buffer.writeBytes(cells[c]);
                last = c;
            }
        }
    }

    public static FineCells deserializeFrom(final FriendlyByteBuf buffer)
    {
        final int s = buffer.readVarInt();
        final FineCells out = new FineCells(s);
        final int size = buffer.readVarInt();
        if (size < 1 || size > 256)
        {
            throw new IllegalArgumentException("fine palette size " + size);
        }

        out.palette = new int[Math.max(8, size)];
        for (int i = 0; i < size; i++)
        {
            out.palette[i] = BlockInformationIds.id(new BlockInformation(buffer));
        }
        out.paletteSize = size;

        final int cellCount = buffer.readVarInt();
        int c = -1;
        for (int i = 0; i < cellCount; i++)
        {
            c += buffer.readVarInt();
            if (c < 0 || c >= CELLS)
            {
                throw new IllegalArgumentException("fine cell " + c);
            }

            final byte[] d = new byte[s * s * s];
            buffer.readBytes(d);
            for (final byte b : d)
            {
                if ((b & 0xff) >= size)
                {
                    throw new IllegalArgumentException("fine palette index");
                }
            }

            if (out.cells[c] == null)
            {
                out.count++;
            }
            out.cells[c] = d;
        }

        return out;
    }

    // ------------------------------------------------------------------

    @Override
    public boolean equals(final Object o)
    {
        if (this == o)
        {
            return true;
        }
        if (!(o instanceof final FineCells that))
        {
            return false;
        }

        if (count != that.count)
        {
            return false;
        }

        final int s = Math.max(sub, that.sub);
        for (int c = 0; c < CELLS; c++)
        {
            if ((cells[c] == null) != (that.cells[c] == null))
            {
                return false;
            }

            if (cells[c] == null)
            {
                continue;
            }

            for (int x = 0; x < s; x++)
            {
                for (int y = 0; y < s; y++)
                {
                    for (int z = 0; z < s; z++)
                    {
                        if (stateInCellAt(c, s, x, y, z, 0) != that.stateInCellAt(c, s, x, y, z, 0))
                        {
                            return false;
                        }
                    }
                }
            }
        }

        return true;
    }

    @Override
    public int hashCode()
    {
        int h = count;
        for (int c = 0; c < CELLS; c++)
        {
            if (cells[c] != null)
            {
                h = h * 31 + c;
            }
        }
        return h;
    }

    @Override
    public String toString()
    {
        return "FineCells{sub=" + sub + ", cells=" + count + ", states=" + paletteSize + "}";
    }

    /**
     * The block information of an id, for callers outside this package.
     */
    public static IBlockInformation information(final int id)
    {
        return BlockInformationIds.get(id);
    }
}
