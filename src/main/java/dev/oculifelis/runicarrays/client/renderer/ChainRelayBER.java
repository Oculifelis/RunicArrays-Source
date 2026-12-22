package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.client.RAPartModels;
import dev.oculifelis.runicarrays.client.CircleGeometry;
import dev.oculifelis.runicarrays.client.RunicVfx;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import dev.oculifelis.runicarrays.config.RAConfig;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class ChainRelayBER implements BlockEntityRenderer<ChainRelayBlockEntity> {
    public ChainRelayBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ChainRelayBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) return;
        BlockPos origin = be.getBlockPos();
        double time = be.getLevel().getGameTime() + (double) partialTick;
        double bob = Math.sin(time * 0.1) * 0.03;
        Vec3 start = new Vec3(0.5, 14 / 16.0 + bob, 0.5);
        var solid = buf.getBuffer(Sheets.cutoutBlockSheet());

        // Floating relay crystal over the cradle
        pose.pushPose();
        pose.translate(0.5, bob, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, 2.0)));
        pose.translate(-0.5, 0, -0.5);
        RAPartModels.render(RAPartModels.RELAY_CRYSTAL, pose, solid, 1f, 1f, 1f, 1f, RAConfig.crystalLight(packedLight), packedOverlay);
        pose.popPose();

        // 4 delay dial pips orbiting the relay (lit count = delayIndex + 1)
        int litCount = be.getDelayIndex() + 1;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, Math.toDegrees(-0.06))));
        pose.translate(-0.5, 0, -0.5);
        RAPartModels.render(RAPartModels.RELAY_PIPS, pose, solid, 1f, 1f, 1f, 1f, RAConfig.crystalLight(packedLight), packedOverlay,
                q -> pipIndex(q) < litCount);
        // Unlit pips stay gem-coloured, a step dimmer than the lit ones (self-lit when glowingCrystals is on).
        RAPartModels.render(RAPartModels.RELAY_PIPS, pose, solid, 0.72f, 0.72f, 0.72f, 1f, RAConfig.crystalLight(packedLight), packedOverlay,
                q -> pipIndex(q) >= litCount);
        pose.popPose();

        if (RAConfig.RENDER_IDLE_TETHERS.get()) {
            for (BlockPos target : be.getTargets()) {
                Vec3 end = Vec3.atCenterOf(target.subtract(origin));
                RADataReload.VfxPalette pal = RADataReload.clientPalette();
                int c = pal.chainTether();
                RunicVfx.drawTether(pose, buf, start, end, 0.35,
                        RADataReload.VfxPalette.r(c), RADataReload.VfxPalette.g(c), RADataReload.VfxPalette.b(c),
                        0.42f, pal.tetherWidth(), pal.beadCore(), pal.beadSize() * 0.8f, time);
            }
        }

        long now = be.getLevel().getGameTime();
        for (ChainRelayBlockEntity.ClientPulse pulse : be.getClientPulses()) {
            float t = ((now - pulse.startTick()) + partialTick) / (float) pulse.durationTicks();
            if (t < 0f || t > 1f) continue;
            Vec3 end = Vec3.atCenterOf(pulse.targetPos().subtract(origin));
            Vec3 mid = start.lerp(end, 0.5).add(0, 0.35, 0);
            double u = 1.0 - t;
            Vec3 p = start.scale(u * u).add(mid.scale(2.0 * u * t)).add(end.scale(t * t));
            int c = pulse.color();
            float size = RADataReload.clientPalette().beadSize() * 1.8f;
            RunicVfx.drawBead(pose, buf, p, size, RADataReload.VfxPalette.r(c), RADataReload.VfxPalette.g(c),
                    RADataReload.VfxPalette.b(c), RADataReload.clientPalette().beadCore(), 0.98f);
        }
    }

    /** Pip order matches the delay dial: east, south, west, north. */
    private static int pipIndex(BakedQuad quad) {
        float[] c = RAPartModels.centroid(quad);
        double dx = c[0] - 0.5, dz = c[2] - 0.5;
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? 0 : 2;
        return dz > 0 ? 1 : 3;
    }

    @Override
    public AABB getRenderBoundingBox(ChainRelayBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(RAConfig.WELL_LINK_RANGE.get() + 2.0);
    }
}
