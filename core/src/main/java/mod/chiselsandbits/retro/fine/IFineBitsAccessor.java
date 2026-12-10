package mod.chiselsandbits.retro.fine;

import org.jetbrains.annotations.Nullable;

/**
 * Chisels &amp; Bits Retro: an area accessor of a single block that can hold fine (1/32 - 1/128) bits.
 */
public interface IFineBitsAccessor
{
    /**
     * @return the split cells (do not modify), null when there are none.
     */
    @Nullable
    FineCells getRetroFineCells();
}
