package dev.oculifelis.runicarrays.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import io.redspace.ironsspellbooks.entity.spells.electrocute.ElectrocuteProjectile;
import io.redspace.ironsspellbooks.spells.EntityCastData;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import dev.oculifelis.runicarrays.RunicArraysMod;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.entity.mobs.abstract_spell_casting_mob.AbstractSpellCastingMob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.oculifelis.runicarrays.config.RAConfig;
import net.minecraft.world.damagesource.DamageScaling;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Ephemeral, invisible, non-colliding server-side proxy caster extending Iron's own
 * AbstractSpellCastingMob to execute the spell-registry tags' supported world casts.
 */
public class ArrayCasterEntity extends AbstractSpellCastingMob {
    /** Persistent tag on shots fired by an array: the owner's UUID, kept after the caster is gone. */
    public static final String TAG_ARRAY_OWNER = "runicarrays_array_owner";
    private static final StackWalker CALLERS = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final double EFFECT_REACH = 12.0;
    private static final Set<ResourceLocation> REPORTED = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> BINARY_FAILURES = ConcurrentHashMap.newKeySet();
    private ResourceLocation castingSpell;
    private boolean allyCast;

    public void setAllyCast(boolean value) { allyCast = value; }
    public boolean isAllyCast() { return allyCast; }

    public ResourceLocation castingSpell() { return castingSpell; }

    /** Mirror beams: how many mirrors this cast has already passed, and whether it began as a player's own cast. */
    private int beamDepth;
    private boolean beamFromHand;

    public void setBeamState(int depth, boolean fromHand) { beamDepth = depth; beamFromHand = fromHand; }
    public int beamDepth() { return beamDepth; }
    public boolean beamFromHand() { return beamFromHand; }

    private double spellPowerScale = 1.0;
    @Nullable
    private Double baseSpellPower;

    /** Scales this proxy's spell power (mirror Split and Overcharge lenses). */
    public void setSpellPowerScale(double scale) {
        spellPowerScale = Double.isFinite(scale) && scale >= 0 ? scale : 0;
        var attr = getAttribute(AttributeRegistry.SPELL_POWER);
        if (attr != null) {
            if (baseSpellPower == null) baseSpellPower = attr.getBaseValue();
            attr.setBaseValue(baseSpellPower * spellPowerScale);
        }
    }

    public double spellPowerScale() { return spellPowerScale; }

    /** A shot that never ends (a stuck or unloaded one) holds its caster for a minute at most. */
    private static final int LONGEST_HOLD = 1200;
    /** The caster whose spell is running right now, on the server thread. */
    @Nullable
    private static ArrayCasterEntity casting;

    private int lifeTicks = 4;
    /** What this cast put into the world. The caster stays while any of it is left, see {@link #adopt}. */
    private final List<Entity> shots = new ArrayList<>();
    @Nullable
    private UUID ownerUuid;

