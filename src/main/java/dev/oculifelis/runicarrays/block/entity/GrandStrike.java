package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.data.GrandShape;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.UUID;

/** Where a Grand Array lands and the casts it makes there. Everything here only looks at ground that is already loaded. */
public final class GrandStrike {
    private GrandStrike() {}

    static boolean ticking(ServerLevel sl, Vec3 at) { return sl.isPositionEntityTicking(BlockPos.containing(at)); }

    private static BlockHitResult clip(ServerLevel sl, Vec3 from, Vec3 to) {
        return sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
    }

    /**
     * The spot the player looks at: the first solid block or living thing on their line of sight, within range. The
     * line stops at the edge of the loaded world. Null when they look at nothing, or at their own feet.
     */
    @Nullable
    public static Vec3 aim(ServerLevel sl, BlockPos keystone, ServerPlayer player) {
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        double reach = 0;
        int range = RAConfig.GRAND_ARRAY_RANGE.get();
        for (int d = 4; reach < range; d += 4) {
            double at = Math.min(d, range);
            if (!ticking(sl, eye.add(look.scale(at)))) break;
            reach = at;
        }
        if (reach <= 0) return null;
        Vec3 end = eye.add(look.scale(reach));
        BlockHitResult block = clip(sl, eye, end);
        boolean solid = block.getType() != HitResult.Type.MISS;
        if (solid) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(sl, player, eye, end, new AABB(eye, end).inflate(1),
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isPickable() && e != player, 0.3f);
        Vec3 spot;
        if (hit != null) spot = hit.getEntity().position().add(0, 0.1, 0);
        else if (solid) spot = end.add(Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(0.1));
        else return null;
        return spot.distanceToSqr(Vec3.atCenterOf(keystone)) < 9 ? null : spot;
    }

    /** Where cast {@code i} of {@code n} lands. */
    public static Vec3 landing(ServerLevel sl, GrandShape shape, Vec3 keystone, Vec3 spot, int i, int n) {
        switch (shape.pattern()) {
            case ROW -> {
                Vec3 line = new Vec3(spot.x - keystone.x, 0, spot.z - keystone.z).normalize();
                double off = n < 2 ? 0 : ((double) i / (n - 1) - 0.5) * shape.spread();
                return ground(sl, spot, new Vec3(-line.z * off, 0, line.x * off));
            }
            case RAIN -> {
                double turn = sl.random.nextDouble() * Math.PI * 2, r = Math.sqrt(sl.random.nextDouble()) * shape.spread();
                return ground(sl, spot, new Vec3(Math.cos(turn) * r, 0, Math.sin(turn) * r));
            }
            default -> { return spot; }
        }
    }

    /**
     * The landing point {@code off} away from the spot, on the ground up to 4 blocks above and 6 below it. There has to be
     * an open way from the spot, one block or four blocks up, or the cast stops in front of what stands there: a volley
     * at the front of a house must not come down behind its wall.
     */
    private static Vec3 ground(ServerLevel sl, Vec3 spot, Vec3 off) {
        Vec3 at = spot.add(off);
        if (!ticking(sl, at)) return at;   // cast() skips it
        Vec3 low = spot.add(0, 1, 0), high = spot.add(0, 4, 0);
        BlockHitResult way = clip(sl, low, low.add(off));
        if (way.getType() == HitResult.Type.MISS) return drop(sl, low.add(off), spot.y);
        if (clip(sl, low, high).getType() == HitResult.Type.MISS && clip(sl, high, high.add(off)).getType() == HitResult.Type.MISS) {
            return drop(sl, high.add(off), spot.y);
        }
        double free = Math.max(0, way.getLocation().distanceTo(low) - 0.5);
        return free == 0 ? spot : drop(sl, low.add(off.normalize().scale(free)), spot.y);
    }

    private static Vec3 drop(ServerLevel sl, Vec3 from, double level) {
        BlockHitResult hit = clip(sl, from, new Vec3(from.x, level - 6, from.z));
        return hit.getType() == HitResult.Type.MISS ? new Vec3(from.x, level, from.z) : hit.getLocation().add(0, 0.1, 0);
    }

    /** One cast, from the air above the landing point. False when the place is not loaded, walled in, or the spell refuses. */
    public static boolean cast(ServerLevel sl, GrandShape shape, Vec3 keystone, Vec3 at, AbstractSpell spell, int level, UUID caster) {
        if (!ticking(sl, at)) return false;
        Vec3 back = new Vec3(keystone.x - at.x, 0, keystone.z - at.z);
        back = back.lengthSqr() < 1e-4 ? Vec3.ZERO : back.normalize().scale(3);
        Vec3 low = at.add(0, 0.4, 0);
        // A spell that runs along the ground starts near it. From the air it would end before it comes down
        Vec3 muzzle = ArraySpells.alongGround(spell) ? open(sl, low, at.add(back.scale(4 / 3.0)).add(0, 1.2, 0)) : low;
        if (muzzle.distanceToSqr(low) < 2.2) muzzle = open(sl, low, at.add(back).add(0, 6, 0));
        if (muzzle.distanceToSqr(low) < 2.2 || muzzle.y > low.y + 2 && muzzle.distanceToSqr(low) < 9) muzzle = open(sl, low, at.add(0, 6, 0));   // a roof or a wall in the way: straight up instead
        if (muzzle.distanceToSqr(low) < 2.2 || !ticking(sl, muzzle)) return false;

        Vec3 from = muzzle;
        boolean ally = ArraySpells.allyOnly(spell);
        LivingEntity target = sl.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(ally ? 6 : 4), e -> {
            if (!e.isAlive() || e.isSpectator() || e instanceof ArrayCasterEntity) return false;
            if (clip(sl, from, e.getBoundingBox().getCenter()).getType() != HitResult.Type.MISS) return false;   // behind a wall
            if (ally) return e instanceof Player && (caster.equals(e.getUUID()) || ArrayCasterEntity.isFriendOf(sl, caster, e));
            // Friends are never aimed at, not even when allowFriendlyFire lets a stray hit through
            return (e instanceof Enemy || e instanceof Player && !ArrayCasterEntity.pvpForbids(sl, caster, e)) && !caster.equals(e.getUUID())
                    && !ArrayCasterEntity.sparesFor(sl, caster, e) && !ArrayCasterEntity.isFriendOf(sl, caster, e);
        }).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
        if (ally && target == null) return false;

        ArrayCasterEntity hand = RAEntities.ARRAY_CASTER.get().create(sl);
        if (hand == null) return false;
        hand.setOwnerUuid(caster);
        hand.setAllyCast(ally);
        hand.setSpellPowerScale(shape.spellPower());
        Vec3 to = target != null ? target.getBoundingBox().getCenter() : at;
        Vec3 feet = ArraySight.underfoot(sl, spell, muzzle, to.subtract(muzzle), target);
        if (feet != null) return hand.castAt(sl, feet, ArraySight.DOWN, spell, level, target);
        return hand.castAt(sl, muzzle, to.subtract(muzzle), spell, level, target);
    }

    /** The end of the line, or half a block before whatever stands in it. */
    private static Vec3 open(ServerLevel sl, Vec3 from, Vec3 to) {
        BlockHitResult hit = clip(sl, from, to);
        if (hit.getType() == HitResult.Type.MISS) return to;
        double free = Math.max(0, hit.getLocation().distanceTo(from) - 0.5);
        return from.add(to.subtract(from).normalize().scale(free));
    }
}
