package mod.chiselsandbits.retro.text;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.api.chiseling.eligibility.IEligibilityManager;
import mod.chiselsandbits.retro.fine.BlockInformationIds;
import mod.chiselsandbits.retro.fine.RetroVoxel;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Chisels &amp; Bits Retro: a text made of chiseled blocks, built on the client from a system font, stored on the
 * server (far too big for item NBT) and placed in one go.
 * <p>
 * Canonical frame: x to the right of the text, y up, z out of the text (the letters stand on +z). Blocks are indexed
 * x + sx * (y + sy * z). Each block is the compressed NBT of a 1/16 block storage, with fine cells when finer.
 */
public final class TextTemplate
{
    private static final int MAGIC  = 0x43425458; // "CBTX"
    /**
     * 1 / 2: 1.7.10 / 1.12.2 Retro (VoxelBlob blocks), 3: this version (block storage NBT).
     */
    public static final int FORMAT = 3;

    /**
     * a block must fit a block entity update packet.
     */
    public static final int MAX_BLOCK_BYTES = 1024 * 1024;

    /**
     * whole template, upload / storage limit.
     */
    public static final int MAX_TOTAL_BYTES = 4 * 1024 * 1024;

    public final int     sizeX, sizeY, sizeZ;
    public final int     subdivision;
    public final String  label;
    /**
     * Engraving: the bits are a shape to remove from the blocks already there, starting at the clicked block and going
     * in.
     */
    public final boolean engrave;

    private final byte[][]     blocks;
    private final RetroVoxel[] decoded;

    public TextTemplate(final int sizeX, final int sizeY, final int sizeZ, final int subdivision, final String label, final boolean engrave, final byte[][] blocks)
    {
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.subdivision = subdivision;
        this.label = label == null ? "" : label;
        this.engrave = engrave;
        this.blocks = blocks;
        this.decoded = new RetroVoxel[blocks.length];
    }

    public int blockCount()
    {
        return blocks.length;
    }

    public int index(final int x, final int y, final int z)
    {
        return x + sizeX * (y + sizeY * z);
    }

    public boolean isEmpty(final int i)
    {
        return blocks[i] == null;
    }

    /**
     * @return the block's contents (shared, do not modify), null if empty.
     */
    public synchronized RetroVoxel voxel(final int i)
    {
        if (blocks[i] == null)
        {
            return null;
        }

        if (decoded[i] == null)
        {
            try
            {
                decoded[i] = RetroVoxel.fromBytes(blocks[i]);
            }
            catch (final IOException e)
            {
                throw new IllegalStateException(e);
            }
        }
        return decoded[i];
    }

    /**
     * @return 1/16 bits needed per state (a split cell counts as one bit of its main state, fine templates are creative
     * only anyway).
     */
    public Map<Integer, Integer> bitCost()
    {
        final Map<Integer, Integer> out = new HashMap<>();
        for (int i = 0; i < blocks.length; i++)
        {
            final RetroVoxel v = voxel(i);
            if (v != null)
            {
                v.counts().forEach((state, count) -> out.merge(state, count, Integer::sum));
            }
        }
        return out;
    }

    public byte[] toBytes()
    {
        try
        {
            final ByteArrayOutputStream bo = new ByteArrayOutputStream();
            final DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(MAGIC);
            o.writeByte(FORMAT);
            o.writeShort(sizeX);
            o.writeShort(sizeY);
            o.writeShort(sizeZ);
            o.writeByte(subdivision);
            o.writeBoolean(engrave);
            o.writeUTF(label.length() > 200 ? label.substring(0, 200) : label);
            for (final byte[] b : blocks)
            {
                o.writeInt(b == null ? 0 : b.length);
                if (b != null)
                {
                    o.write(b);
                }
            }
            o.close();
            return bo.toByteArray();
        }
        catch (final IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Parses and checks a template (from a client or from disk).
     *
     * @param maxBlocks      blocks allowed.
     * @param maxSubdivision finest subdivision allowed.
     * @param maxFineCells   split cells allowed per block.
     */
    public static TextTemplate fromBytes(final byte[] data, final int maxBlocks, final int maxSubdivision, final int maxFineCells) throws IOException
    {
        if (data.length > MAX_TOTAL_BYTES)
        {
            throw new IOException("template too large");
        }

        final DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        if (in.readInt() != MAGIC)
        {
            throw new IOException("not a text template");
        }

        final int format = in.readByte();
        if (format != FORMAT)
        {
            throw new IOException("text template format " + format + " is not supported here (convert old worlds first)");
        }

        final int sx = in.readShort(), sy = in.readShort(), sz = in.readShort();
        final int sub = in.readByte();
        final boolean engrave = in.readBoolean();
        final String label = in.readUTF();

        if (sx < 1 || sy < 1 || sz < 1 || (long) sx * sy * sz > maxBlocks)
        {
            throw new IOException("template has " + (long) sx * sy * sz + " blocks, the limit is " + maxBlocks);
        }

        if (sub < 1 || sub > maxSubdivision || Integer.bitCount(sub) != 1)
        {
            throw new IOException("resolution 1/" + 16 * sub + " is not allowed here");
        }

        final byte[][] blocks = new byte[sx * sy * sz][];
        for (int i = 0; i < blocks.length; i++)
        {
            final int len = in.readInt();
            if (len < 0 || len > MAX_BLOCK_BYTES)
            {
                throw new IOException("block " + i + " is too detailed (" + len + " bytes)");
            }

            if (len > 0)
            {
                blocks[i] = new byte[len];
                in.readFully(blocks[i]);
            }
        }

        final TextTemplate t = new TextTemplate(sx, sy, sz, sub, label, engrave, blocks);

        // every block must decode, stay in budget and only use bit materials.
        for (int i = 0; i < blocks.length; i++)
        {
            final RetroVoxel v;
            try
            {
                v = t.voxel(i);
            }
            catch (final RuntimeException e)
            {
                throw new IOException("block " + i + " can not be read", e);
            }

            if (v == null)
            {
                continue;
            }

            if (v.getSubdivision() > sub || v.getFineCellCount() > maxFineCells)
            {
                throw new IOException("block " + i + " has " + v.getFineCellCount() + " fine cells, the limit is " + maxFineCells);
            }

            for (final int state : v.allStates())
            {
                final IBlockInformation information = BlockInformationIds.get(state);
                if (information.isAir() || !IEligibilityManager.getInstance().canBeChiseled(information))
                {
                    throw new IOException("material " + information + " can not be used for bits");
                }
            }
        }

        return t;
    }
}
