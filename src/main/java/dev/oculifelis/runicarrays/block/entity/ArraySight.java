package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.block.WardMirrorBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Whether a shot from a pylon or pocket array can get to its target. */
final class ArraySight {
    private ArraySight() {}

    /** Nothing solid on the way to the target's eyes. A Ward Mirror on the way counts as clear: it catches the shot and turns it. */
    static boolean clear(ServerLevel sl, Vec3 from, LivingEntity target) {
        BlockHitResult hit = sl.clip(new ClipContext(from, target.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
        return hit.getType() == HitResult.Type.MISS || sl.getBlockState(hit.getBlockPos()).getBlock() instanceof WardMirrorBlock;
    }
}
