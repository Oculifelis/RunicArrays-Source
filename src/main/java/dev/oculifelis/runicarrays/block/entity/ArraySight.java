package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.block.WardMirrorBlock;
import dev.oculifelis.runicarrays.data.ArraySpells;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Whether a shot from an array can get to its target, and where it starts. */
final class ArraySight {
    static final Vec3 DOWN = new Vec3(0, -1, 0);

    private ArraySight() {}

    /**
     * Where a spell from array_underfoot_spells starts, looking down: just above the target's feet, inside its own box so
     * the look meets the ground and not the target. Null for any other spell, when a block or Ward Mirror stands in the
     * way of the usual shot along {@code aim}, or when the ground is too far below for the spell to matter.
     */
    @Nullable
    static Vec3 underfoot(ServerLevel sl, AbstractSpell spell, Vec3 from, Vec3 aim, @Nullable LivingEntity target) {
        if (target == null || !ArraySpells.opensUnderfoot(spell) || blocked(sl, from, from.add(aim), target)) return null;
        Vec3 feet = target.position().add(0, 0.05, 0);
        return blocked(sl, feet, feet.add(DOWN.scale(8)), target) ? feet : null;
    }

    private static boolean blocked(ServerLevel sl, Vec3 from, Vec3 to, Entity target) {
        return sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target)).getType() != HitResult.Type.MISS;
    }

    /** Nothing solid on the way to the target's eyes. A Ward Mirror on the way counts as clear: it catches the shot and turns it. */
    static boolean clear(ServerLevel sl, Vec3 from, LivingEntity target) {
        return clear(sl, from, target.getEyePosition(), target);
    }

    static boolean clear(ServerLevel sl, Vec3 from, Vec3 to, Entity target) {
        BlockHitResult hit = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
        return hit.getType() == HitResult.Type.MISS || sl.getBlockState(hit.getBlockPos()).getBlock() instanceof WardMirrorBlock;
    }
}
