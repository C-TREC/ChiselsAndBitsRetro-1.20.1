package mod.chiselsandbits.fabric.retro.mixin;

import mod.chiselsandbits.retro.worldedit.WorldEditRetro;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chisels & Bits Retro: WorldEdit 7.2's block transform also turns the bits of chiseled blocks (//rotate, //flip).
 * Only applies when WorldEdit is installed; a different WorldEdit build is left alone (require 0).
 */
@Pseudo
@Mixin(targets = "com.sk89q.worldedit.extent.transform.BlockTransformExtent", remap = false)
public abstract class WorldEditBlockTransformExtentMixin
{
    @Inject(
      method = "transform(Lcom/sk89q/worldedit/world/block/BlockStateHolder;Lcom/sk89q/worldedit/math/transform/Transform;)Lcom/sk89q/worldedit/world/block/BlockStateHolder;",
      at = @At("RETURN"),
      cancellable = true,
      remap = false,
      require = 0)
    private static void chiselsandbits$turnBits(@Coerce final Object block, @Coerce final Object transform, final CallbackInfoReturnable<Object> cir)
    {
        final Object turned = WorldEditRetro.transform(cir.getReturnValue(), transform);
        if (turned != null)
        {
            cir.setReturnValue(turned);
        }
    }
}
