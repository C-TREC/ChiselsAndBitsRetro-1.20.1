package mod.chiselsandbits.retro.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import mod.chiselsandbits.client.render.ModRenderTypes;
import mod.chiselsandbits.retro.RetroConfig;
import mod.chiselsandbits.retro.fine.RetroVoxel;
import mod.chiselsandbits.retro.item.TextTemplateItem;
import mod.chiselsandbits.retro.text.TextPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chisels &amp; Bits Retro: see-through preview of a held text template where it would go (red when it does not fit).
 */
public final class TextGhostRenderer
{
    private static final BufferBuilderTransparent BUFFER = new BufferBuilderTransparent();

    private TextGhostRenderer()
    {
    }

    public static void render(final PoseStack poseStack)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !RetroConfig.textToolEnabled())
        {
            return;
        }

        final ItemStack stack = mc.player.getMainHandItem();
        if (!(stack.getItem() instanceof TextTemplateItem) || !(mc.hitResult instanceof final BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK)
        {
            return;
        }

        final BlockPos pos = hit.getBlockPos();
        final TextPlacement placed = TextTemplateItem.placementFor(mc.level, stack, mc.player, pos, hit.getDirection(), hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ()));
        if (placed == null)
        {
            return;
        }

        final boolean fits = placed.check(mc.level, mc.player) == null;
        final float r = 1, g = fits ? 1 : 0.35f, b = fits ? 1 : 0.35f;

        final Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        final RenderType type = ModRenderTypes.GHOST_BLOCK_PREVIEW.get();
        BUFFER.setAlphaPercentage(0.5f);
        BUFFER.begin(type.mode(), type.format());
        for (int i = 0; i < placed.voxels.length; i++)
        {
            final RetroVoxel v = placed.voxels[i];
            if (v == null)
            {
                continue;
            }

            final BlockPos p = placed.positions[i];
            poseStack.pushPose();
            poseStack.translate(p.getX() - camera.x - 0.000125, p.getY() - camera.y + 0.000125, p.getZ() - camera.z - 0.000125);
            poseStack.scale(1.001f, 1.001f, 1.001f);
            TemplateModelRenderer.render(v, poseStack, BUFFER, r, g, b, 15728880, OverlayTexture.NO_OVERLAY);
            poseStack.popPose();
        }
        type.end(BUFFER, RenderSystem.getVertexSorting());
    }

    private static final class BufferBuilderTransparent extends BufferBuilder
    {
        private float alphaPercentage = 1;

        BufferBuilderTransparent()
        {
            super(2097152);
        }

        void setAlphaPercentage(final float alphaPercentage)
        {
            this.alphaPercentage = Math.max(0, Math.min(1, alphaPercentage));
        }

        @Override
        public VertexConsumer color(final int red, final int green, final int blue, final int alpha)
        {
            return super.color(red, green, blue, (int) (alpha * alphaPercentage));
        }

        @Override
        public void vertex(final float x, final float y, final float z, final float red, final float green, final float blue, final float alpha, final float texU,
          final float texV, final int overlayUV, final int lightmapUV, final float normalX, final float normalY, final float normalZ)
        {
            super.vertex(x, y, z, red, green, blue, alpha * alphaPercentage, texU, texV, overlayUV, lightmapUV, normalX, normalY, normalZ);
        }
    }
}
