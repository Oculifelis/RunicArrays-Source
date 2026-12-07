package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import com.mojang.math.Axis;
import dev.oculifelis.runicarrays.client.RAPartModels;
import dev.oculifelis.runicarrays.client.RunicVfx;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

public class PocketArrayMarkerBER implements BlockEntityRenderer<PocketArrayMarkerBlockEntity> {
    public PocketArrayMarkerBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(PocketArrayMarkerBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) return;
        float time = be.getLevel().getGameTime() + partialTick;
        float fade = be.getClientFade(partialTick);

        // Translucent array anchor, slowly turning, fading out as the array runs down
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.8f));
        pose.translate(-0.5, 0, -0.5);
        RAPartModels.render(RAPartModels.MARKER_ANCHOR, pose, buf.getBuffer(Sheets.translucentCullBlockSheet()),
                1f, 1f, 1f, 0.75f * fade, RAConfig.crystalLight(packedLight), packedOverlay);
        pose.popPose();

        AbstractSpell spell = be.getActiveSpell();
        if (spell == null || spell == SpellRegistry.none()) return;

        RADataReload.SchoolStyle style = RADataReload.clientStyle(RADataReload.schoolOf(spell));
        float opacity = RAConfig.CIRCLE_BLOOM_OPACITY.get().floatValue();

        // 3 stacked rising counter-rotating battle-array circles!
        for (int tier = 0; tier < 3; tier++) {
            double y = 0.14 + tier * 0.42 + Math.sin(time * 0.12 + tier) * 0.04;
            float r = (0.78f - tier * 0.16f) * style.ringScale();
            pose.pushPose();
            pose.translate(0.5, y, 0.5);
            RunicVfx.drawMagicCircle(pose, buf, style, r, time * (tier % 2 == 0 ? 1.1f : -1.4f), 0.18f, opacity * (1.0f - tier * 0.18f));
            pose.popPose();
        }
    }
}
