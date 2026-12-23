package dev.oculifelis.runicarrays.client;

import dev.oculifelis.runicarrays.config.RAConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.data.RADataReload;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class RunicVfx {
    private RunicVfx() {}

    /**
     * Direction B circle: the school ring (painted in the school's colours) spins, multiplied by ring_color; the shared
     * greyscale core counter-rotates on top, tinted by core_color. Both come from the school style data.
     */
    public static void drawMagicCircle(PoseStack pose, MultiBufferSource buf, RADataReload.SchoolStyle style,
                                       float radius, float time, float bloomFactor, float opacity) {
        drawMagicCircle(pose, buf, style, radius, (double) time, bloomFactor, opacity);
    }

    public static void drawMagicCircle(PoseStack pose, MultiBufferSource buf, RADataReload.SchoolStyle style,
                                       float radius, double time, float bloomFactor, float opacity) {
        drawLayers(pose, buf, style, radius, time, bloomFactor, opacity, CircleGeometry.haloOffset(bloomFactor));
    }

    public static void drawMarkerCircle(PoseStack pose, MultiBufferSource buf, RADataReload.SchoolStyle style,
                                        float radius, double time, float opacity) {
        drawLayers(pose, buf, style, radius, time, 0.18f, opacity, CircleGeometry.MARKER_HALO_OFFSET);
    }

    private static void drawLayers(PoseStack pose, MultiBufferSource buf, RADataReload.SchoolStyle style,
                                   float radius, double time, float bloomFactor, float opacity, double haloOffset) {
        int a1 = Math.min(255, Math.max(0, (int) (opacity * 255)));

        // Outer school ring, colours come from the texture times ring_color
        int rc = style.ringColor();
        VertexConsumer ring = buf.getBuffer(RenderType.entityTranslucentEmissive(style.texture()));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, 2.2 * style.spinSpeed())));
        float outerR = radius * (1.0f + bloomFactor * 0.38f);
        emitFlatQuad(pose.last(), ring, outerR, (rc >> 16) & 0xFF, (rc >> 8) & 0xFF, rc & 0xFF, a1);
        pose.popPose();

        // Counter-rotating core tinted by the school; 0.62 keeps its 40 px texture at the ring's pixel size
        int rgb = style.coreColor();
        VertexConsumer core = buf.getBuffer(RenderType.entityTranslucentEmissive(style.coreTexture()));
        pose.pushPose();
        pose.translate(0, CircleGeometry.CORE_OFFSET, 0);
        pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, -3.8 * style.spinSpeed())));
        float innerR = radius * (0.62f + bloomFactor * 0.28f);
        emitFlatQuad(pose.last(), core, innerR, (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Math.min(255, (int) (opacity * 245)));
        pose.popPose();

        // Cast halo: the core rises and widens in the school's secondary colour while the bloom fades
        if (bloomFactor > 0.02f) {
            int rgb2 = style.secondaryColor();
            pose.pushPose();
            pose.translate(0, haloOffset, 0);
            pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, 6.0)));
            float haloR = radius * (0.85f + (1.0f - bloomFactor) * 0.9f);
            emitFlatQuad(pose.last(), core, haloR, (rgb2 >> 16) & 0xFF, (rgb2 >> 8) & 0xFF, rgb2 & 0xFF, Math.min(255, (int) (bloomFactor * 230)));
            pose.popPose();
        }
    }

    private static void emitFlatQuad(PoseStack.Pose last, VertexConsumer vc, float r, int red, int green, int blue, int alpha) {
        Matrix4f m = last.pose();
        int light = LightTexture.FULL_BRIGHT;
        int ov = OverlayTexture.NO_OVERLAY;
        vc.vertex(m, -r, 0f, -r).color(red, green, blue, alpha).uv(0f, 0f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, 1, 0).endVertex();
        vc.vertex(m, -r, 0f,  r).color(red, green, blue, alpha).uv(0f, 1f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, 1, 0).endVertex();
        vc.vertex(m,  r, 0f,  r).color(red, green, blue, alpha).uv(1f, 1f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, 1, 0).endVertex();
        vc.vertex(m,  r, 0f, -r).color(red, green, blue, alpha).uv(1f, 0f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, 1, 0).endVertex();
        vc.vertex(m,  r, 0f, -r).color(red, green, blue, alpha).uv(1f, 0f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, -1, 0).endVertex();
        vc.vertex(m,  r, 0f,  r).color(red, green, blue, alpha).uv(1f, 1f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, -1, 0).endVertex();
        vc.vertex(m, -r, 0f,  r).color(red, green, blue, alpha).uv(0f, 1f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, -1, 0).endVertex();
        vc.vertex(m, -r, 0f, -r).color(red, green, blue, alpha).uv(0f, 0f).overlayCoords(ov).uv2(light).normal(last.normal(), 0, -1, 0).endVertex();
    }

    /**
     * Mana tether: a soft glow sleeve around a thin bright thread on a sagging curve, with two beads that glide along it.
     * Lightning blending is additive, so the sleeve brightens what is behind it instead of hiding it.
     */
    public static void drawTether(PoseStack pose, MultiBufferSource buf, Vec3 start, Vec3 end, double sag,
                                  float r, float g, float b, float alpha, float width, int beadRgb, float beadSize, double time) {
        Vec3 mid = start.lerp(end, 0.5).add(0, sag, 0);
        int segs = 16;
        float shimmer = 0.85f + 0.15f * (float) Math.sin(time * 0.21);
        Vec3 prev = start;
        for (int i = 1; i <= segs; i++) {
            Vec3 p = curve(start, mid, end, (double) i / segs);
            drawRibbon(pose, buf, prev, p, r * 0.6f, g * 0.6f, b * 0.7f, alpha * 0.5f * shimmer, width * 2.6f);
            drawRibbon(pose, buf, prev, p, Math.min(1f, r + 0.18f), Math.min(1f, g + 0.18f), Math.min(1f, b + 0.18f), alpha, width * 0.55f);
            prev = p;
        }
        if (beadSize <= 0f) return;
        double length = start.distanceTo(end) + Math.abs(sag);
        float speed = (float) (0.06 / Math.max(1.0, length * 0.5));      // about the same blocks per tick on any length
        int beadCount = (int) Math.round(2 * RAConfig.PARTICLE_DENSITY.get());
        for (int k = 0; k < beadCount; k++) {
            float t = (float) ((time * speed + (double) k / beadCount) % 1.0);
            float fade = Math.min(1f, Math.min(t, 1f - t) * 8f);         // grow out of the source, shrink into the target
            Vec3 p = curve(start, mid, end, t);
            drawBead(pose, buf, p, beadSize * fade, r, g, b, beadRgb, alpha + 0.4f);
        }
    }

    /** A travelling bead: a tinted glow shell around a small pale core. */
    public static void drawBead(PoseStack pose, MultiBufferSource buf, Vec3 p, float size, float r, float g, float b, int coreRgb, float alpha) {
        if (size <= 0.001f) return;
        float a = Math.min(1f, alpha);
        drawCrystal(pose, buf, p.x, p.y, p.z, size * 1.9f, size * 1.9f, r * 0.8f, g * 0.8f, b * 0.9f, a * 0.6f);
        // pale core, leaning a third of the way toward the tether colour so each tether keeps its own bead
        drawCrystal(pose, buf, p.x, p.y, p.z, size, size * 1.15f,
                RADataReload.VfxPalette.r(coreRgb) * 0.65f + r * 0.35f,
                RADataReload.VfxPalette.g(coreRgb) * 0.65f + g * 0.35f,
                RADataReload.VfxPalette.b(coreRgb) * 0.65f + b * 0.35f, a);
    }

    public static Vec3 curve(Vec3 start, Vec3 mid, Vec3 end, double t) {
        double u = 1.0 - t;
        return start.scale(u * u).add(mid.scale(2.0 * u * t)).add(end.scale(t * t));
    }

    public static void drawCrystal(PoseStack pose, MultiBufferSource buf, double cx, double cy, double cz,
                                   float radius, float halfHeight, float r, float g, float b, float a) {
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        Matrix4f m = pose.last().pose();
        Vec3 top = new Vec3(cx, cy + halfHeight, cz);
        Vec3 bot = new Vec3(cx, cy - halfHeight, cz);
        Vec3[] ring = {
                new Vec3(cx + radius, cy, cz),
                new Vec3(cx, cy, cz + radius),
                new Vec3(cx - radius, cy, cz),
                new Vec3(cx, cy, cz - radius)
        };
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = ring[i];
            Vec3 p1 = ring[(i + 1) % 4];
            emitQuad(m, vc, top, top, p1, p0, r, g, b, a);
            emitQuad(m, vc, bot, bot, p0, p1, r * 0.78f, g * 0.78f, b * 0.92f, a);
        }
    }

    public static void drawRing(PoseStack pose, MultiBufferSource buf, double cx, double cy, double cz,
                                float radius, float r, float g, float b, float a) {
        VertexConsumer lines = buf.getBuffer(RenderType.lines());
        int segs = 28;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            drawLine(pose, lines,
                    new Vec3(cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius),
                    new Vec3(cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius), r, g, b, a);
        }
    }

    public static void drawRibbon(PoseStack pose, MultiBufferSource buf, Vec3 start, Vec3 end,
                                  float r, float g, float b, float alpha, float width) {
        Vec3 dir = end.subtract(start);
        double len = dir.length();
        if (len < 0.01) return;
        Vec3 unit = dir.scale(1.0 / len);
        Vec3 up = Math.abs(unit.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = unit.cross(up).normalize().scale(width);
        Vec3 orthoUp = right.cross(unit).normalize().scale(width);

        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        Matrix4f m = pose.last().pose();
        emitQuad(m, vc, start.subtract(right), start.add(right), end.add(right), end.subtract(right), r, g, b, alpha);
        emitQuad(m, vc, start.subtract(orthoUp), start.add(orthoUp), end.add(orthoUp), end.subtract(orthoUp), r, g, b, alpha);
    }

    private static void emitQuad(Matrix4f m, VertexConsumer vc, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 p4,
                                 float r, float g, float b, float a) {
        vc.vertex(m, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p4.x, (float) p4.y, (float) p4.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p4.x, (float) p4.y, (float) p4.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a).endVertex();
        vc.vertex(m, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a).endVertex();
    }

    public static void drawLine(PoseStack pose, VertexConsumer vc, Vec3 a, Vec3 b, float r, float g, float bCol, float alpha) {
        PoseStack.Pose last = pose.last();
        Vec3 n = b.subtract(a);
        double len = n.length();
        float nx = len > 1e-5 ? (float) (n.x / len) : 0f;
        float ny = len > 1e-5 ? (float) (n.y / len) : 1f;
        float nz = len > 1e-5 ? (float) (n.z / len) : 0f;
        vc.vertex(last.pose(), (float) a.x, (float) a.y, (float) a.z).color(r, g, bCol, alpha).normal(last.normal(), nx, ny, nz).endVertex();
        vc.vertex(last.pose(), (float) b.x, (float) b.y, (float) b.z).color(r, g, bCol, alpha).normal(last.normal(), nx, ny, nz).endVertex();
    }
}
