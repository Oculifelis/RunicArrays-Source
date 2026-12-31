package dev.oculifelis.runicarrays.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.client.CircleGeometry;
import dev.oculifelis.runicarrays.client.RunicVfx;
import dev.oculifelis.runicarrays.client.StarLine;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Plain stand-in for the Grand Array's light, made of parts the mod already draws: tethers between the circles, a
 * circle on the Keystone and one large circle that opens with the charge. The real ring replaces this once its look
 * is picked.
 */
public class ArrayKeystoneBER implements BlockEntityRenderer<ArrayKeystoneBlockEntity> {
    public ArrayKeystoneBER(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ArrayKeystoneBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int packedLight, int packedOverlay) {
        List<BlockPos> corners = be.getCorners();
        if (be.getLevel() == null || corners.isEmpty()) return;
        double time = be.getLevel().getGameTime() + (double) partialTick;
        float charge = be.clientCharge(time);
        AbstractSpell spell = be.getActiveSpell();
        boolean loaded = spell != null && spell != SpellRegistry.none();
        RADataReload.SchoolStyle style = RADataReload.clientStyle(loaded ? RADataReload.schoolOf(spell) : null);
        RADataReload.VfxPalette p = RADataReload.clientPalette();
        float opacity = RAConfig.CIRCLE_BLOOM_OPACITY.get().floatValue();
        double y = 0.5 + CircleGeometry.NODE_OFFSET;
        double radius = 0;
        for (int i = 0; i < corners.size(); i++) {
            Vec3 a = at(be, corners.get(i), y), b = at(be, corners.get((i + 1) % corners.size()), y);
            radius += Math.hypot(a.x - 0.5, a.z - 0.5) / corners.size();
            StarLine.drawTether(pose, buf, a, b, 0, style.pr(), style.pg(), style.pb(), 0.5f + 0.4f * charge,
                    p.beadCore(), p.beadSize(), time);
        }
        if (!loaded) return;
        pose.pushPose();
        pose.translate(0.5, y, 0.5);
        RunicVfx.drawMagicCircle(pose, buf, style, 0.55f * style.ringScale(), time, charge * 0.4f, opacity);
        if (charge > 0.01f) RunicVfx.drawMagicCircle(pose, buf, style, (float) (radius + 1.5) * (0.3f + 0.7f * charge), time * 0.25, 0f, opacity * Math.min(1f, charge * 2f));
        pose.popPose();
    }

    private static Vec3 at(ArrayKeystoneBlockEntity be, BlockPos corner, double y) {
        BlockPos o = be.getBlockPos();
        return new Vec3(corner.getX() - o.getX() + 0.5, y, corner.getZ() - o.getZ() + 0.5);
    }

    @Override
    public AABB getRenderBoundingBox(ArrayKeystoneBlockEntity be) {
        // The large ring is a circle around the Keystone: with a triangle it reaches past the box of the three corners
        double far = 0;
        for (BlockPos p : be.getCorners()) far = Math.max(far, Math.sqrt(p.distSqr(be.getBlockPos())));
        return new AABB(be.getBlockPos()).inflate(far + 3, 3, far + 3);
    }

    /** The ring is far wider than the block, so it has to stay visible from farther than a single block would. */
    @Override
    public int getViewDistance() { return 96; }
}
