package mod.chiselsandbits.retro;

import mod.chiselsandbits.api.config.IServerConfiguration;
import mod.chiselsandbits.api.multistate.StateEntrySize;
import mod.chiselsandbits.config.ServerConfiguration;
import mod.chiselsandbits.retro.fine.FineCells;

/**
 * Chisels &amp; Bits Retro feature switches (server config "retro", all default on).
 * <p>
 * They live in the synced server configuration: the server's values decide and are sent to every client on login, in
 * single player both are the same file.
 * <p>
 * Fine detail that exists while fine bits are switched off is kept untouched: it is drawn as placeholder cells and the
 * block can not be edited until the feature is back.
 */
public final class RetroConfig
{
    private RetroConfig()
    {
    }

    private static ServerConfiguration config()
    {
        final IServerConfiguration configuration = IServerConfiguration.getInstance();
        return configuration instanceof ServerConfiguration serverConfiguration ? serverConfiguration : null;
    }

    private static <T> T get(final java.util.function.Function<ServerConfiguration, java.util.function.Supplier<T>> getter, final T fallback)
    {
        try
        {
            final ServerConfiguration c = config();
            return c == null ? fallback : getter.apply(c).get();
        }
        catch (final RuntimeException e)
        {
            // config not loaded yet ( no world ): defaults.
            return fallback;
        }
    }

    public static boolean fineEnabled()
    {
        return StateEntrySize.base() == StateEntrySize.ONE_SIXTEENTH && get(ServerConfiguration::getRetroFineBits, true);
    }

    /**
     * @return the finest subdivision allowed, 1 (1/16 only) to 8 (1/128).
     */
    public static int maxSubdivision()
    {
        if (!fineEnabled())
        {
            return 1;
        }

        return resolutionToSubdivision(get(ServerConfiguration::getRetroMaxFineResolution, 128));
    }

    public static int maxFineCells()
    {
        return Math.max(0, get(ServerConfiguration::getRetroMaxFineCellsPerBlock, 1024));
    }

    public static boolean textToolEnabled()
    {
        return get(ServerConfiguration::getRetroTextTool, true);
    }

    public static int maxTextBlocks()
    {
        return Math.max(1, get(ServerConfiguration::getRetroMaxTextTemplateBlocks, 128));
    }

    public static int resolutionToSubdivision(final int resolution)
    {
        int s = 1;
        while (s * 2 * 16 <= resolution && s * 2 <= FineCells.MAX_SUBDIVISION)
        {
            s *= 2;
        }
        return s;
    }
}
