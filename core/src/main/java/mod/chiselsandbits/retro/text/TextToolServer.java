package mod.chiselsandbits.retro.text;

import mod.chiselsandbits.ChiselsAndBits;
import mod.chiselsandbits.retro.RetroConfig;
import mod.chiselsandbits.retro.RetroItems;
import mod.chiselsandbits.retro.item.TextTemplateItem;
import mod.chiselsandbits.retro.item.TextToolItem;
import mod.chiselsandbits.retro.network.RetroTextCreatedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;

/**
 * Chisels &amp; Bits Retro, server side of the text tool: a finished upload is checked (size, resolution, detail budget,
 * materials) and becomes a stored template and a template item for the player.
 */
public final class TextToolServer
{
    private static final Logger LOGGER = LogManager.getLogger();

    private TextToolServer()
    {
    }

    public static void create(final ServerPlayer player, final String token, final byte[] data)
    {
        final RetroTextCreatedPacket reply = new RetroTextCreatedPacket();
        reply.token = token;

        try
        {
            if (!RetroConfig.textToolEnabled())
            {
                throw new IOException("the text tool is switched off on this server");
            }

            final ItemStack held = player.getMainHandItem();
            if (held.isEmpty() || !(held.getItem() instanceof TextToolItem))
            {
                throw new IOException("hold the text tool");
            }

            // fine detail is creative only.
            final int maxSub = player.isCreative() ? RetroConfig.maxSubdivision() : 1;
            final TextTemplate t = TextTemplate.fromBytes(data, RetroConfig.maxTextBlocks(), maxSub, RetroConfig.maxFineCells());
            final String id = TextTemplateStore.store(player.server, data, t);

            final ItemStack stack = TextTemplateItem.create(RetroItems.TEXT_TEMPLATE.get(), id, t);
            reply.slot = give(player, stack);
            reply.id = id;
            LOGGER.info("Text template {} from {} ({} blocks, 1/{}) given to slot {}", id, player.getGameProfile().getName(), t.blockCount(), 16 * t.subdivision, reply.slot);
        }
        catch (final IOException e)
        {
            reply.message = e.getMessage();
            LOGGER.info("Text template from " + player.getGameProfile().getName() + " refused: " + e.getMessage());
        }
        catch (final RuntimeException e)
        {
            LOGGER.error("Text template upload failed", e);
            reply.message = String.valueOf(e);
        }

        ChiselsAndBits.getInstance().getNetworkChannel().sendToPlayer(reply, player);
    }

    /**
     * @return the hotbar slot it went to, -1 elsewhere.
     */
    private static int give(final ServerPlayer player, final ItemStack stack)
    {
        final int cur = player.getInventory().selected;
        final int[] order = new int[10];
        order[0] = cur + 1;
        for (int i = 0; i < 9; i++)
        {
            order[i + 1] = i;
        }

        for (final int s : order)
        {
            if (s >= 0 && s < 9 && s != cur && player.getInventory().getItem(s).isEmpty())
            {
                player.getInventory().setItem(s, stack);
                player.inventoryMenu.broadcastChanges();
                return s;
            }
        }

        if (!player.getInventory().add(stack))
        {
            player.drop(stack, false);
        }
        player.inventoryMenu.broadcastChanges();
        return -1;
    }
}