    public ArrayCasterEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setInvulnerable(true);
        this.setSilent(true);
        this.blocksBuilding = false;   // nobody can see what would refuse their block
    }

    public static AttributeSupplier.Builder createCasterAttributes() {
        return AbstractSpellCastingMob.createMobAttributes()
                .add(Attributes.ATTACK_DAMAGE, 2.0)
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    public void setOwnerUuid(@Nullable UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public boolean castAt(ServerLevel level, Vec3 origin, Vec3 lookDir, AbstractSpell spell, int spellLevel, @Nullable LivingEntity target) {
        Vec3 norm = lookDir.lengthSqr() > 1e-6 ? lookDir.normalize() : new Vec3(0, 0, 1);
        float yaw = (float) (Math.toDegrees(Math.atan2(-norm.x, norm.z)));
        float pitch = (float) (Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, norm.y)))));

        this.setPos(origin.x, origin.y - this.getEyeHeight(), origin.z);
        this.setYRot(yaw);
        this.setXRot(pitch);
        this.yHeadRot = yaw;
        this.yBodyRot = yaw;
        this.yRotO = yaw;
        this.xRotO = pitch;
        if (target != null) {
            this.setTarget(target);
        }

        castingSpell = spell.getSpellResource();
        if (BINARY_FAILURES.contains(castingSpell)) return false;
        ArrayCasterEntity outer = casting;
        casting = this;
        try {
            MagicData data = MagicData.getPlayerMagicData(this);
            data.setMana(Math.max(1000.0f, spell.getManaCost(spellLevel) * 2.0f));
            if (!spell.checkPreCastConditions(level, spellLevel, this, data)) return false;
            // A friend stands in the line of fire of a spell that takes hold of whoever it points at (Root, Slow)
            if (!allyCast && data.getAdditionalCastData() instanceof TargetEntityCastData aimed && mustSpare(level, aimed.getTarget(level))) return false;
            if (allyCast && target != null && (data.getAdditionalCastData() == null || data.getAdditionalCastData() instanceof TargetEntityCastData)) {
                data.setAdditionalCastData(new TargetEntityCastData(target));
            }
            if (!level.addFreshEntity(this)) return false;
            spell.onServerPreCast(level, spellLevel, this, data);
            spell.onCast(level, spellLevel, this, CastSource.MOB, data);
            spell.onServerCastComplete(level, spellLevel, this, data, false);
            if (dev.oculifelis.runicarrays.config.RAFeatures.WARD_MIRRORS.on()) MirrorBeams.afterArrayCast(level, this, spell, spellLevel);
            return true;
        } catch (RuntimeException | LinkageError error) {
            // A mismatched optional dependency can load successfully and fail only when this spell casts.
            if (error instanceof LinkageError) BINARY_FAILURES.add(castingSpell);
            discard();
            if (REPORTED.add(castingSpell)) RunicArraysMod.LOGGER.warn("Array cast failed for {}", castingSpell, error);
            return false;
        } finally {
            casting = outer;
        }
    }

    /** Zombies called for help and silverfish that crawl out of a victim join during the cast, but the spell did not make them. */
    private static boolean wildMonster(Entity made) {
        return made instanceof Enemy && !(made instanceof IMagicSummon)
                && !(made instanceof OwnableEntity pet && pet.getOwnerUUID() != null);
    }

    /**
     * Called for everything that enters the world: marks what an array cast made with the array's owner, whether it
     * came straight from the cast (fireflies, roots, tentacles) or later from one of its shots (a fire field, a cloud).
     * Iron's spells ask their caster who is a friend before they chill, poison, pull or push somebody, and a spell whose
     * caster is gone treats everybody as an enemy. So the caster stays until its last shot has ended.
     */
    public static void adopt(Entity made) {
        if (made instanceof Player || made instanceof ArrayCasterEntity || made instanceof ItemEntity || made instanceof ExperienceOrb) return;
        ArrayCasterEntity caster = made instanceof TraceableEntity t && t.getOwner() instanceof ArrayCasterEntity c ? c
                : wildMonster(made) ? null : casting;
        if (caster == null || caster.level() != made.level()) return;
        if (caster.ownerUuid != null) made.getPersistentData().putUUID(TAG_ARRAY_OWNER, caster.ownerUuid);
        if (!caster.allyCast) caster.shots.add(made);
    }

    /** Somebody this attack must leave alone: the owner's side, or any other player while the server has PvP off. */
    private boolean mustSpare(ServerLevel level, @Nullable Entity target) {
        return target != null && ownerUuid != null && (sparesFor(level, ownerUuid, target) || pvpForbids(level, ownerUuid, target));
    }

    // ---- held spells: a pylon or circle keeps this caster alive and burning, see HeldCast

    /** 0 not holding, 1 a flame made of particles, 2 a beam drawn from the cone itself. */
    private static final EntityDataAccessor<Byte> DATA_HOLD = SynchedEntityData.defineId(ArrayCasterEntity.class, EntityDataSerializers.BYTE);
    @Nullable
    private AbstractSpell heldSpell;
    private int heldLevel;
    private long heldUntil;
    /** Client: where the caster appeared, and the angles it is turning to. */
    @Nullable
    private Vec3 clientMuzzle;
    private float clientYaw, clientPitch;
    private int clientTurn;

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_HOLD, (byte) 0);
    }

    public boolean isHolding() { return heldSpell != null && !isRemoved(); }

    /** Appears at the muzzle and starts the spell. The caller has paid for the first half second. */
    public boolean startHolding(ServerLevel level, Vec3 muzzle, Vec3 look, AbstractSpell spell, int spellLevel, @Nullable LivingEntity target) {
        aim(look);
        setPos(muzzle.x, muzzle.y - getEyeHeight(), muzzle.z);
        setTarget(target);
        setSilent(false);   // the loop sound belongs to a held spell, and it is played again every half second
        castingSpell = spell.getSpellResource();
        if (BINARY_FAILURES.contains(castingSpell)) return false;
        return guarded(() -> {
            MagicData data = MagicData.getPlayerMagicData(this);
            data.setMana(1000.0f);
            if (!spell.checkPreCastConditions(level, spellLevel, this, data) || !level.addFreshEntity(this)) return false;
            heldSpell = spell;
            heldLevel = spellLevel;
            heldUntil = level.getGameTime() + 3;
            spell.onServerPreCast(level, spellLevel, this, data);
            beginHold(level, data);
            return true;
        });
    }

    /** Iron's cast runs for a set time. A longer burn is one cast after another, always on a half-second step. */
    private void beginHold(ServerLevel level, MagicData data) {
        int time = Math.min(300, Math.max(20, heldSpell.getEffectiveCastTime(heldLevel, this)));
        data.getSyncedData();
        data.initiateCast(heldSpell, heldLevel, (time + 9) / 10 * 10, CastSource.MOB, SpellSelectionManager.MAINHAND);
        heldSpell.onCast(level, heldLevel, this, CastSource.MOB, data);
        Entity shape = data.getAdditionalCastData() instanceof EntityCastData cone ? cone.getCastingEntity() : null;
        entityData.set(DATA_HOLD, (byte) (shape instanceof ElectrocuteProjectile ? 2 : 1));
    }

    /** One tick more: turns, and runs the parts of the spell that act every tick. */
    public boolean keepHolding(ServerLevel level, Vec3 look, @Nullable LivingEntity target) {
        if (heldSpell == null) return false;
        heldUntil = level.getGameTime() + 3;
        aim(look);
        setTarget(target);
        return guarded(() -> {
            MagicData data = MagicData.getPlayerMagicData(this);
            data.handleCastDuration();
            if (data.getCastDurationRemaining() > 0) heldSpell.onServerCastTick(level, heldLevel, this, data);
            return true;
        });
    }

    /** The half-second hit of the spell, or the next cast when this one has run its time. */
    public boolean burnHeld(ServerLevel level) {
        if (heldSpell == null) return false;
        return guarded(() -> {
            MagicData data = MagicData.getPlayerMagicData(this);
            if (data.getCastDurationRemaining() > 0) {
                heldSpell.onCast(level, heldLevel, this, CastSource.MOB, data);
            } else {
                heldSpell.onServerCastComplete(level, heldLevel, this, data, false);
                beginHold(level, data);
            }
            return true;
        });
    }

    private boolean guarded(java.util.function.BooleanSupplier run) {
        ArrayCasterEntity outer = casting;
        casting = this;
        try {
            return run.getAsBoolean();
        } catch (RuntimeException | LinkageError error) {
            if (error instanceof LinkageError) BINARY_FAILURES.add(castingSpell);
            discard();
            if (REPORTED.add(castingSpell)) RunicArraysMod.LOGGER.warn("Array cast failed for {}", castingSpell, error);
            return false;
        } finally {
            casting = outer;
        }
    }

    private void aim(Vec3 look) {
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, look.y))));
        setYRot(yaw);
        setXRot(pitch);
        yHeadRot = yaw;
        yBodyRot = yaw;
        yRotO = yaw;
        xRotO = pitch;
    }

    /** However a held caster goes, its flame goes with it. */
    @Override
    public void remove(RemovalReason reason) {
        AbstractSpell spell = heldSpell;
        heldSpell = null;
        if (spell != null && !level().isClientSide) {
            MagicData data = MagicData.getPlayerMagicData(this);
            try {
                spell.onServerCastComplete(level(), heldLevel, this, data, true);
            } catch (RuntimeException | LinkageError error) {
                if (REPORTED.add(castingSpell)) RunicArraysMod.LOGGER.warn("Array cast failed to end for {}", castingSpell, error);
            }
            if (data.getAdditionalCastData() instanceof EntityCastData cone) cone.discardCastingEntity();
        }
        super.remove(reason);
    }

    /** Only the turn matters: a caster never moves, and the client keeps it a little off its real place (see below). */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        clientYaw = yaw;
        clientPitch = pitch;
        clientTurn = 3;
    }

    /**
     * Client: turns smoothly between the server's updates and moves the flame onto the block. Iron's flames start 1.6
     * blocks in front of the caster, room for a body this caster does not have, and its lightning starts below the eyes.
     */
    private void clientHoldTick() {
        byte hold = entityData.get(DATA_HOLD);
        if (hold == 0) return;
        if (clientMuzzle == null) clientMuzzle = position();
        yRotO = getYRot();
        xRotO = getXRot();
        if (clientTurn > 0) {
            setYRot(getYRot() + net.minecraft.util.Mth.wrapDegrees(clientYaw - getYRot()) / clientTurn);
            setXRot(getXRot() + (clientPitch - getXRot()) / clientTurn);
            clientTurn--;
        }
        Vec3 at = hold == 2 ? clientMuzzle.add(0, 0.38, 0) : clientMuzzle.subtract(getLookAngle().scale(1.3));
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        setPos(at);
    }

    @Override
    public void tick() {
        if (level().isClientSide) {
            clientHoldTick();
            return;
        }
        if (heldSpell != null) {
            if (level().getGameTime() > heldUntil) discard();   // the block is gone, unloaded or switched off
            return;
        }
        if (--lifeTicks <= 0) {
            shots.removeIf(Entity::isRemoved);
            if (shots.isEmpty() || tickCount > LONGEST_HOLD) discard();
        }
    }

    /** The block and its shots decide when a caster goes, not the distance to the nearest player. */
    @Override
    public void checkDespawn() {}

    /** The array's owner, the owner's teammates and pets, and with PvP off every player, are allies of its proxy caster. */
    @Override
    public boolean isAlliedTo(Entity other) {
        if (super.isAlliedTo(other)) return true;
        if (!(level() instanceof ServerLevel sl)) return false;
        return allyCast ? ownerUuid != null && sparesFor(sl, ownerUuid, other) : mustSpare(sl, other);
    }

    /**
     * True when an array owned by {@code owner} must not hurt {@code target}: the owner, a teammate,
     * or a pet of the owner, unless allowFriendlyFire is on.
     */
    public static boolean sparesFor(ServerLevel level, UUID owner, Entity target) {
        if (RAConfig.ALLOW_FRIENDLY_FIRE.get()) return false;
        if (owner.equals(target.getUUID())) return true;
        if (target instanceof OwnableEntity pet && owner.equals(pet.getOwnerUUID())) return true;
        return isFriendOf(level, owner, target);
    }

    /** A server with PvP off: a player's array hurts no other player, the same as the player's own weapons. */
    public static boolean pvpForbids(ServerLevel level, UUID owner, Entity target) {
        return target instanceof Player && !owner.equals(target.getUUID()) && !level.getServer().isPvpAllowed();
    }

    /**
     * The owner's teammates, whatever allowFriendlyFire says. Works while the owner is in another dimension or
     * offline: the scoreboard team is looked up by the owner's name.
     */
    public static boolean isFriendOf(ServerLevel level, UUID owner, Entity target) {
        Player player = level.getServer().getPlayerList().getPlayer(owner);
        if (player == null) {
            // Players outside the player list (fake players of other mods) are found in their own level.
            for (ServerLevel l : level.getServer().getAllLevels()) {
                player = l.getPlayerByUUID(owner);
                if (player != null) break;
            }
        }
        if (player != null) return player.isAlliedTo(target) || target.isAlliedTo(player);
        var cache = level.getServer().getProfileCache();
        if (cache == null) return false;
        String name = cache.get(owner).map(com.mojang.authlib.GameProfile::getName).orElse(null);
        if (name == null) return false;
        net.minecraft.world.scores.PlayerTeam team = level.getScoreboard().getPlayersTeam(name);
        return team != null && target.isAlliedTo(team);
    }

    /** Owner of the array behind a damage source, if any: the proxy caster itself or a shot it fired. */
    @Nullable
    private static UUID arrayOwner(DamageSource source) {
        if (source.getEntity() instanceof ArrayCasterEntity caster) return caster.getOwnerUuid();
        Entity direct = source.getDirectEntity();
        if (direct instanceof ArrayCasterEntity caster) return caster.getOwnerUuid();
        if (direct != null && direct.getPersistentData().hasUUID(TAG_ARRAY_OWNER)) return direct.getPersistentData().getUUID(TAG_ARRAY_OWNER);
        return null;
    }

    /**
     * The game changes a mob's damage to players with the difficulty, but never a player's own spells. An array is its
     * owner's weapon, so what the difficulty did to the hit is taken back.
     */
    private static float undoDifficulty(Entity target, DamageSource source, float amount) {
        if (!(target instanceof Player) || !(source.getEntity() instanceof ArrayCasterEntity)
                || source.type().scaling() != DamageScaling.WHEN_CAUSED_BY_LIVING_NON_PLAYER) return amount;
        return switch (target.level().getDifficulty()) {
            case EASY -> amount > 2f ? (amount - 1f) * 2f : amount;
            case HARD -> amount / 1.5f;
            default -> amount;
        };
    }

    /** A shot saved with its chunk comes back without its caster, so the owner check also runs on every hit. */
    public static void spareOwnerAndAllies(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        UUID owner = arrayOwner(event.getSource());
        if (owner == null) return;
        if (sparesFor(sl, owner, event.getEntity()) || pvpForbids(sl, owner, event.getEntity())) {
            event.setCanceled(true);
            return;
        }
        event.setAmount(undoDifficulty(event.getEntity(), event.getSource(), event.getAmount()));
        // Kills by an array count as the owner's kills: experience and player-only loot drop as for a hand kill.
        Player player = sl.getServer().getPlayerList().getPlayer(owner);
        if (player == null) player = sl.getPlayerByUUID(owner);
        if (player != null && !player.isSpectator() && event.getEntity() != player) event.getEntity().setLastHurtByPlayer(player);
    }

    /**
     * A few spells (Acid Orb, Frostwave) put their effect on everybody near without asking who is a friend. The effect
     * itself does not say where it comes from, so this looks for the running cast, or for an array shot close by whose
     * own code is adding the effect.
     */
    public static void spareFromEffects(MobEffectEvent.Applicable event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel sl) || event.getEffectInstance().getEffect().value().isBeneficial()) return;
        boolean spare = casting != null && !casting.allyCast && casting.mustSpare(sl, target);
        if (!spare) {
            Set<Class<?>> near = new HashSet<>();
            for (Entity shot : sl.getEntities(target, target.getBoundingBox().inflate(EFFECT_REACH),
                    e -> !(e instanceof LivingEntity) && e.getPersistentData().hasUUID(TAG_ARRAY_OWNER))) {
                UUID owner = shot.getPersistentData().getUUID(TAG_ARRAY_OWNER);
                if (sparesFor(sl, owner, target) || pvpForbids(sl, owner, target)) near.add(shot.getClass());
            }
            spare = !near.isEmpty() && CALLERS.walk(frames -> frames.anyMatch(f -> near.contains(f.getDeclaringClass())));
        }
        if (spare) event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
    }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean isIgnoringBlockTriggers() { return true; }

    @Override
    public boolean hurt(DamageSource source, float amount) { return false; }

    @Override
    public boolean shouldBeSaved() { return false; }
}
