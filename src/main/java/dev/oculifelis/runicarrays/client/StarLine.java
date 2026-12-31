package dev.oculifelis.runicarrays.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The curved tethers of wells and relays: two star lines that part and cross, with a pixel star for the chain pulse.
 * Textures come from tools/tether_looks.py.
 */
public final class StarLine {
    private StarLine() {}

    /** One texel of the spell circle in blocks, so tethers and circles share a pixel size. */
    private static final double TEXEL = 2 * 0.55 * 1.35 / 64;
    private static final double END_FADE = 0.2;

    private static final ResourceLocation LINE = RunicArraysMod.id("textures/vfx/tether_star_line.png");
    private static final ResourceLocation STAR = RunicArraysMod.id("textures/vfx/tether_star.png");
    private static final ResourceLocation GLOW = RunicArraysMod.id("textures/vfx/tether_glow.png");

    /** Draws a tether. The lines stand still and only bright stretches run along them; particleDensity or bead_size 0,
     *  or the game's Particles setting on Minimal, leaves those out. */
    public static void drawTether(PoseStack pose, MultiBufferSource buf, Vec3 start, Vec3 end, double sag,
                                  float r, float g, float b, float alpha, int beadRgb, float beadSize, double time) {
        Path path = new Path(pose, start, end, sag);
        if (path.length < 0.05) return;
        // Pixel art needs more body than a glow; still scales to nothing with the caller's fade
        float a = Math.min(1f, alpha * 1.9f);
        float[] tint = {r, g, b};
        float[] pale = pale(r, g, b, beadRgb);
        float density = beadSize <= 0f ? 0f : RAConfig.PARTICLE_DENSITY.get().floatValue() * particleShare();
        glow(pose, buf, path, tint, a * 0.3f);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(LINE));
        strip(pose, vc, path, 0, path.length, 9, 48, 0f, 9f / 32f, tint, a);
        strip(pose, vc, path, 0, path.length, 9, 48, 23f / 32f, 1f, pale, a);
        int runs = Math.round(2 * density);
        double half = 7 * TEXEL;
        for (int k = 0; k < runs; k++) {
            double s = Mth.frac(time * 0.06 / path.length + (double) k / runs) * path.length;
            strip(pose, vc, path, s - half, s + half, 9, 48, 12f / 32f, 21f / 32f, pale, a);
        }
    }

    /** How much of the moving sparkle the game's Particles setting allows: all, half or none. */
    private static float particleShare() {
        ParticleStatus status = Minecraft.getInstance().options.particles().get();
        return status == ParticleStatus.ALL ? 1f : status == ParticleStatus.DECREASED ? 0.5f : 0f;
    }

    /** The chain pulse as a pixel star with a short trail. The trail follows the Particles setting; the star always shows the cast. */
    public static void drawPulse(PoseStack pose, MultiBufferSource buf, Vec3 start, Vec3 end, double sag, float t, int rgb, int beadRgb, double time) {
        Path path = new Path(pose, start, end, sag);
        float r = RADataReload.VfxPalette.r(rgb), g = RADataReload.VfxPalette.g(rgb), b = RADataReload.VfxPalette.b(rgb);
        float[] tint = {r, g, b};
        float[] pale = pale(r, g, b, beadRgb);
        double s = path.lengthAt(t);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(STAR));
        for (int k = Math.round(3 * particleShare()); k >= 1; k--) {
            double back = s - k * 7 * TEXEL;
            if (back > 0) sprite(pose, vc, path, path.at(back), 17, 1, 13, 32, 32, tint, 0.9f - k * 0.22f);
        }
        float twinkle = 0.82f + 0.18f * (float) Math.sin(time * 0.6);
        Vec3 p = path.at(s);
        sprite(pose, vc, path, p, 1, 1, 13, 32, 32, tint, twinkle);
        sprite(pose, vc, path, p, 1, 17, 13, 32, 32, pale, 1f);
    }

    private static void glow(PoseStack pose, MultiBufferSource buf, Path path, float[] tint, float a) {
        strip(pose, buf.getBuffer(RenderType.entityTranslucentEmissive(GLOW)), path, 0, path.length, 15, 4, 0f, 1f, tint, a);
    }

    private static float[] pale(float r, float g, float b, int beadRgb) {
        return new float[]{RADataReload.VfxPalette.r(beadRgb) * 0.65f + r * 0.35f,
                RADataReload.VfxPalette.g(beadRgb) * 0.65f + g * 0.35f,
                RADataReload.VfxPalette.b(beadRgb) * 0.65f + b * 0.35f};
    }

    /** A textured strip from s0 to s1 along the path, turned to the camera, one texture texel to one circle texel. */
    private static void strip(PoseStack pose, VertexConsumer vc, Path path, double s0, double s1, int widthTexels, int textureTexels,
                              float v0, float v1, float[] tint, float alpha) {
        s0 = Math.max(0, s0);
        s1 = Math.min(path.length, s1);
        double half = widthTexels * TEXEL / 2;
        double s = s0;
        while (s < s1 - 1e-5) {
            double next = Math.min(s1, path.nextStop(s));
            edge(pose, vc, path, s, half, textureTexels, v0, v1, tint, alpha, false);
            edge(pose, vc, path, next, half, textureTexels, v0, v1, tint, alpha, true);
            s = next;
        }
    }

    private static void edge(PoseStack pose, VertexConsumer vc, Path path, double s, double half, int textureTexels,
                             float v0, float v1, float[] tint, float alpha, boolean far) {
        Vec3 p = path.at(s);
        Vec3 side = path.side(s).scale(-half);
        float u = (float) (s / TEXEL / textureTexels);
        float a = alpha * (float) Mth.clamp(Math.min(s, path.length - s) / END_FADE, 0, 1);
        Vec3 first = far ? p.subtract(side) : p.add(side);
        Vec3 second = far ? p.add(side) : p.subtract(side);
        vertex(pose, vc, first, u, far ? v1 : v0, tint, a);
        vertex(pose, vc, second, u, far ? v0 : v1, tint, a);
    }

    /** A square cut from a sheet, facing the camera at p. */
    private static void sprite(PoseStack pose, VertexConsumer vc, Path path, Vec3 p, int x, int y, int size, int sheetW, int sheetH, float[] tint, float a) {
        Vec3 view = path.camera.subtract(p);
        Vec3 right = new Vec3(0, 1, 0).cross(view);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        double half = size * TEXEL / 2;
        Vec3 up = view.normalize().cross(right).scale(half);
        right = right.scale(half);
        float u0 = x / (float) sheetW, u1 = (x + size) / (float) sheetW, v0 = y / (float) sheetH, v1 = (y + size) / (float) sheetH;
        vertex(pose, vc, p.subtract(right).add(up), u0, v0, tint, a);
        vertex(pose, vc, p.subtract(right).subtract(up), u0, v1, tint, a);
        vertex(pose, vc, p.add(right).subtract(up), u1, v1, tint, a);
        vertex(pose, vc, p.add(right).add(up), u1, v0, tint, a);
    }

    private static void vertex(PoseStack pose, VertexConsumer vc, Vec3 p, float u, float v, float[] tint, float a) {
        PoseStack.Pose last = pose.last();
        vc.vertex(last.pose(), (float) p.x, (float) p.y, (float) p.z)
                .color(Math.min(1f, tint[0]), Math.min(1f, tint[1]), Math.min(1f, tint[2]), Mth.clamp(a, 0f, 1f))
                .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(last.normal(), 0, 1, 0).endVertex();
    }

    /** The tether's curve measured by length, so texels keep one size along it. */
    private static final class Path {
        final Vec3 camera;
        final double length;
        private final Vec3[] points;
        private final double[] at;

        Path(PoseStack pose, Vec3 start, Vec3 end, double sag) {
            Vector3f eye = new Matrix4f(pose.last().pose()).invert().transformPosition(new Vector3f());
            camera = new Vec3(eye.x, eye.y, eye.z);
            Vec3 mid = start.lerp(end, 0.5).add(0, sag, 0);
            int n = Mth.clamp((int) Math.ceil(start.distanceTo(end) * 3), 8, 32);
            points = new Vec3[n + 1];
            at = new double[n + 1];
            for (int i = 0; i <= n; i++) {
                points[i] = curve(start, mid, end, (double) i / n);
                if (i > 0) at[i] = at[i - 1] + points[i].distanceTo(points[i - 1]);
            }
            length = at[n];
        }

        private static Vec3 curve(Vec3 start, Vec3 mid, Vec3 end, double t) {
            double u = 1.0 - t;
            return start.scale(u * u).add(mid.scale(2.0 * u * t)).add(end.scale(t * t));
        }

        private int segment(double s) {
            int i = 0;
            while (i < at.length - 2 && at[i + 1] <= s) i++;
            return i;
        }

        Vec3 at(double s) {
            int i = segment(s);
            double span = at[i + 1] - at[i];
            return span < 1e-9 ? points[i] : points[i].lerp(points[i + 1], Mth.clamp((s - at[i]) / span, 0, 1));
        }

        /** Length travelled at curve position t, the measure the chain pulse is timed by. */
        double lengthAt(double t) {
            double f = Mth.clamp(t, 0, 1) * (points.length - 1);
            int i = Math.min((int) f, points.length - 2);
            return Mth.lerp(f - i, at[i], at[i + 1]);
        }

        /** Next place a strip needs an edge: a bend of the curve or the end of a fade. */
        double nextStop(double s) {
            double best = length;
            for (double stop : at) if (stop > s + 1e-6) { best = stop; break; }
            if (END_FADE > s + 1e-6) best = Math.min(best, END_FADE);
            if (length - END_FADE > s + 1e-6) best = Math.min(best, length - END_FADE);
            return best;
        }

        /** Unit vector across the strip, square to both the curve and the line of sight. */
        Vec3 side(double s) {
            double step = length / points.length;
            Vec3 dir = at(Math.min(length, s + step)).subtract(at(Math.max(0, s - step)));
            Vec3 side = dir.cross(camera.subtract(at(s)));
            if (side.lengthSqr() < 1e-8) side = dir.cross(new Vec3(0, 1, 0));
            return side.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : side.normalize();
        }
    }
}
