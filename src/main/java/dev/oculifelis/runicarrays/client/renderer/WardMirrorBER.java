package dev.oculifelis.runicarrays.client.renderer;

import dev.oculifelis.runicarrays.config.RAConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.client.RAPartModels;
import dev.oculifelis.runicarrays.client.CircleGeometry;
import dev.oculifelis.runicarrays.client.RunicVfx;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class WardMirrorBER implements BlockEntityRenderer<WardMirrorBlockEntity> {
    public WardMirrorBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(WardMirrorBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) return;
        double time = be.getLevel().getGameTime() + (double) partialTick;
        Vec3 origin = new Vec3(0.5, 10.5 / 16.0 + Math.sin(time * 0.08) * 0.03, 0.5);
        Vec3 aim = be.getAimVector();
        int col = be.getLensMode().color;
        float r = ((col >> 16) & 0xFF) / 255f;
        float g = ((col >> 8) & 0xFF) / 255f;
        float b = (col & 0xFF) / 255f;

        // Floating mirror frame turned to the mirror's yaw/pitch, with its rune ring spinning around it
        var solid = buf.getBuffer(Sheets.cutoutBlockSheet());
        pose.pushPose();
        pose.translate(origin.x, origin.y, origin.z);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getYawStep() * 45f));
        pose.mulPose(Axis.XP.rotationDegrees(-be.getPitchStep() * 25f));
        pose.pushPose();
        pose.translate(-0.5, -10.5 / 16.0, -0.5);
        RAPartModels.render(RAPartModels.MIRROR_FRAME, pose, solid, 1f, 1f, 1f, 1f, packedLight, packedOverlay);
        pose.popPose();
        pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, 3.0)));
        pose.translate(-0.5, -10.5 / 16.0, -0.5);
        RAPartModels.render(RAPartModels.MIRROR_RING, pose, solid, 0.6f + r * 0.4f, 0.6f + g * 0.4f, 0.6f + b * 0.4f, 1f,
                RAConfig.crystalLight(packedLight), packedOverlay);
        pose.popPose();

        // Starburst flash when intercepting/splitting a spell!
        float flash = be.getClientFlashFactor(partialTick);
        if (flash > 0.01f) {
            int fc = be.getClientFlashColor();
            float fr = ((fc >> 16) & 0xFF) / 255f;
            float fg = ((fc >> 8) & 0xFF) / 255f;
            float fb = (fc & 0xFF) / 255f;
            RunicVfx.drawRibbon(pose, buf, origin, origin.add(aim.scale(3.4)), fr, fg, fb, flash * 0.96f, 0.085f);
            RunicVfx.drawRing(pose, buf, origin.x, origin.y, origin.z, 0.35f + (1.0f - flash) * 0.95f, fr, fg, fb, flash * 0.95f);
        }
    }

    /** Room for the bounce flash, which reaches 3.4 blocks along the aim. */
    @Override
    public AABB getRenderBoundingBox(WardMirrorBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(3.5);
    }
}
