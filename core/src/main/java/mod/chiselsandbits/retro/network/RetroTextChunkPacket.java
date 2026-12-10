package mod.chiselsandbits.retro.network;

import mod.chiselsandbits.network.packets.ModPacket;
import mod.chiselsandbits.retro.text.TextTemplateStore;
import mod.chiselsandbits.retro.text.TextToolServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/**
 * Chisels &amp; Bits Retro: a piece of a text template. Client to server: an upload (key = upload token), server to
 * client: a download (key = template id).
 */
public final class RetroTextChunkPacket extends ModPacket
{
    public String key;
    public int    index;
    public int    total;
    public byte[] data;

    public RetroTextChunkPacket(final FriendlyByteBuf buffer)
    {
        readPayload(buffer);
    }

    public RetroTextChunkPacket(final String key, final int index, final int total, final byte[] data)
    {
        this.key = key;
        this.index = index;
        this.total = total;
        this.data = data;
    }

    @Override
    public void writePayload(final FriendlyByteBuf buffer)
    {
        buffer.writeUtf(key, 64);
        buffer.writeVarInt(index);
        buffer.writeVarInt(total);
        buffer.writeByteArray(data);
    }

    @Override
    public void readPayload(final FriendlyByteBuf buffer)
    {
        key = buffer.readUtf(64);
        index = buffer.readVarInt();
        total = buffer.readVarInt();
        data = buffer.readByteArray(TextTemplateStore.CHUNK);
    }

    @Override
    public void server(final ServerPlayer playerEntity)
    {
        final byte[] complete = TextTemplateStore.receiveUpload(playerEntity, this);
        if (complete != null)
        {
            TextToolServer.create(playerEntity, key, complete);
        }
    }

    @Override
    public void client()
    {
        TextTemplateStore.receiveDownload(this);
    }
}
