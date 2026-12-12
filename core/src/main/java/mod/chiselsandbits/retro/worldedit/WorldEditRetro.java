package mod.chiselsandbits.retro.worldedit;

import com.communi.suggestu.scena.core.IScenaPlatform;
import com.mojang.logging.LogUtils;
import mod.chiselsandbits.block.ChiseledBlock;
import mod.chiselsandbits.block.entities.ChiseledBlockEntity;
import mod.chiselsandbits.retro.fine.FineTransforms;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Chisels & Bits Retro: WorldEdit //rotate and //flip (and rotated / flipped pastes) also turn the bits inside chiseled
 * blocks, as the 1.7.10 version did. WorldEdit itself only turns block state properties, the bits are block entity
 * data it does not know.
 * <p>
 * Called by the loader mixins at the end of WorldEdit 7.2's BlockTransformExtent.transform. WorldEdit is only reached
 * by reflection, so this class works with and without it and needs no WorldEdit at build time. Fails open: anything
 * unexpected keeps WorldEdit's own result.
 */
public final class WorldEditRetro
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String FORGE_NBT_CONVERTER  = "com.sk89q.worldedit.forge.internal.NBTConverter";
    private static final String FABRIC_NBT_CONVERTER = "com.sk89q.worldedit.fabric.internal.NBTConverter";

    private static Glue    glue;
    private static boolean glueFailed;
    private static boolean errorLogged;

    private WorldEditRetro()
    {
        throw new IllegalStateException("Can not instantiate an instance of: WorldEditRetro. This is a utility class");
    }

    private record Glue(
      Class<?> baseBlock,
      Method hasNbtData,
      Method getNbtData,
      Method toBaseBlock,
      Method getBlockType,
      Method blockTypeId,
      Method isIdentity,
      Method apply,
      Method vectorAt,
      Method getX,
      Method getY,
      Method getZ,
      Method toNative,
      Method fromNative)
    {
    }

    /**
     * @param block     WorldEdit's transformed block (a BlockStateHolder)
     * @param transform the WorldEdit Transform it was turned by
     * @return the block with its chiseled data turned the same way, or null to keep WorldEdit's result
     */
    @Nullable
    public static Object transform(@Nullable final Object block, @Nullable final Object transform)
    {
        if (block == null || transform == null)
            return null;

        try
        {
            final Glue g = glue();
            if (g == null || !g.baseBlock().isInstance(block) || !(Boolean) g.hasNbtData().invoke(block))
                return null;

            final String typeId = (String) g.blockTypeId().invoke(g.getBlockType().invoke(block));
            final Block mcBlock = BuiltInRegistries.BLOCK.get(new ResourceLocation(typeId));
            if (!(mcBlock instanceof ChiseledBlock) || (Boolean) g.isIdentity().invoke(transform))
                return null;

            final int[] m = matrix(g, transform);
            if (m == null || FineTransforms.isIdentity(m))
                return null;

            final MinecraftServer server = IScenaPlatform.getInstance().getCurrentServer();
            if (server == null)
                return null;

            final CompoundTag tag = (CompoundTag) g.toNative().invoke(null, g.getNbtData().invoke(block));
            final CompoundTag turned = ChiseledBlockEntity.retroTransformedTag(tag, mcBlock.defaultBlockState(), server.overworld(), m);
            if (turned == null)
                return null;

            return g.toBaseBlock().invoke(block, g.fromNative().invoke(null, turned));
        }
        catch (final Throwable throwable)
        {
            if (!errorLogged)
            {
                errorLogged = true;
                LOGGER.error("Unable to turn a chiseled block for WorldEdit, it keeps its bits as they are (logged once).", throwable);
            }
            return null;
        }
    }

    /**
     * @return the linear part of the transform as a row major 3x3 matrix of -1 / 0 / 1, or null when it is not made of
     * quarter turns and mirrors (WorldEdit allows any angle, the bits can only follow quarter turns).
     */
    @Nullable
    private static int[] matrix(final Glue g, final Object transform) throws ReflectiveOperationException
    {
        final double[] origin = applied(g, transform, 0, 0, 0);
        final double[][] columns = {
          applied(g, transform, 1, 0, 0),
          applied(g, transform, 0, 1, 0),
          applied(g, transform, 0, 0, 1)
        };

        final int[] m = new int[9];
        for (int col = 0; col < 3; col++)
        {
            int nonZero = 0;
            for (int row = 0; row < 3; row++)
            {
                final double value = columns[col][row] - origin[row];
                final long rounded = Math.round(value);
                if (Math.abs(value - rounded) > 1e-6 || Math.abs(rounded) > 1)
                    return null;

                m[row * 3 + col] = (int) rounded;
                nonZero += rounded != 0 ? 1 : 0;
            }

            if (nonZero != 1)
                return null;
        }

        for (int row = 0; row < 3; row++)
        {
            if (Math.abs(m[row * 3]) + Math.abs(m[row * 3 + 1]) + Math.abs(m[row * 3 + 2]) != 1)
                return null;
        }

        return m;
    }

    private static double[] applied(final Glue g, final Object transform, final double x, final double y, final double z) throws ReflectiveOperationException
    {
        final Object vector = g.apply().invoke(transform, g.vectorAt().invoke(null, x, y, z));
        return new double[] {(Double) g.getX().invoke(vector), (Double) g.getY().invoke(vector), (Double) g.getZ().invoke(vector)};
    }

    private static boolean isPresent(final String className, final ClassLoader loader)
    {
        try
        {
            Class.forName(className, false, loader);
            return true;
        }
        catch (final ClassNotFoundException | LinkageError e)
        {
            return false;
        }
    }

    @Nullable
    private static synchronized Glue glue()
    {
        if (glue != null || glueFailed)
            return glue;

        try
        {
            final ClassLoader loader = WorldEditRetro.class.getClassLoader();
            final Class<?> baseBlock = Class.forName("com.sk89q.worldedit.world.block.BaseBlock", false, loader);
            final Class<?> blockType = Class.forName("com.sk89q.worldedit.world.block.BlockType", false, loader);
            final Class<?> transform = Class.forName("com.sk89q.worldedit.math.transform.Transform", false, loader);
            final Class<?> vector = Class.forName("com.sk89q.worldedit.math.Vector3", false, loader);
            final Class<?> jnbtCompound = Class.forName("com.sk89q.jnbt.CompoundTag", false, loader);

            // the WorldEdit jar carries both loaders' converters: the other loader's one may even resolve (it is only
            // wrong once called), so this loader's comes first.
            final boolean fabric = isPresent("net.fabricmc.loader.api.FabricLoader", loader);
            final String[] converters = fabric
              ? new String[] {FABRIC_NBT_CONVERTER, FORGE_NBT_CONVERTER}
              : new String[] {FORGE_NBT_CONVERTER, FABRIC_NBT_CONVERTER};

            Method toNative = null;
            Method fromNative = null;
            for (final String converter : converters)
            {
                try
                {
                    final Class<?> c = Class.forName(converter, false, loader);
                    toNative = c.getMethod("toNative", jnbtCompound);
                    fromNative = c.getMethod("fromNative", CompoundTag.class);
                    break;
                }
                catch (final ReflectiveOperationException | LinkageError ignored)
                {
                    // not this loader's WorldEdit
                }
            }
            if (toNative == null || fromNative == null)
                throw new ClassNotFoundException("WorldEdit NBTConverter");

            glue = new Glue(
              baseBlock,
              baseBlock.getMethod("hasNbtData"),
              baseBlock.getMethod("getNbtData"),
              baseBlock.getMethod("toBaseBlock", jnbtCompound),
              baseBlock.getMethod("getBlockType"),
              blockType.getMethod("getId"),
              transform.getMethod("isIdentity"),
              transform.getMethod("apply", vector),
              vector.getMethod("at", double.class, double.class, double.class),
              vector.getMethod("getX"),
              vector.getMethod("getY"),
              vector.getMethod("getZ"),
              toNative,
              fromNative);
            LOGGER.info("WorldEdit found: //rotate and //flip also turn the bits of chiseled blocks.");
        }
        catch (final ReflectiveOperationException | LinkageError e)
        {
            glueFailed = true;
            LOGGER.warn("WorldEdit is there but its classes are not the expected 7.2 ones, chiseled blocks will not turn with //rotate and //flip.", e);
        }

        return glue;
    }
}
