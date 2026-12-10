package mod.chiselsandbits.retro.fine;

import mod.chiselsandbits.ChiselsAndBits;
import mod.chiselsandbits.api.chiseling.ChiselingOperation;
import mod.chiselsandbits.api.multistate.StateEntrySize;
import mod.chiselsandbits.chiseling.LocalChiselingContextCache;
import mod.chiselsandbits.retro.RetroConfig;
import mod.chiselsandbits.retro.network.RetroBitSizePacket;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chisels &amp; Bits Retro: the bit size picked in the radial menu (1/16, 1/32, 1/64, 1/128). Finer than 1/16 is
 * creative only and needs fine bits switched on (server config).
 * <p>
 * Chisel modes and mutators work with {@link StateEntrySize#current()}; while a fine size is active the chiseling code
 * runs inside {@link #scope(Player)}, so every mode works at the fine resolution without knowing about it.
 */
public final class FineChiseling
{
    public static final int[] SUBDIVISIONS = new int[] {1, 2, 4, 8};

    private static volatile int                 clientSubdivision = 1;
    private static final Map<UUID, Integer>     SERVER            = new ConcurrentHashMap<>();

    private FineChiseling()
    {
    }

    /**
     * @return the size the player picked, 1 - 8 (1/16 - 1/128), not checked against creative / config.
     */
    public static int selected(final Player player)
    {
        if (player == null)
        {
            return 1;
        }

        return player.level().isClientSide() ? clientSubdivision : SERVER.getOrDefault(player.getUUID(), 1);
    }

    /**
     * @return the subdivision chiseling uses for this player now: 1 unless creative and fine bits are on.
     */
    public static int effective(final Player player)
    {
        if (player == null || !player.isCreative() || !RetroConfig.fineEnabled())
        {
            return 1;
        }

        return Math.max(1, Math.min(selected(player), RetroConfig.maxSubdivision()));
    }

    /**
     * Runs chiseling code at the player's bit size, close it when done.
     */
    public static StateEntrySize.Scope scope(final Player player)
    {
        final int sub = effective(player);
        if (sub <= 1)
        {
            return StateEntrySize.pushOverride(null);
        }

        return StateEntrySize.pushOverride(StateEntrySize.ofBitsPerBlockSide(16 * sub));
    }

    /**
     * Client: the radial menu picked a size.
     */
    public static void setClientSubdivision(final int subdivision)
    {
        final int s = sanitize(subdivision);
        if (s == clientSubdivision)
        {
            return;
        }

        clientSubdivision = s;
        LocalChiselingContextCache.getInstance().clear(ChiselingOperation.CHISELING);
        LocalChiselingContextCache.getInstance().clear(ChiselingOperation.PLACING);
        ChiselsAndBits.getInstance().getNetworkChannel().sendToServer(new RetroBitSizePacket(s));
    }

    public static void resetClient()
    {
        clientSubdivision = 1;
    }

    public static int getClientSubdivision()
    {
        return clientSubdivision;
    }

    /**
     * Client: the next size of the radial button (wraps to 1/16 past the allowed maximum).
     */
    public static int nextClientSubdivision(final Player player)
    {
        final int max = player != null && player.isCreative() ? RetroConfig.maxSubdivision() : 1;
        final int next = clientSubdivision * 2;
        return next > max ? 1 : next;
    }

    /**
     * Server: the client picked a size.
     */
    public static void setServer(final Player player, final int subdivision)
    {
        SERVER.put(player.getUUID(), sanitize(subdivision));
    }

    public static void forget(final Player player)
    {
        SERVER.remove(player.getUUID());
    }

    private static int sanitize(final int subdivision)
    {
        for (final int s : SUBDIVISIONS)
        {
            if (s == subdivision)
            {
                return s;
            }
        }
        return 1;
    }
}
