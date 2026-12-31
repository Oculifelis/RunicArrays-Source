package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A held spell burning on one pylon or circle. The block calls {@link #burn} every tick it should burn and
 * {@link #stop} when it should not. Mana is taken every half second, before that half second burns. The hidden caster
 * removes itself when the block stops calling, so nothing stays behind after a break, an unload or a restart.
 */
public final class HeldCast {
    /** Ticks one payment lasts. Iron's Spells also charges a held spell twice a second. */
    public static final int STEP = 10;
    private static final double AREA = 16.0;
    private static final double TURN = Math.toRadians(12.0);

    @Nullable
    private ArrayCasterEntity caster;
    @Nullable
    private AbstractSpell spell;
    private int level;
    private int age;
    private int pause;
    private Vec3 aim = Vec3.ZERO;

    public boolean burning() { return caster != null; }

    /** Half a second of this spell on this block. */
    public static float stepCost(AbstractSpell spell, int level) {
        return (float) (RADataReload.heldSpell(spell).perSecond(level) * STEP / 20.0 * RAConfig.MANA_COST_MULTIPLIER.get()
                * RADataReload.getSpellBehavior(spell.getSpellResource()).manaMultiplier());
    }

    /** One tick of burning from {@code muzzle} toward {@code look}. True while the spell burns. */
    public boolean burn(ServerLevel sl, BlockPos pos, @Nullable ArcaneWellBlockEntity well, @Nullable UUID owner,
                        AbstractSpell wanted, int wantedLevel, Vec3 muzzle, Vec3 look, @Nullable LivingEntity target) {
        if (!sl.isPositionEntityTicking(pos)) {   // at the edge of the loaded world the flame stands still, so it must not cost mana
            stop();
            return false;
        }
        if (caster != null && (caster.isRemoved() || wanted != spell || wantedLevel != level)) stop();
        if (caster == null) return pause > 0 ? waiting() : start(sl, pos, well, owner, wanted, wantedLevel, muzzle, look, target);
        age++;
        aim = turn(aim, look.normalize());
        if (!caster.keepHolding(sl, aim, target)) return fail();
        if (age % STEP == 0) {
            ArrayMana.Payment paid = ArrayMana.pay(sl, pos, well, owner, stepCost(wanted, wantedLevel));
            if (paid == null) {
                stop();
                pause = 20;
                return false;
            }
            if (!caster.burnHeld(sl)) {
                paid.refund();
                return fail();
            }
        }
        return true;
    }

    private boolean start(ServerLevel sl, BlockPos pos, @Nullable ArcaneWellBlockEntity well, @Nullable UUID owner,
                          AbstractSpell wanted, int wantedLevel, Vec3 muzzle, Vec3 look, @Nullable LivingEntity target) {
        pause = 20;
        float cost = stepCost(wanted, wantedLevel);
        if (!ArrayMana.canPay(sl, pos, well, owner, cost)) return false;
        int near = sl.getEntitiesOfClass(ArrayCasterEntity.class, new AABB(pos).inflate(AREA), ArrayCasterEntity::isHolding).size();
        if (near >= RAConfig.HELD_CASTS_PER_AREA.get()) return false;
        ArrayCasterEntity next = RAEntities.ARRAY_CASTER.get().create(sl);
        if (next == null) return false;
        next.setOwnerUuid(owner);
        ArrayMana.Payment paid = ArrayMana.pay(sl, pos, well, owner, cost);
        if (paid == null) return false;
        aim = look.normalize();
        if (!next.startHolding(sl, muzzle, aim, wanted, wantedLevel, target)) {
            paid.refund();
            pause = 100;
            return false;
        }
        caster = next;
        spell = wanted;
        level = wantedLevel;
        age = 0;
        return true;
    }

    private boolean waiting() {
        pause--;
        return false;
    }

    private boolean fail() {
        stop();
        pause = 100;
        return false;
    }

    /** Ends the burn at once: the flame, the hidden caster and the sound loop all go. */
    public void stop() {
        if (caster != null) {
            caster.discard();
            pause = STEP;   // a fast redstone clock cannot start a new caster every tick
        } else if (pause > 0) {
            pause--;
        }
        caster = null;
        spell = null;
    }

    /** Swings the flame toward its target instead of snapping. */
    private static Vec3 turn(Vec3 from, Vec3 to) {
        double angle = Math.acos(Math.max(-1.0, Math.min(1.0, from.dot(to))));
        if (angle <= TURN) return to;
        double side = Math.sin(angle);
        if (side < 1e-3) return new Vec3(-from.z, 0.05, from.x).normalize().lerp(from, 0.8).normalize();   // straight behind: pick a side
        double t = TURN / angle;
        return from.scale(Math.sin((1 - t) * angle) / side).add(to.scale(Math.sin(t * angle) / side)).normalize();
    }

    /** Client: the circle opens a little while its spell burns and closes again, eased by frame time. */
    public static final class Glow {
        private double last = -1;
        private float value;

        public float at(double time, boolean on) {
            double passed = last < 0 ? 0 : Math.min(20, Math.max(0, time - last));
            last = time;
            value += ((on ? 0.45f : 0f) - value) * (float) (1.0 - Math.exp(-passed * 0.22));
            return value;
        }
    }
}
