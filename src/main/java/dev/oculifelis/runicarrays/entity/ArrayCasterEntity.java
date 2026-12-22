package dev.oculifelis.runicarrays.entity;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import net.minecraft.resources.ResourceLocation;
import dev.oculifelis.runicarrays.RunicArraysMod;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.mobs.abstract_spell_casting_mob.AbstractSpellCastingMob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.oculifelis.runicarrays.config.RAConfig;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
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

    /** Scales this proxy's spell power (mirror Split and Overcharge lenses). */
    public void setSpellPowerScale(double scale) {
        double previous = spellPowerScale;
        spellPowerScale = scale;
        var attr = getAttribute(AttributeRegistry.SPELL_POWER);
        if (attr != null) attr.setBaseValue(attr.getBaseValue() * scale / previous);
    }

    public double spellPowerScale() { return spellPowerScale; }

    private int lifeTicks = 4;
    @Nullable
    private UUID ownerUuid;

    public ArrayCasterEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setInvulnerable(true);
        this.setSilent(true);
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
        try {
            MagicData data = MagicData.getPlayerMagicData(this);
            data.setMana(Math.max(1000.0f, spell.getManaCost(spellLevel) * 2.0f));
            if (!spell.checkPreCastConditions(level, spellLevel, this, data)) return false;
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
        }
    }

    @Override
    public void tick() {
        if (!level().isClientSide) {
            lifeTicks--;
            if (lifeTicks <= 0) {
                discard();
            }
        }
    }

    /** The array's owner, the owner's teammates and the owner's pets are allies of its proxy caster. */
    @Override
    public boolean isAlliedTo(Entity other) {
        if (super.isAlliedTo(other)) return true;
        return ownerUuid != null && level() instanceof ServerLevel sl && sparesFor(sl, ownerUuid, other);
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

    /** Array shots and area spells outlive their 4-tick caster, so the owner check also runs on every hit. */
    public static void spareOwnerAndAllies(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        UUID owner = arrayOwner(event.getSource());
        if (owner == null) return;
        if (sparesFor(sl, owner, event.getEntity()) || pvpForbids(sl, owner, event.getEntity())) {
            event.setCanceled(true);
            return;
        }
        // Kills by an array count as the owner's kills: experience and player-only loot drop as for a hand kill.
        Player player = sl.getServer().getPlayerList().getPlayer(owner);
        if (player == null) player = sl.getPlayerByUUID(owner);
        if (player != null && !player.isSpectator() && event.getEntity() != player) event.getEntity().setLastHurtByPlayer(player);
    }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean hurt(DamageSource source, float amount) { return false; }

    @Override
    public boolean shouldBeSaved() { return false; }
}
