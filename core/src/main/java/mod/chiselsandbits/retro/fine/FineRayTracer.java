package mod.chiselsandbits.retro.fine;

import mod.chiselsandbits.block.entities.ChiseledBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chisels &amp; Bits Retro: block shapes stay at 1/16, so a ray can hit the 1/16 box of a split cell where the cell is
 * empty. This continues the ray through the block at its fine resolution up to the first bit that is not air.
 */
public final class FineRayTracer
{
    private FineRayTracer()
    {
    }

    public static HitResult refine(final Player player, final HitResult hit)
    {
        if (!(hit instanceof final BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK || player == null)
        {
            return hit;
        }

        final BlockPos pos = blockHit.getBlockPos();
        final BlockEntity blockEntity = player.level().getBlockEntity(pos);
        if (!(blockEntity instanceof final ChiseledBlockEntity chiseled))
        {
            return hit;
        }

        final FineCells fine = chiseled.getRetroFineCells();
        if (fine == null || fine.getCount() == 0)
        {
            return hit;
        }

        final int sub = fine.getSubdivision();
        final int r = 16 * sub;
        final Vec3 dir = player.getViewVector(0.5f);
        final Vec3 entry = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ()).scale(r);

        // start voxel: just behind the hit point.
        final Vec3 start = entry.add(dir.scale(1e-4));
        int x = clamp((int) Math.floor(start.x), r), y = clamp((int) Math.floor(start.y), r), z = clamp((int) Math.floor(start.z), r);
        Direction face = blockHit.getDirection();

        final int stepX = dir.x > 0 ? 1 : -1, stepY = dir.y > 0 ? 1 : -1, stepZ = dir.z > 0 ? 1 : -1;
        final double tDeltaX = dir.x == 0 ? Double.MAX_VALUE : Math.abs(1 / dir.x);
        final double tDeltaY = dir.y == 0 ? Double.MAX_VALUE : Math.abs(1 / dir.y);
        final double tDeltaZ = dir.z == 0 ? Double.MAX_VALUE : Math.abs(1 / dir.z);
        double tMaxX = dir.x == 0 ? Double.MAX_VALUE : ((stepX > 0 ? x + 1 : x) - entry.x) / dir.x;
        double tMaxY = dir.y == 0 ? Double.MAX_VALUE : ((stepY > 0 ? y + 1 : y) - entry.y) / dir.y;
        double tMaxZ = dir.z == 0 ? Double.MAX_VALUE : ((stepZ > 0 ? z + 1 : z) - entry.z) / dir.z;
        double t = 0;

        for (int i = 0; i < 3 * r + 3; i++)
        {
            if (x < 0 || y < 0 || z < 0 || x >= r || y >= r || z >= r)
            {
                return hit;
            }

            if (!chiseled.retroGetFine(sub, x, y, z).isAir())
            {
                if (i == 0)
                {
                    return hit;
                }

                final Vec3 local = entry.add(dir.scale(t)).scale(1d / r);
                return new BlockHitResult(local.add(pos.getX(), pos.getY(), pos.getZ()), face, pos, blockHit.isInside());
            }

            if (tMaxX <= tMaxY && tMaxX <= tMaxZ)
            {
                x += stepX;
                t = tMaxX;
                tMaxX += tDeltaX;
                face = stepX > 0 ? Direction.WEST : Direction.EAST;
            }
            else if (tMaxY <= tMaxZ)
            {
                y += stepY;
                t = tMaxY;
                tMaxY += tDeltaY;
                face = stepY > 0 ? Direction.DOWN : Direction.UP;
            }
            else
            {
                z += stepZ;
                t = tMaxZ;
                tMaxZ += tDeltaZ;
                face = stepZ > 0 ? Direction.NORTH : Direction.SOUTH;
            }
        }

        return hit;
    }

    private static int clamp(final int v, final int r)
    {
        return Math.max(0, Math.min(r - 1, v));
    }
}
