package mod.chiselsandbits.api.multistate;

import mod.chiselsandbits.api.IChiselsAndBitsAPI;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;

/**
 * The size of state entries in the current instance.
 */
public enum StateEntrySize
{
    /**
     * 16 Bits per block.
     */
    ONE_SIXTEENTH(16),

    /**
     * 8 Bits per block.
     */
    ONE_EIGHT(8),

    /**
     * 4 Bits per block.
     */
    ONE_QUARTER(4),

    /**
     * 2 Bits per block.
     */
    ONE_HALF(2),

    /**
     * 1 Bit per block side.
     * Generally only used for testing.
     */
    ONE(1),

    /**
     * Chisels &amp; Bits Retro: 32 bits per block side. Never a storage size, only used as the
     * resolution of a creative fine chiseling operation, see {@link #pushOverride(StateEntrySize)}.
     */
    ONE_THIRTYSECOND(32),

    /**
     * Chisels &amp; Bits Retro: 64 bits per block side, fine chiseling only.
     */
    ONE_SIXTYFOURTH(64),

    /**
     * Chisels &amp; Bits Retro: 128 bits per block side, fine chiseling only.
     */
    ONE_HUNDREDTWENTYEIGHTH(128);

    private static StateEntrySize _current = null;

    // Chisels & Bits Retro: per thread resolution of a running fine chiseling operation.
    private static final ThreadLocal<StateEntrySize> OVERRIDE = new ThreadLocal<>();
    private static volatile int activeOverrides = 0;

    /**
     * The size used by the current operation: the storage size ({@link #base()}), or the fine resolution while a
     * Chisels &amp; Bits Retro fine chiseling operation runs on this thread.
     */
    public static StateEntrySize current() {
        if (activeOverrides != 0) {
            final StateEntrySize override = OVERRIDE.get();
            if (override != null)
                return override;
        }

        return base();
    }

    /**
     * The storage size of every block: the configured bit size, never a fine resolution.
     */
    public static StateEntrySize base() {
        if (_current == null) {
            if (IChiselsAndBitsAPI.getInstance() == null)
                _current = StateEntrySize.ONE_SIXTEENTH;
            else
                _current = IChiselsAndBitsAPI.getInstance().getStateEntrySize();

            if (_current.getBitsPerBlockSide() > 16)
                _current = StateEntrySize.ONE_SIXTEENTH;
        }

        return _current;
    }

    /**
     * Chisels &amp; Bits Retro: runs the following code on this thread with the given resolution as {@link #current()}.
     *
     * @param size The resolution, null or the base size for none.
     * @return The scope, close it to restore the previous resolution.
     */
    public static Scope pushOverride(final StateEntrySize size) {
        final StateEntrySize previous = OVERRIDE.get();
        if (size == null || size == base()) {
            if (previous == null)
                return Scope.NONE;
        }

        synchronized (OVERRIDE) {
            activeOverrides++;
        }
        OVERRIDE.set(size == base() ? null : size);
        return () -> {
            OVERRIDE.set(previous);
            synchronized (OVERRIDE) {
                activeOverrides--;
            }
        };
    }

    /**
     * Chisels &amp; Bits Retro: the size with the given number of bits per block side.
     */
    public static StateEntrySize ofBitsPerBlockSide(final int bitsPerBlockSide) {
        for (final StateEntrySize value : values()) {
            if (value.getBitsPerBlockSide() == bitsPerBlockSide)
                return value;
        }

        throw new IllegalArgumentException("No bit size with " + bitsPerBlockSide + " bits per block side");
    }

    /**
     * Chisels &amp; Bits Retro: an override scope.
     */
    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        Scope NONE = () -> {};

