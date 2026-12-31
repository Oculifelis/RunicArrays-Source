package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RAEntities;
import dev.oculifelis.runicarrays.registry.RATags;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class PocketArrayMarkerBlockEntity extends BlockEntity {
    /** A Pocket Array reaches 18 blocks where a pylon reaches 20; a data pack's range for a spell counts for both. */
    private static final float RANGE_SHARE = 0.9f;

    @Nullable
    private ResourceLocation spellId;
    private int spellLevel = 1;
    @Nullable
    private UUID ownerUuid;
    private int ticksRemaining = 300; // 15 seconds
    private int castsRemaining = 3;
    private int castTimer = 15;
    private long clientSyncTick = -1;

    public PocketArrayMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.POCKET_ARRAY_MARKER.get(), pos, state);
    }

    public void configure(ResourceLocation spellId, int spellLevel, UUID ownerUuid, int initialDelay) {
        this.spellId = spellId;
        this.spellLevel = Math.max(1, spellLevel);
        this.ownerUuid = ownerUuid;
        this.castTimer = Math.max(5, initialDelay);
        this.ticksRemaining = 300;
        this.castsRemaining = 3;
        syncToClient();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PocketArrayMarkerBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        if (--be.ticksRemaining % 20 == 0) be.setChanged();
        if (be.ticksRemaining <= 0 || be.castsRemaining <= 0) {
            sl.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (be.castTimer > 0 && --be.castTimer % 20 == 0) be.setChanged();
        if (be.castTimer <= 0 && be.spellId != null) {
            AbstractSpell spell = SpellRegistry.getSpell(be.spellId);
            if (ArraySpells.pocket(be.spellId)) {
                Vec3 origin = Vec3.atCenterOf(pos).add(0, 0.5, 0);
                boolean ally = ArraySpells.allyOnly(spell);
                float range = RADataReload.getSpellBehavior(be.spellId).range() * RANGE_SHARE;
                LivingEntity target = ally ? be.findAlly(sl, origin, range, ArraySpells.heals(spell)) : be.findEnemy(sl, origin, range);
                if (target == null) {
                    // Nothing to cast on: wait and look again instead of spending a cast on empty air.
                    be.castTimer = 10;
                    be.setChanged();
                    return;
                }
                Vec3 dir = target.getEyePosition().subtract(origin);
                Vec3 feet = ArraySight.underfoot(sl, spell, origin, dir, target);
                if (feet != null) {
                    origin = feet;
                    dir = ArraySight.DOWN;
                }
                ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(sl);
                boolean cast = false;
                if (caster != null) {
                    caster.setOwnerUuid(be.ownerUuid);
                    caster.setAllyCast(ally);
                    cast = caster.castAt(sl, origin, dir, spell, be.spellLevel, target);
                }
                if (!cast) {
                    // The spell refused this target (or could not cast): keep the shot and try again shortly.
                    be.castTimer = 10;
                    be.setChanged();
                    return;
                }
            }
            be.castsRemaining--;
            be.castTimer = 60;
            be.setChanged();
        }
    }

    /** The nearest hostile mob in sight that is not the owner's own summon, a friend's, or in pylon_ignored. */
    @Nullable
    private LivingEntity findEnemy(ServerLevel sl, Vec3 origin, float range) {
        return sl.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(range),
                        e -> e.isAlive() && e instanceof Enemy && !e.getType().is(RATags.PYLON_IGNORED)
                                && (ownerUuid == null || !ArrayCasterEntity.sparesFor(sl, ownerUuid, e)))
                .stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(origin)))
                .filter(e -> ArraySight.clear(sl, origin, e)).findFirst().orElse(null);
    }

    /** The owner or a teammate in range: hurt ones first, then those in sight, then nearest. A healing spell waits for a hurt one. */
    @Nullable
    private LivingEntity findAlly(ServerLevel sl, Vec3 origin, float range, boolean healing) {
        if (ownerUuid == null) return null;
        return sl.getEntitiesOfClass(Player.class, new AABB(worldPosition).inflate(range),
                        p -> p.isAlive() && !p.isSpectator() && !(healing && p.getHealth() >= p.getMaxHealth())
                                && (ownerUuid.equals(p.getUUID()) || ArrayCasterEntity.isFriendOf(sl, ownerUuid, p)))
                .stream().min(Comparator.comparing((Player p) -> p.getHealth() >= p.getMaxHealth())
                        .thenComparing(p -> !ArraySight.clear(sl, origin, p))
                        .thenComparingDouble(p -> p.distanceToSqr(origin))).orElse(null);
    }

    @Nullable
    public AbstractSpell getActiveSpell() {
        return spellId != null ? SpellRegistry.getSpell(spellId) : null;
    }

    public void syncToClient() {
        if (level != null && !level.isClientSide) {
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (spellId != null) tag.putString("SpellId", spellId.toString());
        tag.putInt("SpellLevel", spellLevel);
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putInt("TicksRemaining", ticksRemaining);
        tag.putInt("CastsRemaining", castsRemaining);
        tag.putInt("CastTimer", castTimer);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        spellId = tag.contains("SpellId") ? ResourceLocation.tryParse(tag.getString("SpellId")) : null;
        spellLevel = Math.max(1, tag.getInt("SpellLevel"));
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ticksRemaining = tag.getInt("TicksRemaining");
        castsRemaining = tag.getInt("CastsRemaining");
        castTimer = tag.contains("CastTimer") ? tag.getInt("CastTimer") : 15;
        if (level != null && level.isClientSide) clientSyncTick = level.getGameTime();
    }

    /** Client-side 1..0 fade over the array's last two seconds. */
    public float getClientFade(float partialTick) {
        if (level == null || clientSyncTick < 0) return 1f;
        float left = ticksRemaining - (level.getGameTime() - clientSyncTick) - partialTick;
        return Math.max(0f, Math.min(1f, left / 40f));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
