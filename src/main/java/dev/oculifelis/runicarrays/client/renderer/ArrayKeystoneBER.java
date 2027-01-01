package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.client.ArrayRingPainter.Ring;
import dev.oculifelis.runicarrays.client.ArrayRings;
import dev.oculifelis.runicarrays.client.RunicVfx;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * The Grand Array's light. Lines join the circles as soon as the shape is right, and a loaded Keystone wears its own
 * small ring. Charging draws a wide ring around the circles, then lifts two more above it that turn against each other,
 * with the spell's circle on top.
 */
public class ArrayKeystoneBER implements BlockEntityRenderer<ArrayKeystoneBlockEntity> {
    /** A texel of the rings is as large as one of the small spell circles. */
    private static final double TEXEL = 2 * 0.55 * 1.35 / 64;
    private static final double TAU = Math.PI * 2;
    private static final double GROUND = 0.80, TOP_RISE = 5.5;
    private static final float ALPHA = 0.9f;

    private final BlockEntityRenderDispatcher dispatcher;

    public ArrayKeystoneBER(BlockEntityRendererProvider.Context ctx) { dispatcher = ctx.getBlockEntityRenderDispatcher(); }

    @Override
    public void render(ArrayKeystoneBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        List<BlockPos> corners = be.getCorners();
        if (be.getLevel() == null || corners.isEmpty()) return;
        double time = be.getLevel().getGameTime() + (double) partialTick;
        ArrayKeystoneBlockEntity.Display show = be.clientDisplay(time);
        AbstractSpell spell = be.getActiveSpell();
        boolean loaded = spell != null && spell != SpellRegistry.none();
        RADataReload.SchoolStyle style = RADataReload.clientStyle(loaded ? RADataReload.schoolOf(spell) : null);
        float opacity = RAConfig.CIRCLE_BLOOM_OPACITY.get().floatValue();

        int n = corners.size();
        Vec3[] points = new Vec3[n];
        double[] angles = new double[n];
        double radius = 0;
        for (int i = 0; i < n; i++) {
            BlockPos c = corners.get(i), o = be.getBlockPos();
            points[i] = new Vec3(c.getX() - o.getX(), 0, c.getZ() - o.getZ());
            angles[i] = Math.atan2(points[i].z, points[i].x);
            radius += points[i].length() / n;
        }

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        Draw draw = new Draw(pose, buf, style, Math.min(1f, opacity / 0.85f));
        double t = show.spin();
        float charge = show.charge(), flash = show.flash(), open = show.open();
        draw.lines(points, 1, GROUND - 0.01, 0.76, 1, ArrayRings.strip(style.texture()), 9, 1f, t * 0.012, 0.3f + 0.3f * charge);
        if (loaded) {
            for (int i = 0; i < n; i++) {
                // A circle that holds a spell of its own shows that one
                if (be.getLevel().getBlockEntity(corners.get(i)) instanceof SpellCircleNodeBlockEntity node && holdsSpell(node)) continue;
                circle(pose, buf, style, points[i].x, GROUND + 0.0125, points[i].z, t + i * 9, 0f, opacity);
            }
            draw.ring(Ring.KEYSTONE, 1.55, GROUND, -Math.toRadians(t * 1.6 % 360), angle -> 1, angle -> 0.35 * flash);
            if (open > 0) rings(draw, show, be.getBlockPos().getCenter(), points, angles, radius, opacity);
        }
        pose.popPose();
    }