        @Override
        void close();
    }

    private final int   bitsPerBlockSide;
    private final int   bitsPerBlock;
    private final int   bitsPerLayer;
    private final float sizePerBit;
    private final float sizePerHalfBit;

    StateEntrySize(final int bitsPerBlockSide)
    {
        this.bitsPerBlockSide = bitsPerBlockSide;
        this.bitsPerBlock = this.bitsPerBlockSide * this.bitsPerBlockSide * this.bitsPerBlockSide;
        this.bitsPerLayer = this.bitsPerBlockSide * this.bitsPerBlockSide;
        this.sizePerBit = 1 / ((float) bitsPerBlockSide);
        this.sizePerHalfBit = this.sizePerBit / 2f;
    }

    /**
     * The amount of bits in a single layer per side of the block.
     *
     * @return The amount of bits in a layer on a single side of the block.
     */
    public int getBitsPerBlockSide()
    {
        return bitsPerBlockSide;
    }

    /**
     * The total amount of bits per block.
     * This is {@link #getBitsPerBlockSide()} ^ 3.
     *
     * @return The total amount of bits in a block.
     */
    public int getBitsPerBlock()
    {
        return bitsPerBlock;
    }


    /**
     * The total amount of bits per layer.
     * This is {@link #getBitsPerBlockSide()} ^ 2.
     *
     * @return The total amount of bits in a layer.
     */
    public int getBitsPerLayer()
    {
        return bitsPerLayer;
    }


    /**
     * The size of a single bit if a block is a single unit of length.
     * Is always 1 / {@link #getBitsPerBlockSide()}.
     *
     * @return The size of a bit.
     */
    public float getSizePerBit()
    {
        return sizePerBit;
    }

    /**
     * Returns the vector used to scale down another vector with the size of a single bit.
     * Useful for passing to {@link net.minecraft.world.phys.Vec3#multiply(Vec3)}
     *
     * @return The scaling vector.
     */
    public Vec3 getSizePerBitScalingVector()
    {
        return new Vec3(sizePerBit, sizePerBit, sizePerBit);
    }

    /**
     * Returns the vector used to scale down another vector with the size of half a bit.
     * Useful for passing to {@link net.minecraft.world.phys.Vec3#multiply(Vec3)}
     *
     * @return The scaling vector.
     */
    public Vec3 getSizePerHalfBitScalingVector()
    {
        return new Vec3(sizePerHalfBit, sizePerHalfBit, sizePerHalfBit);
    }

    /**
     * Returns the vector used to scale up another vector with the amount of bits on a given side.
     * Useful for passing to {@link Vec3#multiply(Vec3)}
     *
     * @return The scaling vector.
     */
    public Vec3 getBitsPerBlockSideScalingVector()
    {
        return new Vec3(bitsPerBlockSide, bitsPerBlockSide, bitsPerBlockSide);
    }

    /**
     * The size of half a bit if a block is a single unit of length.
     * Is always {@link #getSizePerBit()} / 2.
     *
     * @return The size of half a single bit.
     */
    public float getSizePerHalfBit()
    {
        return sizePerHalfBit;
    }

    /**
     * The y coordinate of the upper of the block.
     *
     * @return The y coordinate.
     */
    public float upperLevelY() {
        return getBitsPerLayer() - 1;
    }

    /**
     * The array index for a given position when the current state entry size is used.
     *
     * @param coordinate The coordinate to get the array index for.
     * @return The array index.
     */
    public int getArrayIndexForPosition(final Vec3i coordinate) {
        return getArrayIndexForPosition(coordinate.getX(), coordinate.getY(), coordinate.getZ());
    }

    /**
     * The array index for a given position when the current state entry size is used.
     *
     * @param x The x coordinate.
     * @param y The y coordinate.
     * @param z The z coordinate.
     * @return The array index.
     */
    public int getArrayIndexForPosition(final int x, final int y, final int z) {
        return x * getBitsPerLayer() + y * getBitsPerBlockSide() + z;
    }

    /**
     * Takes in a 3D vector and rounds its components down to the nearest multiple of the size of a single bit.
     *
     * @param pos The position to round down.
     * @return The rounded down position.
     */
    public Vec3 roundDownToNearest(Vec3 pos) {
        return new Vec3(
          Math.floor(pos.x * getBitsPerBlockSide()) / getBitsPerBlockSide(),
          Math.floor(pos.y * getBitsPerBlockSide()) / getBitsPerBlockSide(),
          Math.floor(pos.z * getBitsPerBlockSide()) / getBitsPerBlockSide()
        );
    }
}
