package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.network.RANetwork;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RAEntities;
import dev.oculifelis.runicarrays.registry.RATags;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import io.redspace.ironsspellbooks.item.SpellBook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class SpellPylonBlockEntity extends LinkedArrayBlockEntity implements IChainTriggerable {
    public enum TargetMode {
        HOSTILE, BOSS, ALLY, CHAIN_ONLY;
        public Component displayName() {
            return Component.translatable("mode.runicarrays.target." + name().toLowerCase(java.util.Locale.ROOT));
        }
        public TargetMode next() {
            TargetMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private ItemStack storedScroll = ItemStack.EMPTY;
    @Nullable
    private ResourceLocation imprintedSpellId;
    private int imprintedSpellLevel = 1;
    private int bookSlotCursor = 0;
    private TargetMode targetMode = TargetMode.HOSTILE;
    @Nullable
    private UUID ownerUuid;
    private boolean openToAll;
    @Nullable
    private BlockPos linkedWellPos;
    @Nullable
    private BlockPos chainTargetPos;
    private int cooldownTicks = 0;
    private int scanDelay = 0;
    private long clientBloomTick = -100;
    /** Held spells: the burn itself, its target, when to look again, and until when a chain pulse keeps it going. */
    private final HeldCast heldCast = new HeldCast();
    private final HeldCast.Glow clientGlow = new HeldCast.Glow();
    @Nullable
    private LivingEntity burnTarget;
    private long burnUntil = -1;
    /** A burn that starts before chainUntil comes from a chain pulse and passes on only the hops that pulse had left. */
    private long chainUntil = -1;
    private int chainDepth;
    private boolean burning;

    public SpellPylonBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.SPELL_PYLON.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SpellPylonBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !be.resolveCopiedLinks(sl)) return;
        // The wait runs whatever the pylon holds now, or a held spell loaded during it would never answer a chain
        boolean resting = be.cooldownTicks > 0;
        if (resting && --be.cooldownTicks % 20 == 0) be.setChanged();
        AbstractSpell spell = be.getActiveSpell();
        if (ArraySpells.held(spell)) {
            be.heldTick(sl, spell);
            return;
        }
        be.stopBurning();
        if (resting || be.targetMode == TargetMode.CHAIN_ONLY) return;
        if (spell == null || spell == SpellRegistry.none()) return;
        RADataReload.SpellBehavior beh = RADataReload.getSpellBehavior(spell.getSpellResource());
        if (!ArraySpells.accepts(spell, be.castsForAllies(spell))) return;
        float cost = (float) (spell.getManaCost(be.imprintedSpellLevel) * RAConfig.MANA_COST_MULTIPLIER.get() * beh.manaMultiplier());
        if (!ArrayMana.canPay(sl, pos, be.resolveWell(sl), be.ownerUuid, cost)) return;

        if (be.scanDelay > 0) {
            be.scanDelay--;
            return;
        }
        LivingEntity target = be.findTarget(sl, spell, beh.range(), true);
        if (target != null) {
            be.castSpellAt(sl, target.getEyePosition(), target, RAConfig.MAX_CHAIN_DEPTH.get());
        } else {
            be.scanDelay = 5;   // nothing in range: look again a quarter second later, not every tick
        }
    }

    /** A held spell burns while a target is in range and in sight, and turns with it. A chain pulse is worth two seconds. */
    private void heldTick(ServerLevel sl, AbstractSpell spell) {
        long now = sl.getGameTime();
        float range = RADataReload.heldSpell(spell).range();
        if (targetMode == TargetMode.ALLY || (targetMode == TargetMode.CHAIN_ONLY && burnUntil < now)) {
            burnTarget = null;
        } else if (burnTarget == null || (now + worldPosition.asLong()) % 5 == 0) {
            if (burnTarget != null || scanDelay-- <= 0) {
                burnTarget = findTarget(sl, spell, range, true);
                scanDelay = 5;
            }
        }
        if (burnTarget == null || !burnTarget.isAlive() || burnTarget.isRemoved() || burnTarget.level() != sl) {
            burnTarget = null;
            stopBurning();
            return;
        }
        Vec3 look = burnTarget.getBoundingBox().getCenter().subtract(castOrigin());
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 1, 0);
        boolean was = heldCast.burning();
        boolean on = heldCast.burn(sl, worldPosition, resolveWell(sl), ownerUuid, spell, imprintedSpellLevel, castOrigin(), look, burnTarget);
        showBurning(on);
        if (on && !was) triggerNext(sl, now <= chainUntil ? chainDepth : RAConfig.MAX_CHAIN_DEPTH.get());
    }

    /** Puts out a held spell. Also called when the block is broken. */
    public void stopBurning() {
        heldCast.stop();
        showBurning(false);
    }

    private void showBurning(boolean on) {
        if (burning == on) return;
        burning = on;
        syncToClient();
    }

    public boolean isBurning() { return burning; }

    private void triggerNext(ServerLevel sl, int remainingDepth) {
        if (chainTargetPos != null && remainingDepth > 0 && sl.isLoaded(chainTargetPos)
                && sl.getBlockEntity(chainTargetPos) instanceof IChainTriggerable next) {
            next.triggerFromChain(remainingDepth, worldPosition);
        }
    }

    private boolean isFriendly(ServerLevel level, LivingEntity entity) {
        if (ownerUuid == null) return false;
        return ownerUuid.equals(entity.getUUID()) || ArrayCasterEntity.isFriendOf(level, ownerUuid, entity);
    }

    /** This spell goes to friends: Ally mode, or a Chain Only pylon that holds a spell only friends can use. */
    private boolean castsForAllies(AbstractSpell spell) {
        return targetMode == TargetMode.ALLY || (targetMode == TargetMode.CHAIN_ONLY && ArraySpells.allyOnly(spell));
    }

    private Vec3 castOrigin() { return Vec3.atCenterOf(worldPosition).add(0, 1.15, 0); }

    /**
     * An enemy: priority mobs first, then the nearest one in sight. A friend: hurt ones first, then those in sight,
     * then the nearest; a healing spell waits until somebody is hurt.
     */
    @Nullable
    private LivingEntity findTarget(ServerLevel level, AbstractSpell spell, float range, boolean needSight) {
        boolean ally = castsForAllies(spell);
        boolean healing = ally && ArraySpells.heals(spell);
        AABB box = new AABB(worldPosition).inflate(range);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (e.distanceToSqr(Vec3.atCenterOf(worldPosition)) > range * range) return false;
            if (!e.isAlive() || e.isSpectator() || e.isInvisible() || e instanceof ArrayCasterEntity) return false;
            if (e.getType().is(RATags.PYLON_IGNORED)) return false;
            if (ally) {
                return e instanceof Player && isFriendly(level, e) && !(healing && e.getHealth() >= e.getMaxHealth());
            }
            if (ownerUuid != null && ArrayCasterEntity.sparesFor(level, ownerUuid, e)) return false;
            if (targetMode == TargetMode.BOSS) {
                // Boss mode is for mobs: a player with a large health pool is no target
                return e.getType().is(RATags.PYLON_PRIORITY) || (!(e instanceof Player) && e.getMaxHealth() >= 100.0f);
            }
            return e instanceof Enemy || e.getType().is(RATags.PYLON_PRIORITY);
        });
        if (candidates.isEmpty()) return null;
        Vec3 origin = Vec3.atCenterOf(worldPosition);
        Vec3 from = castOrigin();
        if (ally) {
            candidates.sort(Comparator
                    .comparing((LivingEntity e) -> e.getHealth() >= e.getMaxHealth())
                    .thenComparing(e -> !ArraySight.clear(level, from, e))
                    .thenComparingDouble(e -> e.distanceToSqr(origin)));
            return candidates.get(0);
        }
        candidates.sort(Comparator
                .comparing((LivingEntity e) -> !e.getType().is(RATags.PYLON_PRIORITY))
                .thenComparingDouble(e -> e.distanceToSqr(origin)));
        for (LivingEntity e : candidates) if (ArraySight.clear(level, from, e)) return e;
        return needSight ? null : candidates.get(0);
    }

    @Override
    public boolean triggerFromChain(int remainingDepth, @Nullable BlockPos sourcePos) {
        if (!(level instanceof ServerLevel sl) || remainingDepth <= 0 || cooldownTicks > 0 || hasPendingLinkMove()) return false;
        AbstractSpell spell = getActiveSpell();
        if (spell == null || spell == SpellRegistry.none()) return false;
        if (ArraySpells.held(spell)) {
            if (targetMode == TargetMode.ALLY || heldCast.burning() || findTarget(sl, spell, RADataReload.heldSpell(spell).range(), true) == null
                    || !ArrayMana.canPay(sl, worldPosition, resolveWell(sl), ownerUuid, HeldCast.stepCost(spell, imprintedSpellLevel))) return false;
            burnUntil = sl.getGameTime() + 40;
            chainUntil = burnUntil;
            chainDepth = remainingDepth - 1;
            scanDelay = 0;
            return true;
        }
        RADataReload.SpellBehavior beh = RADataReload.getSpellBehavior(spell.getSpellResource());
        boolean ally = castsForAllies(spell);
        if (!ArraySpells.accepts(spell, ally)) return false;

        LivingEntity target = findTarget(sl, spell, beh.range(), false);
        if (target == null) return false;   // nobody in range: hold the shot and keep the mana
        return castSpellAt(sl, target.getEyePosition(), target, remainingDepth - 1);
    }

    public boolean castSpellAt(ServerLevel sl, Vec3 aimTarget, @Nullable LivingEntity target, int remainingDepth) {
        if (hasPendingLinkMove()) return false;
        AbstractSpell spell = getActiveSpell();
        if (spell == null || spell == SpellRegistry.none()) return false;
        RADataReload.SpellBehavior beh = RADataReload.getSpellBehavior(spell.getSpellResource());
        boolean ally = castsForAllies(spell);
        if (!ArraySpells.accepts(spell, ally)) return false;

        float manaCost = (float) (spell.getManaCost(imprintedSpellLevel) * RAConfig.MANA_COST_MULTIPLIER.get() * beh.manaMultiplier());
        ArcaneWellBlockEntity well = resolveWell(sl);
        if (!ArrayMana.canPay(sl, worldPosition, well, ownerUuid, manaCost)) return false;

        if (ally && (target == null || !isFriendly(sl, target))) return false;
        Vec3 castOrigin = castOrigin();
        Vec3 lookDir = aimTarget.subtract(castOrigin);
        if (lookDir.lengthSqr() < 1e-4) lookDir = new Vec3(0, 0, 1);
        Vec3 feet = ArraySight.underfoot(sl, spell, castOrigin, lookDir, target);
        if (feet != null) {
            castOrigin = feet;
            lookDir = ArraySight.DOWN;
        }

        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(sl);
        if (caster == null) return false;
        caster.setOwnerUuid(ownerUuid);
        caster.setAllyCast(ally);
        // Pay first: a mirror bounce during the cast may draw on the same well.
        ArrayMana.Payment paid = ArrayMana.pay(sl, worldPosition, well, ownerUuid, manaCost);
        if (paid == null) return false;
        boolean ok = caster.castAt(sl, castOrigin, lookDir, spell, imprintedSpellLevel, target);
        if (!ok) {
            paid.refund();
            cooldownTicks = 20;
            setChanged();
            return false;
        }
        int baseCd = Math.max(20, spell.getSpellCooldown());
        cooldownTicks = Math.max(10, (int) (baseCd * RAConfig.COOLDOWN_MULTIPLIER.get() * beh.cooldownMultiplier()));
        setChanged();

        var style = RADataReload.getSchoolStyle(RADataReload.schoolOf(spell));
        PacketDistributor.sendToPlayersTrackingChunk(sl, sl.getChunkAt(worldPosition).getPos(),
                new RANetwork.CastBloomPulse(worldPosition, style.primaryColor()));

        triggerNext(sl, remainingDepth);
        return true;
    }

    @Nullable
    private ArcaneWellBlockEntity resolveWell(ServerLevel sl) {
        int range = RAConfig.WELL_LINK_RANGE.get();
        if (linkedWellPos != null && linkedWellPos.distSqr(worldPosition) <= (double) range * range && sl.isLoaded(linkedWellPos)) {
            if (sl.getBlockEntity(linkedWellPos) instanceof ArcaneWellBlockEntity well) return well;
        }
        return null;
    }

    public boolean handleInteract(Player player, ItemStack held, boolean sneaking) {
        if (level == null) return false;
        // The client claims the click only when the server will act on it, so placing blocks against
        // this block or using other items on it still works without a client/server mismatch.
        if (level.isClientSide) return ArraySpells.actsOnCaster(held, sneaking);
        if (!ArraySpells.actsOnCaster(held, sneaking)) return false;
        if (!DeviceAccess.mayChange(level, getLockOwner(), player)) return true;
        // Only a click that changes the block claims one with no owner yet
        if (ownerUuid == null) { ownerUuid = player.getUUID(); openToAll = true; setChanged(); }

        // Imprint from Spellbook (does NOT consume book)
        if (held.getItem() instanceof SpellBook && ISpellContainer.isSpellContainer(held)) {
            List<SpellSlot> slots = ISpellContainer.get(held).getActiveSpells();
            if (!slots.isEmpty()) {
                SpellSlot slot = slots.get(bookSlotCursor % slots.size());
                bookSlotCursor = (bookSlotCursor + 1) % slots.size();
                if (!ArraySpells.pylonTakes(slot.getSpell())) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
                    return true;
                }
                if (!storedScroll.isEmpty()) {
                    if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                    storedScroll = ItemStack.EMPTY;
                }
                selectCompatibleMode(slot.getSpell());
                imprintedSpellId = slot.getSpell().getSpellResource();
                imprintedSpellLevel = Math.max(1, slot.getLevel());
                syncToClient();
                level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.7f, 1.3f);
                player.displayClientMessage(Component.translatable("message.runicarrays.imprinted",
                        slot.getSpell().getDisplayName(player), imprintedSpellLevel), true);
                return true;
            }
        }

        // Slot a Scroll
        if (ArraySpells.isScroll(held)) {
            SpellData data = ISpellContainer.get(held).getSpellAtIndex(0);
            if (data != null && data != SpellData.EMPTY && data.getSpell() != SpellRegistry.none()) {
                if (!ArraySpells.pylonTakes(data.getSpell())) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
                    return true;
                }
                if (!storedScroll.isEmpty()) {
                    if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                }
                storedScroll = held.copyWithCount(1);
                if (!player.getAbilities().instabuild) held.shrink(1);
                selectCompatibleMode(data.getSpell());
                imprintedSpellId = data.getSpell().getSpellResource();
                imprintedSpellLevel = Math.max(1, data.getLevel());
                syncToClient();
                level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.7f, 1.4f);
                player.displayClientMessage(Component.translatable("message.runicarrays.imprinted",
                        data.getSpell().getDisplayName(player), imprintedSpellLevel), true);
                return true;
            }
        }

        // Sneak + empty hand: pop scroll / clear imprint
        if (sneaking && held.isEmpty()) {
            if (!storedScroll.isEmpty()) {
                if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                storedScroll = ItemStack.EMPTY;
            }
            imprintedSpellId = null;
            imprintedSpellLevel = 1;
            syncToClient();
            return true;
        }
        return false;
    }

    private void selectCompatibleMode(AbstractSpell spell) {
        if (targetMode == TargetMode.CHAIN_ONLY) return;   // a chain pulse can fire any spell a pylon takes
        if (ArraySpells.held(spell)) {
            if (targetMode == TargetMode.ALLY) targetMode = TargetMode.HOSTILE;
            return;
        }
        if (!ArraySpells.accepts(spell, false)) targetMode = TargetMode.ALLY;
        else if (targetMode == TargetMode.ALLY && !ArraySpells.accepts(spell, true)) targetMode = TargetMode.HOSTILE;
    }

    public void cycleTargetMode(Player player) {
        AbstractSpell spell = getActiveSpell();
        boolean held = ArraySpells.held(spell);
        boolean loaded = ArraySpells.canLoad(spell);
        // Modes the loaded spell can never fire in are passed over; Chain Only always works, so this ends.
        do {
            targetMode = targetMode.next();
        } while (targetMode != TargetMode.CHAIN_ONLY && (held ? targetMode == TargetMode.ALLY
                : loaded && !ArraySpells.accepts(spell, targetMode == TargetMode.ALLY)));
        syncToClient();
        player.displayClientMessage(Component.translatable("message.runicarrays.target_mode", targetMode.displayName()), true);
    }

    public void setImprintedSpellDirect(ResourceLocation spellId, int spellLevel) {
        this.imprintedSpellId = spellId;
        this.imprintedSpellLevel = Math.max(1, spellLevel);
        syncToClient();
    }

    public void setOwnerUuid(@Nullable UUID uuid) { this.ownerUuid = uuid; setChanged(); }

    /** The owner the access setting guards. A block with no saved owner stays open after a player claims it. */
    @Nullable
    public UUID getLockOwner() { return openToAll ? null : ownerUuid; }
    @Nullable public UUID getOwnerUuid() { return ownerUuid; }
    public void setLinkedWellPos(@Nullable BlockPos pos) { this.linkedWellPos = pos; syncToClient(); }
    public void setChainTargetPos(@Nullable BlockPos pos) { this.chainTargetPos = pos; syncToClient(); }
    @Nullable public BlockPos getLinkedWellPos() { return linkedWellPos; }
    @Nullable public BlockPos getChainTargetPos() { return chainTargetPos; }
    @Nullable public ResourceLocation getImprintedSpellId() { return imprintedSpellId; }
    public int getImprintedSpellLevel() { return imprintedSpellLevel; }
    public ItemStack getStoredScroll() { return storedScroll; }
    public TargetMode getTargetMode() { return targetMode; }

    @Nullable
    public AbstractSpell getActiveSpell() {
        return imprintedSpellId != null ? SpellRegistry.getSpell(imprintedSpellId) : null;
    }

    public void triggerClientBloom() {
        if (level != null) clientBloomTick = level.getGameTime();
    }

    public float getClientBloomFactor(float partialTick) {
        if (level == null) return 0f;
        float held = clientGlow.at(level.getGameTime() + (double) partialTick, burning);
        float age = (level.getGameTime() - clientBloomTick) + partialTick;
        if (age < 0 || age > 18f) return held;
        return Math.max(held, 1.0f - (age / 18f));
    }

    @Override
    protected boolean remapLinks(MovedLinks links) {
        BlockPos well = links.target(linkedWellPos, ArcaneWellBlockEntity.class);
        BlockPos chain = links.target(chainTargetPos, IChainTriggerable.class);
        if (links.waiting()) return false;
        linkedWellPos = well;
        chainTargetPos = chain;
        return true;
    }

    @Override
    public void syncToClient() {
        if (level != null && !level.isClientSide) {
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Cooldown", cooldownTicks);
        if (!storedScroll.isEmpty()) tag.put("StoredScroll", storedScroll.save(registries));
        if (imprintedSpellId != null) tag.putString("SpellId", imprintedSpellId.toString());
        tag.putInt("SpellLevel", imprintedSpellLevel);
        tag.putString("TargetMode", targetMode.name());
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        if (openToAll) tag.putBoolean("OpenToAll", true);
        if (linkedWellPos != null) tag.put("WellPos", NbtUtils.writeBlockPos(linkedWellPos));
        if (chainTargetPos != null) tag.put("ChainPos", NbtUtils.writeBlockPos(chainTargetPos));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cooldownTicks = Math.max(0, tag.getInt("Cooldown"));
        storedScroll = tag.contains("StoredScroll") ? ItemStack.parseOptional(registries, tag.getCompound("StoredScroll")) : ItemStack.EMPTY;
        imprintedSpellId = tag.contains("SpellId") ? ResourceLocation.tryParse(tag.getString("SpellId")) : null;
        imprintedSpellLevel = Math.max(1, tag.getInt("SpellLevel"));
        try {
            targetMode = TargetMode.valueOf(tag.getString("TargetMode"));
        } catch (Exception e) {
            targetMode = TargetMode.HOSTILE;
        }
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        openToAll = tag.getBoolean("OpenToAll");
        linkedWellPos = tag.contains("WellPos") ? NbtUtils.readBlockPos(tag, "WellPos").orElse(null) : null;
        chainTargetPos = tag.contains("ChainPos") ? NbtUtils.readBlockPos(tag, "ChainPos").orElse(null) : null;
        burning = tag.getBoolean("Burning");   // only in the client's copy, never in a save
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        tag.putBoolean("Burning", burning);
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
