package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.client.RAPartModels;
import dev.oculifelis.runicarrays.client.CircleGeometry;
import dev.oculifelis.runicarrays.client.RunicVfx;
import net.minecraft.client.renderer.Sheets;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

public class SpellCircleNodeBER implements BlockEntityRenderer<SpellCircleNodeBlockEntity> {
    public SpellCircleNodeBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(SpellCircleNodeBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) return;
        double time = be.getLevel().getGameTime() + (double) partialTick;
        Direction facing = be.getBlockState().getValue(SpellCircleNodeBlock.FACING);
        boolean floating = be.getBlockState().getValue(SpellCircleNodeBlock.FLOATING);

        // Same turn as the blockstate variants (y then x), so the table always faces away from its surface
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        switch (facing) {
            case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(-180f));
            case NORTH -> pose.mulPose(Axis.XP.rotationDegrees(-90f));
            case SOUTH -> { pose.mulPose(Axis.YP.rotationDegrees(-180f)); pose.mulPose(Axis.XP.rotationDegrees(-90f)); }
            case EAST -> { pose.mulPose(Axis.YP.rotationDegrees(-90f)); pose.mulPose(Axis.XP.rotationDegrees(-90f)); }
            case WEST -> { pose.mulPose(Axis.YP.rotationDegrees(-270f)); pose.mulPose(Axis.XP.rotationDegrees(-90f)); }
            default -> {}
        }
        double bob = floating ? Math.sin(time * 0.08) * 0.03 : 0.0;
        if (floating) {
            pose.pushPose();
            pose.translate(-0.5, -0.5 + bob, -0.5);
            RAPartModels.render(RAPartModels.NODE_FLOATING, pose, buf.getBuffer(Sheets.cutoutBlockSheet()),
                    1f, 1f, 1f, 1f, packedLight, packedOverlay);
            pose.popPose();
        }

        AbstractSpell spell = be.getActiveSpell();
        if (spell != null && spell != SpellRegistry.none()) {
            RADataReload.SchoolStyle style = RADataReload.clientStyle(RADataReload.schoolOf(spell));
            float bloom = be.getClientBloomFactor(partialTick);
            float opacity = RAConfig.CIRCLE_BLOOM_OPACITY.get().floatValue();
            pose.translate(0, CircleGeometry.NODE_OFFSET + bob, 0);
            RunicVfx.drawMagicCircle(pose, buf, style, 0.55f * style.ringScale(), time, bloom, opacity);
        }
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(SpellCircleNodeBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2.0);
    }
}
