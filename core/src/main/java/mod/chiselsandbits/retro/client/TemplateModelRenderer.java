package mod.chiselsandbits.retro.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import mod.chiselsandbits.client.model.baked.chiseled.ChiselRenderType;
import mod.chiselsandbits.client.model.baked.chiseled.ChiseledBlockBakedModel;
import mod.chiselsandbits.client.model.baked.chiseled.ChiseledBlockBakedModelManager;
import mod.chiselsandbits.item.multistate.SingleBlockMultiStateItemStack;
import mod.chiselsandbits.registrars.ModItems;
import mod.chiselsandbits.retro.fine.RetroVoxel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Chisels &amp; Bits Retro: draws text template blocks outside the world (editor preview, ghost), with the normal
 * chiseled block models (fine bits included).
 */
public final class TemplateModelRenderer
{
    private static final Map<RetroVoxel, List<BakedQuad>> QUADS = new WeakHashMap<>();

    private TemplateModelRenderer()
    {
    }

    public static synchronized List<BakedQuad> quads(final RetroVoxel voxel)
    {
        return QUADS.computeIfAbsent(voxel, v -> {
            final SingleBlockMultiStateItemStack stack = new SingleBlockMultiStateItemStack(ModItems.CHISELED_BLOCK.get(), v.toStorage());
            final List<BakedQuad> out = new ArrayList<>();
            final RandomSource random = RandomSource.create(42);
            for (final RenderType layer : new RenderType[] {RenderType.solid(), RenderType.cutout(), RenderType.cutoutMipped(), RenderType.translucent()})
            {
                final ChiseledBlockBakedModel model = ChiseledBlockBakedModelManager.getInstance().get(stack, ChiselRenderType.fromLayer(layer, false), layer);
                if (model == null || model.isEmpty())
                {
                    continue;
                }

                for (final Direction d : Direction.values())
                {
                    out.addAll(model.getQuads(null, d, random));
                }
                out.addAll(model.getQuads(null, null, random));
            }
            return out;
        });
    }

    /**
     * @param consumer usually a block sheet render type of the buffer source.
     */
    public static void render(final RetroVoxel voxel, final PoseStack pose, final VertexConsumer consumer, final float r, final float g, final float b, final int light, final int overlay)
    {
        for (final BakedQuad quad : quads(voxel))
        {
            consumer.putBulkData(pose.last(), quad, r, g, b, light, overlay);
        }
    }

    public static void render(final RetroVoxel voxel, final PoseStack pose, final MultiBufferSource buffers, final RenderType type, final int light, final int overlay)
    {
        render(voxel, pose, buffers.getBuffer(type), 1, 1, 1, light, overlay);
    }
}
