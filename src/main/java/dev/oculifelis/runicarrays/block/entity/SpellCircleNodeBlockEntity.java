package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class SpellCircleNodeBlockEntity extends LinkedArrayBlockEntity implements IChainTriggerable {
    public enum TriggerMode {
        STEP, PROXIMITY, PROXIMITY_HOSTILE, PROXIMITY_PLAYER, REDSTONE, CHAIN_ONLY, STRIDE;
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
    private boolean openToAll;
    @Nullable
    private BlockPos linkedWellPos;
    @Nullable
    private BlockPos chainTargetPos;
    private int cooldownTicks = 0;
    private boolean lastRedstone = false;
    private boolean pendingPulse = false;
    private int scanDelay = 0;
    private long clientBloomTick = -100;
    /** Stride: who is on the pad (they fire it once, on arrival), and when each spell works for each player again. */
    private final Set<UUID> onPad = new HashSet<>();
    private final Map<StrideRest, Long> strideReady = new HashMap<>();
    private record StrideRest(UUID player, ResourceLocation spell) {}
    /** Ticks before a pad that could not cast looks at the same player again. */
    private static final int STRIDE_RETRY_TICKS = 40;
    /** Held spells: the burn itself, until when something wants it, and what the client was last told. */
    private final HeldCast heldCast = new HeldCast();
    private final HeldCast.Glow clientGlow = new HeldCast.Glow();
    private long burnUntil = -1;
    /** A burn that starts before chainUntil comes from a chain pulse and passes on only the hops that pulse had left. */
    private long chainUntil = -1;
    private int chainDepth;
    private boolean burning;
    /** The Array Keystone this circle belongs to right now. While that array charges or fires, the circle's own spell waits. */
    @Nullable
    private BlockPos arrayPos;
    private long arrayUntil;
    private boolean arrayBusy;

    public SpellCircleNodeBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.SPELL_CIRCLE_NODE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SpellCircleNodeBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !be.resolveCopiedLinks(sl)) return;
        boolean powered = sl.hasNeighborSignal(pos);
        boolean rising = powered && !be.lastRedstone;
        if (be.lastRedstone != powered) {
            be.lastRedstone = powered;
            be.setChanged();
        }
        // The wait runs whatever the circle does now, or a held spell loaded during it would never answer a chain
        boolean resting = be.cooldownTicks > 0;
        if (resting && --be.cooldownTicks % 20 == 0) be.setChanged();
        // A pulse that arrives during the cooldown is held (one at most) and fires when the cooldown ends.
        if (rising && be.triggerMode == TriggerMode.REDSTONE) be.pendingPulse = true;
        if (be.arrayBusy && be.arrayPos != null && be.arrayUntil >= sl.getGameTime()) {
            be.stopBurning();
            // A friend who poured mana into the array from a Stride pad has not just arrived on it when the array is done
            if (be.triggerMode == TriggerMode.STRIDE) {
                for (ServerPlayer p : be.onPadNow(sl)) be.onPad.add(p.getUUID());
            }
            return;
        }
        AbstractSpell loaded = be.getActiveSpell();
        if (be.triggerMode != TriggerMode.STRIDE && ArraySpells.held(loaded)) {
            be.pendingPulse = false;
            be.heldTick(sl, loaded, powered);
            return;
        }
        be.stopBurning();
        if (be.triggerMode == TriggerMode.STRIDE) {
            be.strideTick(sl);
            return;
        }
        if (resting || be.spellId == null) return;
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
            List<LivingEntity> found = be.whoTriggers(sl);
            if (found.isEmpty()) {
                // Nobody there: look again a little later instead of every tick (Step reacts faster).
                be.scanDelay = be.triggerMode == TriggerMode.STEP ? 2 : 5;
            } else if (!be.castAlongNormal(sl, found.get(0), RAConfig.MAX_CHAIN_DEPTH.get())) {
                // Usually an empty well: look again in half a second rather than every tick.
                be.scanDelay = 10;
            }
        }
    }

    /** Everyone who sets this circle off in Step mode or one of the Proximity modes. */
    private List<LivingEntity> whoTriggers(ServerLevel sl) {
        AABB box = new AABB(worldPosition).inflate(triggerMode == TriggerMode.STEP ? 0.35 : 3.5);
        return sl.getEntitiesOfClass(LivingEntity.class, box, entity -> acceptsTrigger(sl, entity, triggerMode));
    }

    private boolean acceptsTrigger(ServerLevel level, LivingEntity entity, TriggerMode mode) {
        if (!entity.isAlive() || entity.isSpectator() || entity instanceof ArrayCasterEntity) return false;
        if (entity instanceof Enemy) return mode != TriggerMode.PROXIMITY_PLAYER
                && (ownerUuid == null || !ArrayCasterEntity.sparesFor(level, ownerUuid, entity));
        if (!(entity instanceof Player) || mode == TriggerMode.PROXIMITY_HOSTILE) return false;
        if (ownerUuid != null && ArrayCasterEntity.pvpForbids(level, ownerUuid, entity)) return false;
        return RAConfig.ALLOW_FRIENDLY_FIRE.get() || ownerUuid == null
                || !ArrayCasterEntity.sparesFor(level, ownerUuid, entity);
    }

    @Nullable
    private LivingEntity nearestProximityTarget(ServerLevel level) {
        double range = 3.5;
        Vec3 center = Vec3.atCenterOf(worldPosition);
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(range),
                        entity -> entity.distanceToSqr(center) <= range * range
                                && acceptsTrigger(level, entity, TriggerMode.PROXIMITY))
                .stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(center))).orElse(null);
    }

    @Nullable
    private static Vec3 aimedOrigin(ServerLevel level, Vec3 normalOrigin, LivingEntity target) {
        AABB box = target.getBoundingBox().inflate(1.1);
        if (!box.contains(normalOrigin)) return normalOrigin;

        Vec3 center = box.getCenter();
        double edge = 0.01;
        List<Vec3> candidates = List.of(
                new Vec3(center.x, box.maxY + edge, center.z),
                new Vec3(box.minX - edge, center.y, center.z),
                new Vec3(box.maxX + edge, center.y, center.z),
                new Vec3(center.x, center.y, box.minZ - edge),
                new Vec3(center.x, center.y, box.maxZ + edge),
                new Vec3(center.x, box.minY - edge, center.z));
        for (Vec3 from : candidates) {
            BlockPos pos = BlockPos.containing(from);
            if (level.isLoaded(pos) && level.getBlockState(pos).isAir()
                    && ArraySight.clear(level, from, center, target)) return from;
        }
        return null;
    }

    /** A held spell burns while the signal is on (Redstone), while someone is in reach, or two seconds per chain pulse. */
    private void heldTick(ServerLevel sl, AbstractSpell spell, boolean powered) {
        long now = sl.getGameTime();
        if (triggerMode == TriggerMode.REDSTONE) {
            if (powered) burnUntil = now;
            else if (burnUntil < now + 1) burnUntil = -1;
        } else if (triggerMode != TriggerMode.CHAIN_ONLY && (now + worldPosition.asLong()) % 4 == 0 && !whoTriggers(sl).isEmpty()) {
            burnUntil = Math.max(burnUntil, now + 10);
        }
        boolean was = heldCast.burning();
        if (burnUntil < now) {
            stopBurning();
            return;
        }
        Direction facing = getBlockState().getValue(SpellCircleNodeBlock.FACING);
        Vec3 dir = Vec3.atLowerCornerOf(facing.getNormal());
        boolean on = heldCast.burn(sl, worldPosition, resolveWell(sl), ownerUuid, spell, spellLevel,
                Vec3.atCenterOf(worldPosition).add(dir.scale(0.45)), dir, null);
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

    /** An Array Keystone takes this circle for a moment. False when another Keystone has it. */
    public boolean joinArray(BlockPos keystone, long until, boolean busy) {
        if (!freeFor(keystone)) return false;
        arrayPos = keystone;
        arrayUntil = until;
        arrayBusy = busy;
        return true;
    }

    public boolean freeFor(BlockPos keystone) {
        return arrayPos == null || arrayPos.equals(keystone) || level == null || arrayUntil < level.getGameTime();
    }

    /** The circle is going away: its Keystone looks at the shape again this tick. */
    public void leaveArray() {
        if (level != null && arrayPos != null && level.isLoaded(arrayPos)
                && level.getBlockEntity(arrayPos) instanceof ArrayKeystoneBlockEntity keystone) keystone.circleLost(worldPosition);
    }

    /** Stride mode: each player who arrives on the pad sets it off once. Standing still never fires it again. */
    private void strideTick(ServerLevel sl) {
        if (spellId == null || !RAConfig.STRIDE_MODE.get()) return;
        List<ServerPlayer> here = onPadNow(sl);
        onPad.removeIf(id -> !stillOver(sl.getPlayerByUUID(id), here));
        if (here.isEmpty()) return;
        long now = sl.getGameTime();
        strideReady.values().removeIf(at -> at <= now);
        for (ServerPlayer player : here) {
            // Sneaking or flying over a pad skips it for the whole crossing. So does logging in on top of one.
            if (!onPad.add(player.getUUID()) || player.tickCount < 40 || !StrideCast.canStep(player)) continue;
            if (strideResting(player, now) || !DeviceAccess.mayUse(sl, getLockOwner(), player)) continue;
            strideFire(sl, player);
        }
    }

    /** Every spell waits its own Iron's Spells cooldown, with the data pack's multiplier for that spell. */
    private static long strideWait(AbstractSpell spell) {
        return Math.max(5, (long) (spell.getSpellCooldown() * RADataReload.getSpellBehavior(spell.getSpellResource()).cooldownMultiplier()));
    }

    /** A saved wait longer than the spell's present one comes from another world or an older config and does not count. */
    private boolean strideResting(ServerPlayer player, long now) {
        AbstractSpell spell = getActiveSpell();
        if (spell == null) return false;
        Long ready = strideReady.get(new StrideRest(player.getUUID(), spell.getSpellResource()));
        return ready != null && ready > now && ready - now <= strideWait(spell);
    }

    private List<ServerPlayer> onPadNow(ServerLevel sl) {
        boolean floor = getBlockState().getValue(SpellCircleNodeBlock.FACING) == Direction.UP;
        return sl.getEntitiesOfClass(ServerPlayer.class, StrideCast.pad(worldPosition, floor), ServerPlayer::isAlive);
    }

    /** Jumping on the spot, or coming straight back down from an Ascension pad, does not count as stepping off. */
    private boolean stillOver(@Nullable Player player, List<ServerPlayer> here) {
        if (player == null || !player.isAlive()) return false;
        return here.contains(player) || (player.getY() > worldPosition.getY()
                && Math.abs(player.getX() - worldPosition.getX() - 0.5) < 0.7 && Math.abs(player.getZ() - worldPosition.getZ() - 0.5) < 0.7);
    }

    /** Casts the pad's spell on this player, paid by the linked well. False when nothing happened. */
    public boolean strideFire(ServerLevel sl, ServerPlayer player) {
        AbstractSpell spell = getActiveSpell();
        if (!ArraySpells.stride(spell)) return false;
        RADataReload.SpellBehavior beh = RADataReload.getSpellBehavior(spell.getSpellResource());
        float cost = (float) (spell.getManaCost(spellLevel) * RAConfig.MANA_COST_MULTIPLIER.get() * beh.manaMultiplier());
        // Only the well pays for a pad. A game with the Arcane Wells group off has none, so the owner pays there.
        UUID payer = RAFeatures.ARCANE_WELLS.on() ? null : ownerUuid;
        ArrayMana.Payment paid = ArrayMana.pay(sl, worldPosition, resolveWell(sl), payer, cost);
        if (paid == null) {
            player.displayClientMessage(Component.translatable(
                    RAFeatures.ARCANE_WELLS.on() ? "message.runicarrays.stride_empty" : "message.runicarrays.stride_empty_owner"), true);
            return false;
        }
        boolean ok = false;
        try {
            ok = StrideCast.cast(sl, player, spell, spellLevel);
        } catch (RuntimeException | LinkageError error) {
            RunicArraysMod.LOGGER.warn("Stride cast failed for {}", spellId, error);
        }
        long wait = strideWait(spell);
        strideReady.put(new StrideRest(player.getUUID(), spell.getSpellResource()),
                sl.getGameTime() + (ok ? wait : Math.min(wait, STRIDE_RETRY_TICKS)));
        setChanged();
        if (!ok) {
            paid.refund();
            return false;
        }
        PacketDistributor.sendToPlayersTrackingChunk(sl, sl.getChunkAt(worldPosition).getPos(),
                new RANetwork.CastBloomPulse(worldPosition, RADataReload.getSchoolStyle(RADataReload.schoolOf(spell)).primaryColor()));
        triggerNext(sl, RAConfig.MAX_CHAIN_DEPTH.get());
        return true;
    }

    private void triggerNext(ServerLevel sl, int remainingDepth) {
        if (chainTargetPos != null && remainingDepth > 0 && sl.isLoaded(chainTargetPos)
                && sl.getBlockEntity(chainTargetPos) instanceof IChainTriggerable next) {
            next.triggerFromChain(remainingDepth, worldPosition);
        }
    }

    @Override
    public boolean triggerFromChain(int remainingDepth, @Nullable BlockPos sourcePos) {
        if (!(level instanceof ServerLevel sl) || remainingDepth <= 0 || cooldownTicks > 0 || hasPendingLinkMove()) return false;
        if (triggerMode == TriggerMode.STRIDE) return false;   // nobody on the pad to cast it
        if (arrayBusy && arrayPos != null && arrayUntil >= sl.getGameTime()) return false;
        AbstractSpell spell = getActiveSpell();
        if (ArraySpells.held(spell)) {
            if (heldCast.burning() || !ArrayMana.canPay(sl, worldPosition, resolveWell(sl), ownerUuid, HeldCast.stepCost(spell, spellLevel))) return false;
            burnUntil = sl.getGameTime() + 40;
            chainUntil = burnUntil;
            chainDepth = remainingDepth - 1;
            return true;
        }
        return castAlongNormal(sl, null, remainingDepth - 1);
    }

    public boolean castAlongNormal(ServerLevel sl, @Nullable LivingEntity triggerEntity, int remainingDepth) {
        if (hasPendingLinkMove()) return false;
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
        if (ArraySpells.aimsAtTrigger(spell)) {
            if (triggerEntity == null) triggerEntity = nearestProximityTarget(sl);
            if (triggerEntity != null) {
                origin = aimedOrigin(sl, origin, triggerEntity);
                if (origin == null) return false;
                dir = triggerEntity.getBoundingBox().getCenter().subtract(origin);
                Vec3 feet = ArraySight.underfoot(sl, spell, origin, dir, triggerEntity);
                if (feet != null) {
                    origin = feet;
                    dir = ArraySight.DOWN;
                }
            }
        }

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

        // Copy from a spellbook, like the pylon: the book stays in the hand, each click takes its next active spell
        if (held.getItem() instanceof SpellBook && ISpellContainer.isSpellContainer(held)) {
            List<SpellSlot> slots = ISpellContainer.get(held).getActiveSpells();
            if (!slots.isEmpty()) {
                SpellSlot slot = slots.get(bookSlotCursor % slots.size());
                bookSlotCursor = (bookSlotCursor + 1) % slots.size();
                if (!ArraySpells.circleTakes(slot.getSpell())) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
                    return true;
                }
                if (!storedScroll.isEmpty()) {
                    if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                    storedScroll = ItemStack.EMPTY;
                }
                selectCompatibleMode(slot.getSpell());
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
                if (!ArraySpells.circleTakes(data.getSpell())) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
                    return true;
                }
                if (!storedScroll.isEmpty()) {
                    if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
                }
                storedScroll = held.copyWithCount(1);
                if (!player.getAbilities().instabuild) held.shrink(1);
                selectCompatibleMode(data.getSpell());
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

    /** Stride works for the spells on its list. The other modes work for spells a block can cast by itself. */
    private static boolean modeFits(TriggerMode mode, @Nullable AbstractSpell spell) {
        if (spell == null || spell == SpellRegistry.none()) return mode != TriggerMode.STRIDE || RAConfig.STRIDE_MODE.get();
        return mode == TriggerMode.STRIDE ? RAConfig.STRIDE_MODE.get() && ArraySpells.stride(spell)
                : ArraySpells.accepts(spell, false) || ArraySpells.held(spell);
    }

    private void selectCompatibleMode(AbstractSpell spell) {
        if (!modeFits(triggerMode, spell)) setMode(triggerMode == TriggerMode.STRIDE ? TriggerMode.STEP : TriggerMode.STRIDE);
    }

    private void setMode(TriggerMode mode) {
        triggerMode = mode;
        onPad.clear();
    }

    public void cycleTriggerMode(Player player) {
        AbstractSpell spell = getActiveSpell();
        TriggerMode next = triggerMode.next();
        while (next != triggerMode && !modeFits(next, spell)) next = next.next();
        setMode(next);
        syncToClient();
        player.displayClientMessage(Component.translatable("message.runicarrays.trigger_mode", triggerMode.displayName()), true);
    }

    public void setSpellDirect(ResourceLocation id, int lvl) {
        this.spellId = id;
        this.spellLevel = Math.max(1, lvl);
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
        tag.putBoolean("Powered", lastRedstone);
        tag.putBoolean("PendingPulse", pendingPulse);
        if (!storedScroll.isEmpty()) tag.put("StoredScroll", storedScroll.save(registries));
        if (spellId != null) tag.putString("SpellId", spellId.toString());
        tag.putInt("SpellLevel", spellLevel);
        tag.putString("TriggerMode", triggerMode.name());
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        if (openToAll) tag.putBoolean("OpenToAll", true);
        if (linkedWellPos != null) tag.put("WellPos", NbtUtils.writeBlockPos(linkedWellPos));
        if (chainTargetPos != null) tag.put("ChainPos", NbtUtils.writeBlockPos(chainTargetPos));
        if (!strideReady.isEmpty()) {
            ListTag rests = new ListTag();
            strideReady.forEach((rest, until) -> {
                CompoundTag each = new CompoundTag();
                each.putUUID("Player", rest.player());
                each.putString("Spell", rest.spell().toString());
                each.putLong("Until", until);
                rests.add(each);
            });
            tag.put("StrideRests", rests);
        }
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
        openToAll = tag.getBoolean("OpenToAll");
        linkedWellPos = tag.contains("WellPos") ? NbtUtils.readBlockPos(tag, "WellPos").orElse(null) : null;
        chainTargetPos = tag.contains("ChainPos") ? NbtUtils.readBlockPos(tag, "ChainPos").orElse(null) : null;
        strideReady.clear();
        for (Tag each : tag.getList("StrideRests", Tag.TAG_COMPOUND)) {
            CompoundTag rest = (CompoundTag) each;
            ResourceLocation spell = ResourceLocation.tryParse(rest.getString("Spell"));
            if (spell != null && rest.hasUUID("Player")) strideReady.put(new StrideRest(rest.getUUID("Player"), spell), rest.getLong("Until"));
        }
        burning = tag.getBoolean("Burning");   // only in the client's copy, never in a save
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        tag.remove("StrideRests");   // only the server needs to know who waits
        tag.putBoolean("Burning", burning);
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
