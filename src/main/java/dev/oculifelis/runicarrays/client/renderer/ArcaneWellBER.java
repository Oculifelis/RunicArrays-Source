package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.oculifelis.runicarrays.data.RADataReload;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.client.RunicVfx;
import dev.oculifelis.runicarrays.client.RAPartModels;
import net.minecraft.client.renderer.Sheets;
import dev.oculifelis.runicarrays.config.RAConfig;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class ArcaneWellBER implements BlockEntityRenderer<ArcaneWellBlockEntity> {
    public ArcaneWellBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ArcaneWellBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) return;
        float fill = be.getFillRatio();
        double time = be.getLevel().getGameTime() + (double) partialTick;
        // The core model sits at y13-22, above the rim (y12). Empty: drop it so its lower tip rests just over the
        // mana pool (y9.5) with only a faint bob; it rises as the well fills, up to y16 when full.
        double lift = (-3.5 + fill * 6.5) / 16.0 + Math.sin(time * 0.09) * (0.008 + 0.032 * fill);
        double topY = (13 + 22) / 2.0 / 16.0 + lift;   // centre of the core model

        // Levitating spinning mana crystal core that rises & speeds up with fill level
        pose.pushPose();
        pose.translate(0.5, lift, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(be.clientSpin(time, 1.2f + fill * 4.0f)));
        pose.translate(-0.5, 0, -0.5);
        // Self-lit at every fill level when glowingCrystals is on (else the block's own light); height and spin show the fill.
        RAPartModels.render(RAPartModels.WELL_CORE, pose, buf.getBuffer(Sheets.cutoutBlockSheet()),
                1f, 1f, 1f, 1f, RAConfig.crystalLight(packedLight), packedOverlay);
        pose.popPose();

        if (fill > 0.01f) {
            int ring = RADataReload.clientPalette().wellRing();
            RunicVfx.drawRing(pose, buf, 0.5, 0.78, 0.5, 0.34f, RADataReload.VfxPalette.r(ring), RADataReload.VfxPalette.g(ring),
                    RADataReload.VfxPalette.b(ring), 0.45f + fill * 0.45f);
        }

        // Cyan ribbon from a player channelling their own mana into the well, beads running toward the core.
        int channel = be.getClientChannelEntity();
        if (channel >= 0 && be.getLevel().getEntity(channel) instanceof net.minecraft.world.entity.Entity who) {
            Vec3 chest = who.getPosition(partialTick).add(0, who.getBbHeight() * 0.62, 0)
                    .subtract(Vec3.atLowerCornerOf(be.getBlockPos()));
            RADataReload.VfxPalette pal = RADataReload.clientPalette();
            int c = pal.manaTether();
            RunicVfx.drawTether(pose, buf, chest, new Vec3(0.5, topY, 0.5), 0.25,
                    RADataReload.VfxPalette.r(c), RADataReload.VfxPalette.g(c), RADataReload.VfxPalette.b(c),
                    0.85f * be.getClientChannelFade(partialTick), pal.tetherWidth() * 1.6f, pal.beadCore(), pal.beadSize() * 1.2f, time * 2.0);
        }

        // Curved catenary mana tether ribbons with traveling energy beads to every linked node!
        if (RAConfig.RENDER_IDLE_TETHERS.get()) {
            BlockPos origin = be.getBlockPos();
            Vec3 start = new Vec3(0.5, topY, 0.5);
            RADataReload.VfxPalette pal = RADataReload.clientPalette();
            int c = pal.manaTether();
            for (BlockPos target : be.getLinkedNodes()) {
                Vec3 end = Vec3.atCenterOf(target.subtract(origin)).add(0, 0.35, 0);
                RunicVfx.drawTether(pose, buf, start, end, 0.45,
                        RADataReload.VfxPalette.r(c), RADataReload.VfxPalette.g(c), RADataReload.VfxPalette.b(c),
                        0.35f + fill * 0.38f, pal.tetherWidth() * 1.2f, pal.beadCore(), pal.beadSize(), time);
            }
        }

    }

    @Override
    public AABB getRenderBoundingBox(ArcaneWellBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(RAConfig.WELL_LINK_RANGE.get() + 2.0);
    }
}
