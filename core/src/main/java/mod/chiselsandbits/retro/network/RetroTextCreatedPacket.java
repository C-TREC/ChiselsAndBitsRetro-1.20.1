package mod.chiselsandbits.retro.network;

import mod.chiselsandbits.network.packets.ModPacket;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Chisels &amp; Bits Retro: server to client, the uploaded text became a template (id set) or was refused (message).
 */
public final class RetroTextCreatedPacket extends ModPacket
{
    public String token   = "";
    public String id      = "";
    public String message = "";
    public int    slot    = -1;

    public RetroTextCreatedPacket(final FriendlyByteBuf buffer)
    {
        readPayload(buffer);
    }

    public RetroTextCreatedPacket()
    {
    }

    @Override
    public void writePayload(final FriendlyByteBuf buffer)
    {
        buffer.writeUtf(token, 64);
        buffer.writeUtf(id, 64);
        buffer.writeUtf(message, 1024);
        buffer.writeVarInt(slot);
    }

    @Override
    public void readPayload(final FriendlyByteBuf buffer)
    {
        token = buffer.readUtf(64);
        id = buffer.readUtf(64);
        message = buffer.readUtf(1024);
        slot = buffer.readVarInt();
    }

    @Override
    public void client()
    {
        mod.chiselsandbits.retro.client.TextToolClient.created(this);
    }
}
