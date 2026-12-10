package mod.chiselsandbits.api.util;

import com.communi.suggestu.scena.core.entity.IEntityInformationManager;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Utility class for dealing with raytracing.
 */
public class RayTracingUtils
{

    private RayTracingUtils()
    {
        throw new IllegalStateException("Can not instantiate an instance of: RayTracingUtils. This is a utility class");
    }

    /**
     * Performs a raytrace result within the given reach distance of the given player.
     *
     * @param playerEntity The player to run a raytrace for.
     * @return The raytrace result.
     */
    public static HitResult rayTracePlayer(final Player playerEntity) {
        final double reachAttributeValue = IEntityInformationManager.getInstance().getBlockReachDistance(playerEntity);
        final double reachDistance = playerEntity.isCreative() ? reachAttributeValue : reachAttributeValue - 0.5D;

        return fineHitRefiner.apply(playerEntity, playerEntity.pick(reachDistance, 0.5f, true));
    }

    // Chisels & Bits Retro: re-traces hits on blocks with fine bits at their own resolution.
    private static java.util.function.BiFunction<Player, HitResult, HitResult> fineHitRefiner = (player, hit) -> hit;

    /**
     * Chisels &amp; Bits Retro: sets the hook that corrects block hits on blocks with fine (1/32 - 1/128) bits, whose
     * collision boxes are only 1/16 accurate.
     *
     * @param refiner The hook.
     */
    public static void setFineHitRefiner(final java.util.function.BiFunction<Player, HitResult, HitResult> refiner) {
        fineHitRefiner = refiner;
    }

    public static Vec3i getFullFacingVector(final Player playerEntity) {
        final Vec3 facingVector = playerEntity.getLookAngle();

        return new Vec3i(
          facingVector.x() < 0 ? -1 : 1,
          facingVector.y() < 0 ? -1 : 1,
          facingVector.z() < 0 ? -1 : 1
        );
    }
}
