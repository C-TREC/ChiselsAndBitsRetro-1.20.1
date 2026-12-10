package mod.chiselsandbits.retro.network;

import mod.chiselsandbits.network.packets.ModPacket;
import mod.chiselsandbits.retro.fine.FineChiseling;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/**
 * Chisels &amp; Bits Retro: client to server, the bit size picked in the radial menu. The server still checks creative
 * mode and the config every time it uses it.
 */
public final class RetroBitSizePacket extends ModPacket
{
    private int subdivision;

    public RetroBitSizePacket(final FriendlyByteBuf buffer)
    {
        readPayload(buffer);
    }

    public RetroBitSizePacket(final int subdivision)
    {
        this.subdivision = subdivision;
    }

    @Override
    public void writePayload(final FriendlyByteBuf buffer)
    {
        buffer.writeVarInt(subdivision);
    }

    @Override
    public void readPayload(final FriendlyByteBuf buffer)
    {
        subdivision = buffer.readVarInt();
    }

    @Override
    public void server(final ServerPlayer playerEntity)
    {
        FineChiseling.setServer(playerEntity, subdivision);
    }
}
