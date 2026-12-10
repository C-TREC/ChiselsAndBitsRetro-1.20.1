package mod.chiselsandbits.retro.text;

import mod.chiselsandbits.ChiselsAndBits;
import mod.chiselsandbits.retro.network.RetroTextChunkPacket;
import mod.chiselsandbits.retro.network.RetroTextRequestPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Chisels &amp; Bits Retro: text templates live in the world save (chiselsandbits/text/ID.cbtx, ID = SHA-1 of the data,
 * so equal templates share one file); items only carry the ID. Clients download a template when they need it and keep
 * it in memory. Data moves in chunks.
 */
public final class TextTemplateStore
{
    private static final Logger LOGGER = LogManager.getLogger();

    public static final int CHUNK = 30000;

    private TextTemplateStore()
    {
    }

    // ------------------------------------------------------------------
    // server

    private static final Map<String, TextTemplate> serverCache = new LinkedHashMap<>(16, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, TextTemplate> eldest)
        {
            return size() > 64;
        }
    };

    private static File dir(final MinecraftServer server)
    {
        final File d = server.getWorldPath(LevelResource.ROOT).resolve("chiselsandbits").resolve("text").toFile();
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static boolean validId(final String id)
    {
        return id != null && id.matches("[0-9a-f]{40}");
    }

    public static synchronized String store(final MinecraftServer server, final byte[] data, final TextTemplate t) throws IOException
    {
        final String id = sha1(data);
        final File f = new File(dir(server), id + ".cbtx");
        if (!f.exists())
        {
            Files.write(f.toPath(), data);
        }
        serverCache.put(id, t);
        return id;
    }

    public static synchronized byte[] rawServer(final MinecraftServer server, final String id)
    {
        if (!validId(id))
        {
            return null;
        }

        try
        {
            final File f = new File(dir(server), id + ".cbtx");
            return f.isFile() ? Files.readAllBytes(f.toPath()) : null;
        }
        catch (final IOException e)
        {
            LOGGER.error("Unable to read text template " + id, e);
            return null;
        }
    }

    public static synchronized TextTemplate server(final MinecraftServer server, final String id)
    {
        TextTemplate t = serverCache.get(id);
        if (t == null)
        {
            final byte[] data = rawServer(server, id);
            if (data == null)
            {
                return null;
            }

            try
            {
                // checked when it was made, limits may have changed since.
                t = TextTemplate.fromBytes(data, Integer.MAX_VALUE, 8, Integer.MAX_VALUE);
                serverCache.put(id, t);
            }
            catch (final IOException e)
            {
                LOGGER.error("Broken text template " + id, e);
                return null;
            }
        }
        return t;
    }

    public static void sendToClient(final ServerPlayer player, final String id)
    {
        final byte[] data = rawServer(player.server, id);
        if (data == null)
        {
            return;
        }

        final int total = (data.length + CHUNK - 1) / CHUNK;
        for (int i = 0; i < total; i++)
        {
            ChiselsAndBits.getInstance().getNetworkChannel().sendToPlayer(
              new RetroTextChunkPacket(id, i, total, Arrays.copyOfRange(data, i * CHUNK, Math.min(data.length, (i + 1) * CHUNK))), player);
        }
    }

    // uploads in progress, per player.
    private static final Map<String, ByteArrayOutputStream> uploads = new HashMap<>();

    /**
     * @return the complete upload, or null while parts are missing.
     */
    public static synchronized byte[] receiveUpload(final ServerPlayer player, final RetroTextChunkPacket p)
    {
        final String key = player.getUUID() + "/" + p.key;
        ByteArrayOutputStream bo = uploads.get(key);

        if (p.index == 0)
        {
            bo = new ByteArrayOutputStream();
            uploads.put(key, bo);
        }

        if (bo == null || p.data == null || bo.size() + p.data.length > TextTemplate.MAX_TOTAL_BYTES || p.total > TextTemplate.MAX_TOTAL_BYTES / CHUNK + 1)
        {
            uploads.remove(key);
            return null;
        }

        bo.write(p.data, 0, p.data.length);

        if (p.index == p.total - 1)
        {
            uploads.remove(key);
            return bo.toByteArray();
        }

        return null;
    }

    // ------------------------------------------------------------------
    // client

    private static final Map<String, TextTemplate>           clientCache = new HashMap<>();
    private static final Map<String, ByteArrayOutputStream> downloads   = new HashMap<>();
    private static final Set<String>                         requested   = new HashSet<>();

    /**
     * @return the template, or null while it is downloaded.
     */
    public static synchronized TextTemplate client(final String id)
    {
        if (!validId(id))
        {
            return null;
        }

        final TextTemplate t = clientCache.get(id);
        if (t == null && requested.add(id))
        {
            ChiselsAndBits.getInstance().getNetworkChannel().sendToServer(new RetroTextRequestPacket(id));
        }
        return t;
    }

    public static synchronized void putClient(final String id, final TextTemplate t)
    {
        clientCache.put(id, t);
    }

    public static synchronized void receiveDownload(final RetroTextChunkPacket p)
    {
        ByteArrayOutputStream bo = downloads.get(p.key);
        if (p.index == 0)
        {
            bo = new ByteArrayOutputStream();
            downloads.put(p.key, bo);
        }

        if (bo == null || p.data == null)
        {
            return;
        }

        bo.write(p.data, 0, p.data.length);

        if (p.index == p.total - 1)
        {
            downloads.remove(p.key);
            try
            {
                clientCache.put(p.key, TextTemplate.fromBytes(bo.toByteArray(), Integer.MAX_VALUE, 8, Integer.MAX_VALUE));
            }
            catch (final IOException e)
            {
                LOGGER.error("Unable to read text template " + p.key, e);
            }
        }
    }

    public static synchronized void clearClient()
    {
        clientCache.clear();
        downloads.clear();
        requested.clear();
    }

    public static String sha1(final byte[] data)
    {
        try
        {
            final byte[] d = MessageDigest.getInstance("SHA-1").digest(data);
            final StringBuilder sb = new StringBuilder();
            for (final byte b : d)
            {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        }
        catch (final Exception e)
        {
            throw new IllegalStateException(e);
        }
    }
}
