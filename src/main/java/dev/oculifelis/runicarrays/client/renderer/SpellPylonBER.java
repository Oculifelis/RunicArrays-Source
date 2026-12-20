package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.client.CircleGeometry;
import dev.oculifelis.runicarrays.client.RunicVfx;
import dev.oculifelis.runicarrays.client.RAPartModels;
import net.minecraft.client.renderer.Sheets;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;

public class SpellPylonBER implements BlockEntityRenderer<SpellPylonBlockEntity> {
    public SpellPylonBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(SpellPylonBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) return;
        double time = be.getLevel().getGameTime() + (double) partialTick;
        AbstractSpell spell = be.getActiveSpell();

        boolean active = spell != null && spell != SpellRegistry.none();
        RADataReload.SchoolStyle style = active ? RADataReload.clientStyle(RADataReload.schoolOf(spell)) : null;
        // One bob for idle and loaded: 0.09 blocks peak to peak over 60 ticks (3 s)
        double bob = CircleGeometry.pylonBob(time);

        // Levitating capstone crystal, lifted 1.5 px so a clear gap shows above the socket (y16): its lower tip
        // swings between y18.8 and y20.2, the top stays under y30.2, well inside the 2.5-block render box
        pose.pushPose();
        pose.translate(0.5, 1.5 / 16.0 + bob, 0.5);
        // Steady spin: one turn every 6 s idle, faster when a spell is loaded (scaled by the school's spin speed)
        pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, active ? 5.0 * style.spinSpeed() : 3.0)));
        pose.translate(-0.5, 0, -0.5);
        // Idle: the teal crystal. Loaded: its grey ramp in the school colour (a teal texture would mute the tint).
        float cr = active ? 0.15f + style.pr() * 0.85f : 1f;
        float cg = active ? 0.15f + style.pg() * 0.85f : 1f;
        float cb = active ? 0.15f + style.pb() * 0.85f : 1f;
        RAPartModels.render(active ? RAPartModels.PYLON_CAPSTONE_TINT : RAPartModels.PYLON_CAPSTONE, pose,
                buf.getBuffer(Sheets.cutoutBlockSheet()), cr, cg, cb, 1f, RAConfig.crystalLight(packedLight), packedOverlay);
        pose.popPose();

        if (!active) return;

        float bloom = be.getClientBloomFactor(partialTick);
        float opacity = RAConfig.CIRCLE_BLOOM_OPACITY.get().floatValue();
        double hoverY = CircleGeometry.PYLON_HEIGHT + bob;

        // Layered counter-rotating 3D school magic circle + rising cast halo
        pose.pushPose();
        pose.translate(0.5, hoverY, 0.5);
        RunicVfx.drawMagicCircle(pose, buf, style, 0.68f * style.ringScale(), time, bloom, opacity);
        pose.popPose();

        // Orbiting slotted scroll miniature if a scroll is physically inside
        if (!be.getStoredScroll().isEmpty()) {
            double sa = time * 0.07;
            pose.pushPose();
            pose.translate(0.5 + Math.cos(sa) * 0.44, 1.32 + bob, 0.5 + Math.sin(sa) * 0.44);
            pose.mulPose(Axis.YP.rotationDegrees(CircleGeometry.angle(time, -4.0)));
            pose.scale(0.32f, 0.32f, 0.32f);
            Minecraft.getInstance().getItemRenderer().renderStatic(
                    be.getStoredScroll(), ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, buf, be.getLevel(), 0);
            pose.popPose();
        }
    }

    @Override
    public AABB getRenderBoundingBox(SpellPylonBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2.5);
    }
}
