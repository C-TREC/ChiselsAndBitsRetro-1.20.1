package mod.chiselsandbits.retro.client;

import mod.chiselsandbits.ChiselsAndBits;
import mod.chiselsandbits.retro.network.RetroTextChunkPacket;
import mod.chiselsandbits.retro.network.RetroTextCreatedPacket;
import mod.chiselsandbits.retro.text.TextRasterizer;
import mod.chiselsandbits.retro.text.TextTemplate;
import mod.chiselsandbits.retro.text.TextTemplateStore;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Chisels &amp; Bits Retro, client side of the text tool: opens the editor, uploads a finished template and keeps it
 * once the server named it.
 */
public final class TextToolClient
{
    private static final Map<String, TextTemplate> pending   = new HashMap<>();
    private static       int                       nextToken = 1;

    /**
     * The id of the last template the server created, and the reason of the last refusal.
     */
    public static volatile String lastCreated;
    public static volatile String lastRefused;

    private TextToolClient()
    {
    }

    public static void openTextTool()
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player != null)
        {
            mc.setScreen(new GuiTextTool(mc.player));
        }
    }

    public static synchronized void upload(final TextRasterizer.Result r)
    {
        upload(r.template, r.data);
    }

    public static synchronized void upload(final TextTemplate template, final byte[] data)
    {
        final String token = Long.toHexString(System.nanoTime()) + "-" + nextToken++;
        pending.put(token, template);

        final int chunk = TextTemplateStore.CHUNK;
        final int total = Math.max(1, (data.length + chunk - 1) / chunk);
        for (int i = 0; i < total; i++)
        {
            ChiselsAndBits.getInstance().getNetworkChannel().sendToServer(
              new RetroTextChunkPacket(token, i, total, Arrays.copyOfRange(data, i * chunk, Math.min(data.length, (i + 1) * chunk))));
        }
    }

    public static synchronized void created(final RetroTextCreatedPacket p)
    {
        final TextTemplate t = pending.remove(p.token);
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null)
        {
            return;
        }

        if (p.id == null || p.id.isEmpty())
        {
            lastRefused = p.message;
            mc.player.displayClientMessage(Component.translatable("mod.chiselsandbits.retro.text.failed", p.message), true);
            return;
        }

        if (t != null)
        {
            // we made it, no need to download it again.
            TextTemplateStore.putClient(p.id, t);
        }

        if (p.slot >= 0 && p.slot < 9)
        {
            mc.player.getInventory().selected = p.slot;
        }

        mc.player.displayClientMessage(Component.translatable("mod.chiselsandbits.retro.text.created"), true);
        lastCreated = p.id;
    }
}
