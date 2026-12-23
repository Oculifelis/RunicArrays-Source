package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.network.RANetwork;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import io.redspace.ironsspellbooks.item.SpellBook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class SpellCircleNodeBlockEntity extends BlockEntity implements IChainTriggerable {
    public enum TriggerMode {
        STEP, PROXIMITY, PROXIMITY_HOSTILE, PROXIMITY_PLAYER, REDSTONE, CHAIN_ONLY;
        public Component displayName() {
            return Component.translatable("mode.runicarrays.trigger." + name().toLowerCase(java.util.Locale.ROOT));
        }
        public TriggerMode next() {
            TriggerMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private ItemStack storedScroll = ItemStack.EMPTY;
    @Nullable
    private ResourceLocation spellId;
    private int spellLevel = 1;
    private int bookSlotCursor = 0;
    private TriggerMode triggerMode = TriggerMode.STEP;
    @Nullable
    private UUID ownerUuid;
    @Nullable
    private BlockPos linkedWellPos;
    @Nullable
    private BlockPos chainTargetPos;
    private int cooldownTicks = 0;
    private boolean lastRedstone = false;
    private boolean pendingPulse = false;
    private int scanDelay = 0;
    private long clientBloomTick = -100;

    public SpellCircleNodeBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.SPELL_CIRCLE_NODE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SpellCircleNodeBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        boolean powered = sl.hasNeighborSignal(pos);
        boolean rising = powered && !be.lastRedstone;
        if (be.lastRedstone != powered) {
            be.lastRedstone = powered;
            be.setChanged();
        }
        // A pulse that arrives during the cooldown is held (one at most) and fires when the cooldown ends.
        if (rising && be.triggerMode == TriggerMode.REDSTONE) be.pendingPulse = true;
        if (be.cooldownTicks > 0) {
            be.cooldownTicks--;
            be.setChanged();
            return;
        }
        if (be.spellId == null) return;
        if (be.triggerMode == TriggerMode.REDSTONE) {
            if (be.pendingPulse) {
                be.pendingPulse = false;
                be.setChanged();
                be.castAlongNormal(sl, null, RAConfig.MAX_CHAIN_DEPTH.get());
            }
            return;
        }
        be.pendingPulse = false;

        if (be.scanDelay > 0) {
            be.scanDelay--;
            return;
        }
        if (be.triggerMode != TriggerMode.CHAIN_ONLY) {
            double inflate = be.triggerMode == TriggerMode.STEP ? 0.35 : 3.5;
            AABB box = new AABB(pos).inflate(inflate);
            List<LivingEntity> found = sl.getEntitiesOfClass(LivingEntity.class, box, entity -> {
                if (!entity.isAlive() || entity.isSpectator() || entity instanceof ArrayCasterEntity) return false;
                if (entity instanceof Enemy) return be.triggerMode != TriggerMode.PROXIMITY_PLAYER
                        && (be.ownerUuid == null || !ArrayCasterEntity.sparesFor(sl, be.ownerUuid, entity));   // the owner's own summons
                if (!(entity instanceof Player) || be.triggerMode == TriggerMode.PROXIMITY_HOSTILE) return false;
                if (be.ownerUuid != null && ArrayCasterEntity.pvpForbids(sl, be.ownerUuid, entity)) return false;   // nothing it casts may touch them
                return RAConfig.ALLOW_FRIENDLY_FIRE.get() || be.ownerUuid == null
                        || !ArrayCasterEntity.sparesFor(sl, be.ownerUuid, entity);
            });
            if (found.isEmpty()) {
                // Nobody there: look again a little later instead of every tick (Step reacts faster).
                be.scanDelay = be.triggerMode == TriggerMode.STEP ? 2 : 5;
            } else if (!be.castAlongNormal(sl, found.get(0), RAConfig.MAX_CHAIN_DEPTH.get())) {
                // Usually an empty well: look again in half a second rather than every tick.
                be.scanDelay = 10;
            }
        }
    }

    @Override
    public boolean triggerFromChain(int remainingDepth, @Nullable BlockPos sourcePos) {
        if (!(level instanceof ServerLevel sl) || remainingDepth <= 0 || cooldownTicks > 0) return false;
        return castAlongNormal(sl, null, remainingDepth - 1);
    }

    public boolean castAlongNormal(ServerLevel sl, @Nullable LivingEntity triggerEntity, int remainingDepth) {
        AbstractSpell spell = getActiveSpell();
        if (spell == null || spell == SpellRegistry.none()) return false;
        RADataReload.SpellBehavior beh = RADataReload.getSpellBehavior(spell.getSpellResource());
        if (!ArraySpells.accepts(spell, false)) return false;

        float cost = (float) (spell.getManaCost(spellLevel) * RAConfig.MANA_COST_MULTIPLIER.get() * beh.manaMultiplier());
        ArcaneWellBlockEntity well = resolveWell(sl);
        if (!ArrayMana.canPay(sl, worldPosition, well, ownerUuid, cost)) return false;

        Direction facing = getBlockState().getValue(SpellCircleNodeBlock.FACING);
        Vec3 origin = Vec3.atCenterOf(worldPosition).add(facing.getStepX() * 0.45, facing.getStepY() * 0.45, facing.getStepZ() * 0.45);
        Vec3 dir = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());

        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(sl);
        if (caster == null) return false;
        caster.setOwnerUuid(ownerUuid);
        // Pay first: a mirror bounce during the cast may draw on the same well.
        ArrayMana.Payment paid = ArrayMana.pay(sl, worldPosition, well, ownerUuid, cost);
        if (paid == null) return false;
        boolean ok = caster.castAt(sl, origin, dir, spell, spellLevel, triggerEntity);
        if (!ok) {
            paid.refund();
            cooldownTicks = 20;
            setChanged();
            return false;
        }
        setChanged();

        int baseCd = Math.max(20, spell.getSpellCooldown());
        cooldownTicks = Math.max(10, (int) (baseCd * RAConfig.COOLDOWN_MULTIPLIER.get() * beh.cooldownMultiplier()));

        var style = RADataReload.getSchoolStyle(RADataReload.schoolOf(spell));
        PacketDistributor.sendToPlayersTrackingChunk(sl, sl.getChunkAt(worldPosition).getPos(),
                new RANetwork.CastBloomPulse(worldPosition, style.primaryColor()));

        if (chainTargetPos != null && remainingDepth > 0 && sl.isLoaded(chainTargetPos)) {
            if (sl.getBlockEntity(chainTargetPos) instanceof IChainTriggerable next) {
                next.triggerFromChain(remainingDepth, worldPosition);
            }
        }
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
        if (!DeviceAccess.mayChange(level, ownerUuid, player)) return true;
        // Only a click that changes the block claims one with no owner yet
        if (ownerUuid == null) { ownerUuid = player.getUUID(); setChanged(); }

        // Copy from a spellbook, like the pylon: the book stays in the hand, each click takes its next active spell
        if (held.getItem() instanceof SpellBook && ISpellContainer.isSpellContainer(held)) {
            List<SpellSlot> slots = ISpellContainer.get(held).getActiveSpells();
            if (!slots.isEmpty()) {
                SpellSlot slot = slots.get(bookSlotCursor % slots.size());
                bookSlotCursor = (bookSlotCursor + 1) % slots.size();
                if (!ArraySpells.accepts(slot.getSpell(), false)) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
                    return true;
                }
                if (!storedScroll.isEmpty()) {
                    if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                    storedScroll = ItemStack.EMPTY;
                }
                spellId = slot.getSpell().getSpellResource();
                spellLevel = Math.max(1, slot.getLevel());
                syncToClient();
                level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.6f, 1.3f);
                player.displayClientMessage(Component.translatable("message.runicarrays.imprinted",
                        slot.getSpell().getDisplayName(player), spellLevel), true);
                return true;
            }
        }

        if (ArraySpells.isScroll(held)) {
            SpellData data = ISpellContainer.get(held).getSpellAtIndex(0);
            if (data != null && data != SpellData.EMPTY && data.getSpell() != SpellRegistry.none()) {
                if (!ArraySpells.accepts(data.getSpell(), false)) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
                    return true;
                }
                if (!storedScroll.isEmpty()) {
                    if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                }
                storedScroll = held.copyWithCount(1);
                if (!player.getAbilities().instabuild) held.shrink(1);
                spellId = data.getSpell().getSpellResource();
                spellLevel = Math.max(1, data.getLevel());
                syncToClient();
                level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.6f, 1.4f);
                return true;
            }
        }

        if (sneaking && held.isEmpty()) {
            if (!storedScroll.isEmpty()) {
                if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                storedScroll = ItemStack.EMPTY;
            }
            spellId = null;
            spellLevel = 1;
            syncToClient();
            return true;
        }
        return false;
    }

    public void cycleTriggerMode(Player player) {
        triggerMode = triggerMode.next();
        syncToClient();
        player.displayClientMessage(Component.translatable("message.runicarrays.trigger_mode", triggerMode.displayName()), true);
    }

    public void setSpellDirect(ResourceLocation id, int lvl) {
        this.spellId = id;
        this.spellLevel = Math.max(1, lvl);
        syncToClient();
    }

    public void setOwnerUuid(@Nullable UUID uuid) { this.ownerUuid = uuid; setChanged(); }
    @Nullable public UUID getOwnerUuid() { return ownerUuid; }
    public void setLinkedWellPos(@Nullable BlockPos pos) { this.linkedWellPos = pos; syncToClient(); }
    public void setChainTargetPos(@Nullable BlockPos pos) { this.chainTargetPos = pos; syncToClient(); }
    @Nullable public BlockPos getLinkedWellPos() { return linkedWellPos; }
    @Nullable public BlockPos getChainTargetPos() { return chainTargetPos; }
    @Nullable public ResourceLocation getSpellId() { return spellId; }
    public int getSpellLevel() { return spellLevel; }
    public ItemStack getStoredScroll() { return storedScroll; }
    public TriggerMode getTriggerMode() { return triggerMode; }

    @Nullable
    public AbstractSpell getActiveSpell() {
        return spellId != null ? SpellRegistry.getSpell(spellId) : null;
    }

    public void triggerClientBloom() {
        if (level != null) clientBloomTick = level.getGameTime();
    }

    public float getClientBloomFactor(float partialTick) {
        if (level == null) return 0f;
        float age = (level.getGameTime() - clientBloomTick) + partialTick;
        if (age < 0 || age > 18f) return 0f;
        return 1.0f - (age / 18f);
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
        tag.putInt("Cooldown", cooldownTicks);
        tag.putBoolean("Powered", lastRedstone);
        tag.putBoolean("PendingPulse", pendingPulse);
        if (!storedScroll.isEmpty()) tag.put("StoredScroll", storedScroll.save(registries));
        if (spellId != null) tag.putString("SpellId", spellId.toString());
        tag.putInt("SpellLevel", spellLevel);
        tag.putString("TriggerMode", triggerMode.name());
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        if (linkedWellPos != null) tag.put("WellPos", NbtUtils.writeBlockPos(linkedWellPos));
        if (chainTargetPos != null) tag.put("ChainPos", NbtUtils.writeBlockPos(chainTargetPos));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cooldownTicks = Math.max(0, tag.getInt("Cooldown"));
        lastRedstone = tag.getBoolean("Powered");
        pendingPulse = tag.getBoolean("PendingPulse");
        storedScroll = tag.contains("StoredScroll") ? ItemStack.parseOptional(registries, tag.getCompound("StoredScroll")) : ItemStack.EMPTY;
        spellId = tag.contains("SpellId") ? ResourceLocation.tryParse(tag.getString("SpellId")) : null;
        spellLevel = Math.max(1, tag.getInt("SpellLevel"));
        try {
            triggerMode = TriggerMode.valueOf(tag.getString("TriggerMode"));
        } catch (Exception e) {
            triggerMode = TriggerMode.STEP;
        }
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        linkedWellPos = tag.contains("WellPos") ? NbtUtils.readBlockPos(tag, "WellPos").orElse(null) : null;
        chainTargetPos = tag.contains("ChainPos") ? NbtUtils.readBlockPos(tag, "ChainPos").orElse(null) : null;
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
