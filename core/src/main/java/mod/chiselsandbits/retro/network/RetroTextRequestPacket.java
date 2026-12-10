package mod.chiselsandbits.retro.network;

import mod.chiselsandbits.network.packets.ModPacket;
import mod.chiselsandbits.retro.text.TextTemplateStore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/**
 * Chisels &amp; Bits Retro: client to server, send me this text template.
 */
public final class RetroTextRequestPacket extends ModPacket
{
    private String id;

    public RetroTextRequestPacket(final FriendlyByteBuf buffer)
    {
        readPayload(buffer);
    }

    public RetroTextRequestPacket(final String id)
    {
        this.id = id;
    }

    @Override
    public void writePayload(final FriendlyByteBuf buffer)
    {
        buffer.writeUtf(id, 64);
    }

    @Override
    public void readPayload(final FriendlyByteBuf buffer)
    {
        id = buffer.readUtf(64);
    }

    @Override
    public void server(final ServerPlayer playerEntity)
    {
        if (TextTemplateStore.validId(id))
        {
            TextTemplateStore.sendToClient(playerEntity, id);
        }
    }
}
