package mod.chiselsandbits.retro.fine;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.blockinformation.BlockInformation;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chisels &amp; Bits Retro: small runtime ids for block informations, so fine cells can store bytes and compare ints.
 * The ids are never written anywhere, fine cells serialize their palette as block informations.
 * <p>
 * Id 0 is air (every air state).
 */
public final class BlockInformationIds
{
    private static final Object                          LOCK  = new Object();
    private static final Map<IBlockInformation, Integer> IDS   = new ConcurrentHashMap<>();
    private static volatile IBlockInformation[]          BY_ID = new IBlockInformation[] {BlockInformation.AIR};
    private static int                                   next  = 1;

    private BlockInformationIds()
    {
    }

    public static int id(final IBlockInformation information)
    {
        if (information == null || information.isAir())
        {
            return 0;
        }

        final Integer known = IDS.get(information);
        if (known != null)
        {
            return known;
        }

        synchronized (LOCK)
        {
            final Integer again = IDS.get(information);
            if (again != null)
            {
                return again;
            }

            final int id = next++;
            IBlockInformation[] byId = BY_ID;
            if (id >= byId.length)
            {
                byId = Arrays.copyOf(byId, Math.max(16, byId.length * 2));
            }
            byId[id] = information;
            BY_ID = byId;
            IDS.put(information, id);
            return id;
        }
    }

    public static IBlockInformation get(final int id)
    {
        return id <= 0 ? BlockInformation.AIR : BY_ID[id];
    }
}
