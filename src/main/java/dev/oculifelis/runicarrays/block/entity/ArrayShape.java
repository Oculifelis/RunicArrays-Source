package dev.oculifelis.runicarrays.block.entity;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds a regular shape of circles around a Keystone, turned any way. Blocks sit on a grid, so a corner can be up to
 * three quarters of a block off its true place. Each circle in turn is taken as a corner, the circles nearest to the
 * other true corners complete the shape, then the size and turn that suit all of them best are worked out and every
 * circle has to be within {@code tolerance} blocks of that shape.
 */
public final class ArrayShape {
    private ArrayShape() {}

    /** The circles of the best-fitting shape in order around the Keystone, or null when there is none. */
    @Nullable
    public static List<BlockPos> find(BlockPos center, Collection<BlockPos> circles, int corners, double minRadius, double maxRadius, double tolerance) {
        if (circles.size() < corners) return null;
        List<BlockPos> best = null;
        double bestError = Double.MAX_VALUE;
        double step = Math.PI * 2 / corners;
        for (BlockPos first : circles) {
            double fx = first.getX() - center.getX(), fz = first.getZ() - center.getZ();
            double r = Math.hypot(fx, fz);
            if (r < minRadius - tolerance || r > maxRadius + tolerance) continue;
            double turn = Math.atan2(fz, fx);
            List<BlockPos> shape = new ArrayList<>(corners);
            Set<BlockPos> used = new HashSet<>();
            shape.add(first);
            used.add(first);
            for (int k = 1; k < corners; k++) {
                BlockPos next = nearest(center, circles, used, Math.cos(turn + k * step) * r, Math.sin(turn + k * step) * r, tolerance * 2);
                if (next == null) break;
                shape.add(next);
                used.add(next);
            }
            if (shape.size() < corners) continue;
            double error = error(center, shape, minRadius, maxRadius);
            if (error <= tolerance && error < bestError - 1e-9) {
                best = shape;
                bestError = error;
            }
        }
        return best;
    }

    @Nullable
    private static BlockPos nearest(BlockPos center, Collection<BlockPos> circles, Set<BlockPos> used, double x, double z, double reach) {
        BlockPos found = null;
        double least = reach * reach;
        for (BlockPos p : circles) {
            double dx = p.getX() - center.getX() - x, dz = p.getZ() - center.getZ() - z;
            double d = dx * dx + dz * dz;
            if (d <= least && !used.contains(p)) {
                least = d;
                found = p;
            }
        }
        return found;
    }

    /** How far the worst corner is from the regular shape that suits all of them best. */
    private static double error(BlockPos center, List<BlockPos> shape, double minRadius, double maxRadius) {
        int n = shape.size();
        double step = Math.PI * 2 / n, radius = 0, cos = 0, sin = 0;
        for (int k = 0; k < n; k++) {
            double x = shape.get(k).getX() - center.getX(), z = shape.get(k).getZ() - center.getZ();
            radius += Math.hypot(x, z) / n;
            double turn = Math.atan2(z, x) - k * step;
            cos += Math.cos(turn);
            sin += Math.sin(turn);
        }
        if (radius < minRadius - 0.5 || radius > maxRadius + 0.5) return Double.MAX_VALUE;
        double turn = Math.atan2(sin, cos), worst = 0;
        for (int k = 0; k < n; k++) {
            double x = shape.get(k).getX() - center.getX() - Math.cos(turn + k * step) * radius;
            double z = shape.get(k).getZ() - center.getZ() - Math.sin(turn + k * step) * radius;
            worst = Math.max(worst, Math.hypot(x, z));
        }
        return worst;
    }
}
