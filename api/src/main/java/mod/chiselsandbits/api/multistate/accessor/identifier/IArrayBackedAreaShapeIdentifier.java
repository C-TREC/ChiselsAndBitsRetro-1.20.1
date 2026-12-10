package mod.chiselsandbits.api.multistate.accessor.identifier;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;

import java.util.List;

/**
 * Indicates that the {@link IAreaShapeIdentifier} is backed by a long array and as such its core data can directly be used to
 * compare the identifiers.
 */
public interface IArrayBackedAreaShapeIdentifier extends IAreaShapeIdentifier
{

    /**
     * Gives access to the backing long array.
     * @return The backing long array.
     */
    byte[] getBackingData();

    /**
     * The palette that is in use for this identifier.
     *
     * @return The palette list.
     */
    List<IBlockInformation> getPalette();

    /**
     * Chisels &amp; Bits Retro: the fine (1/32 - 1/128) bits of the area, compared on top of the backing data.
     *
     * @return An object with value equality, null when there are no fine bits.
     */
    default Object getFineKey()
    {
        return null;
    }
}
