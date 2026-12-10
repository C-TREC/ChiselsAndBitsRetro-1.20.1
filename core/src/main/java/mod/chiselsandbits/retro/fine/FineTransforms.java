package mod.chiselsandbits.retro.fine;

import mod.chiselsandbits.api.util.VectorUtils;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Chisels &amp; Bits Retro: the turns and mirrors of the 1/16 storage as matrices, so fine cells move exactly like the
 * cells around them.
 */
public final class FineTransforms
{
    private FineTransforms()
    {
    }

    /**
     * The matrix of {@link VectorUtils#rotate90Degrees(Vec3, Direction.Axis)} applied count times.
     */
    public static int[] rotation(final Direction.Axis axis, final int count)
    {
        final int[] m = new int[9];
        final Vec3[] basis = new Vec3[] {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
        for (int col = 0; col < 3; col++)
        {
            Vec3 v = basis[col];
            for (int i = 0; i < count; i++)
            {
                v = VectorUtils.rotate90Degrees(v, axis);
            }
            m[col] = (int) Math.round(v.x());
            m[3 + col] = (int) Math.round(v.y());
            m[6 + col] = (int) Math.round(v.z());
        }
        return m;
    }

    public static int[] mirror(final Direction.Axis axis)
    {
        return new int[] {
          axis == Direction.Axis.X ? -1 : 1, 0, 0,
          0, axis == Direction.Axis.Y ? -1 : 1, 0,
          0, 0, axis == Direction.Axis.Z ? -1 : 1
        };
    }

    public static boolean isIdentity(final int[] m)
    {
        return m[0] == 1 && m[4] == 1 && m[8] == 1;
    }
}