    private void rings(Draw draw, ArrayKeystoneBlockEntity.Display show, Vec3 center, Vec3[] points, double[] angles, double radius, float opacity) {
        int n = points.length, step = n == 6 ? 2 : 1;
        double t = show.spin(), open = show.open() * 2.6, charge = show.charge(), flash = show.flash();

        // The wide ring grows out of every circle at once, and the charge then runs along it the same way
        double drawn = smooth(open - 0.9) * 1.5;
        draw.ring(Ring.GROUND, radius + 1.75, GROUND, Math.toRadians(t * 0.35 % 360),
                angle -> smooth((drawn - near(angles, angle)) / 0.2),
                angle -> (charge > 0.001 ? 0.42 * smooth((charge * 1.45 - near(angles, angle)) / 0.25) : 0) + 0.8 * flash);

        for (int i = 0; i < 2; i++) {
            double risen = smooth(open - 1.1 - i * 0.4);
            if (risen < 0.01) continue;
            double size = radius * (i == 0 ? 0.62 : 0.34), height = i == 0 ? 2.9 : 4.7;
            double y = GROUND + (height - GROUND) * risen + Math.sin(t * 0.05 + i) * 0.06 * risen;
            double turn = Math.toRadians((i == 0 ? -1 : 1) * (t * (0.8 + i * 0.7) % 360));
            draw.ring(i == 0 ? Ring.MIDDLE : Ring.TOP, size, y, turn, angle -> risen, angle -> 0.3 * charge + 0.8 * flash);
            double reach = size - (i == 0 ? 0.62 : 0.57);
            if (reach < 0.2) continue;
            Vec3[] inner = new Vec3[n];
            for (int k = 0; k < n; k++) inner[k] = new Vec3(Math.cos(turn + TAU * k / n) * reach, 0, Math.sin(turn + TAU * k / n) * reach);
            draw.lines(inner, step, y - 0.01, 0.01, smooth(risen * 2 - 1), ArrayRings.line(draw.style.texture()), 3, 1f, t * 0.012, 0.12f);
        }

        float top = (float) smooth(show.open() * 3 - 2);
        double y = GROUND + TOP_RISE * smooth(open - 1.7);
        if (top < 0.01f) return;
        if (y > 2.7) {
            Vec3 eye = dispatcher.camera.getPosition();
            draw.beam(2.6, y, eye.subtract(center), top * 0.8f / ALPHA, t * 0.02, (float) (0.5 * charge));
        }
        circle(draw.pose, draw.buf, draw.style, 0, y, 0, t * 1.5, (float) (0.3 * charge + 0.6 * flash), opacity * top);
    }

    private static boolean holdsSpell(SpellCircleNodeBlockEntity node) {
        AbstractSpell spell = node.getActiveSpell();
        return spell != null && spell != SpellRegistry.none();
    }

    private static void circle(PoseStack pose, MultiBufferSource buf, RADataReload.SchoolStyle style, double x, double y, double z,
                               double time, float bloom, float opacity) {
        pose.pushPose();
        pose.translate(x, y, z);
        RunicVfx.drawMagicCircle(pose, buf, style, 0.55f * style.ringScale(), time, bloom, opacity);
        pose.popPose();
    }

    /** 0 at a circle, 1 halfway to the next one. */
    private static double near(double[] angles, double angle) {
        double least = Math.PI;
        for (double a : angles) least = Math.min(least, Math.abs(Math.IEEEremainder(angle - a, TAU)));
        return least * angles.length / Math.PI;
    }

    private static double smooth(double x) {
        x = Math.clamp(x, 0.0, 1.0);
        return x * x * (3 - 2 * x);
    }

    /** One frame's drawing. Every part goes down plainly first and then once more as added light where it glows. */
    private record Draw(PoseStack pose, MultiBufferSource buf, RADataReload.SchoolStyle style, float opacity) {
        void ring(Ring ring, double radius, double y, double turn, DoubleUnaryOperator alpha, DoubleUnaryOperator light) {
            int texels = Math.max(ring.inner() + 8, (int) Math.round(radius / TEXEL));
            ArrayRings.Sheet sheet = ArrayRings.ring(style.texture(), ring, texels);
            int parts = ring == Ring.GROUND ? 96 : 48;
            double inner = texels - ring.inner(), outer = (texels + 1) / Math.cos(Math.PI / parts);
            float[] lit = new float[parts];
            boolean any = false;
            VertexConsumer vc = buf.getBuffer(sheet.plain);
            for (int i = 0; i < parts; i++) {
                double middle = turn + (i + 0.5) * TAU / parts;
                float a = (float) alpha.applyAsDouble(middle);
                if (a < 0.01f) continue;
                part(vc, i, parts, inner, outer, y, turn, sheet.size, a * ALPHA * opacity);
                lit[i] = a * ALPHA * opacity * (float) light.applyAsDouble(middle);
                any |= lit[i] > 0.01f;
            }
            if (!any) return;
            vc = buf.getBuffer(sheet.light);
            for (int i = 0; i < parts; i++) if (lit[i] > 0.01f) part(vc, i, parts, inner, outer, y, turn, sheet.size, lit[i]);
        }

        private void part(VertexConsumer vc, int i, int parts, double inner, double outer, double y, double turn, int size, float alpha) {
            for (int k = 0; k < 4; k++) {
                double angle = (k < 2 ? i : i + 1) * TAU / parts, r = k == 0 || k == 3 ? inner : outer;
                vertex(vc, Math.cos(angle + turn) * r * TEXEL, y, Math.sin(angle + turn) * r * TEXEL,
                        0.5 + Math.cos(angle) * r / size, 0.5 + Math.sin(angle) * r / size, style.ringColor(), alpha);
            }
        }

        /** Lines from each point to another one {@code step} further on. They leave both ends at once and meet in the middle. */
        void lines(Vec3[] points, int step, double y, double cut, double grown, ArrayRings.Sheet sheet, int width, float alpha, double scroll, float glow) {
            if (grown < 0.01) return;
            for (int pass = 0; pass < 2; pass++) {
                VertexConsumer vc = buf.getBuffer(pass == 0 ? sheet.plain : ArrayRings.GLOW);
                for (int i = 0; i < points.length; i++) {
                    Vec3 a = points[i].add(0, y, 0), b = points[(i + step) % points.length].add(0, y, 0);
                    Vec3 along = b.subtract(a), side = new Vec3(-along.z, 0, along.x).normalize();
                    double length = along.length(), from = cut / length, to = from + (0.5 - from) * grown;
                    if (from >= 0.5) continue;
                    if (grown > 0.999) {
                        line(vc, a, along, side, from, 1 - from, width, alpha, scroll, glow, pass == 1);
                    } else {
                        line(vc, a, along, side, from, to, width, alpha, scroll, glow, pass == 1);
                        line(vc, a, along, side, 1 - to, 1 - from, width, alpha, scroll, glow, pass == 1);
                    }
                }
            }
        }

        /** The upright line under the top circle, turned to face the viewer. */
        void beam(double from, double to, Vec3 eye, float alpha, double scroll, float glow) {
            Vec3 a = new Vec3(0, from, 0), along = new Vec3(0, to - from, 0);
            Vec3 side = new Vec3(-eye.z, 0, eye.x).normalize();
            ArrayRings.Sheet sheet = ArrayRings.line(style.texture());
            line(buf.getBuffer(sheet.plain), a, along, side, 0, 1, 3, alpha, scroll, glow, false);
            if (glow > 0.01f) line(buf.getBuffer(ArrayRings.GLOW), a, along, side, 0, 1, 3, alpha, scroll, glow, true);
        }

        private void line(VertexConsumer vc, Vec3 a, Vec3 along, Vec3 side, double from, double to, int width, float alpha, double scroll, float glow, boolean light) {
            Vec3 p = a.add(along.scale(from)), q = a.add(along.scale(to)), h = side.scale(light ? 0.17 : width * TEXEL / 2);
            double length = along.length() / TEXEL / 64, u0 = light ? 0 : from * length - scroll, u1 = light ? 1 : to * length - scroll;
            int color = light ? glowColor() : style.ringColor();
            float shown = alpha * ALPHA * opacity * (light ? glow : 1f);
            vertex(vc, p.x - h.x, p.y - h.y, p.z - h.z, u0, 0, color, shown);
            vertex(vc, p.x + h.x, p.y + h.y, p.z + h.z, u0, 1, color, shown);
            vertex(vc, q.x + h.x, q.y + h.y, q.z + h.z, u1, 1, color, shown);
            vertex(vc, q.x - h.x, q.y - h.y, q.z - h.z, u1, 0, color, shown);
        }

        private int glowColor() { return (int) (style.pr() * 204) << 16 | (int) (style.pg() * 204) << 8 | (int) (style.pb() * 204); }

        private void vertex(VertexConsumer vc, double x, double y, double z, double u, double v, int rgb, float alpha) {
            vc.addVertex(pose.last(), (float) x, (float) y, (float) z)
                    .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Math.clamp(Math.round(alpha * 255), 0, 255))
                    .setUv((float) u, (float) v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(pose.last(), 0f, 1f, 0f);
        }
    }

    @Override
    public AABB getRenderBoundingBox(ArrayKeystoneBlockEntity be) {
        // The wide ring is a circle around the Keystone: with a triangle it reaches past the box of the three corners
        double far = 3;
        for (BlockPos p : be.getCorners()) far = Math.max(far, Math.sqrt(p.distSqr(be.getBlockPos())) + 3);
        return new AABB(be.getBlockPos()).inflate(far, 1, far).expandTowards(0, TOP_RISE + 2, 0);
    }

    /** The rings are far wider than the block, so they have to stay visible from farther than a single block would. */
    @Override
    public int getViewDistance() { return 96; }
}
