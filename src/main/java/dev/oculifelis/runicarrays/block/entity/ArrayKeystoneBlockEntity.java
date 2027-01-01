package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.data.GrandShape;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RAItems;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import io.redspace.ironsspellbooks.item.SpellBook;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The middle of a Grand Array. It watches the circles around it, takes mana from the player standing on it, their
 * friends on the outer circles and its well while the player holds the button, then casts its spell many times where
 * they look. The client only says "holding" or "let go"; everything else is decided here.
 */
public class ArrayKeystoneBlockEntity extends LinkedArrayBlockEntity {
    /** Ticks without word from the holder before the charge stops. The client repeats itself every 5. */
    private static final int HOLD_GRACE = 15;
    /** Ticks an unfinished charge waits for someone to go on with it. */
    private static final int KEEP_CHARGE = 200;
    private static final int STEP = 10;
    /** Longest wait a data pack can ask for, one real day. */
    private static final int MAX_REST = 1728000;
    /** Game time when a player may fire again. Kept in the part of their data that outlives a relog and a death. */
    private static final String REST = "runicarrays_array_rest";

    private ItemStack storedScroll = ItemStack.EMPTY;
    @Nullable
    private ResourceLocation spellId;
    private int spellLevel = 1;
    private int bookSlotCursor = 0;
    @Nullable
    private UUID ownerUuid;
    /** Set when a player claims a Keystone that had no saved owner: they are remembered for mana, but it stays open. */
    private boolean openToAll;
    @Nullable
    private BlockPos linkedWellPos;
    private int cooldownTicks = 0;

    @Nullable
    private ResourceLocation shapeId;
    private List<BlockPos> corners = List.of();
    private boolean lookAgain = true;

    /** 0 to 1. A charge is never saved: a restart ends it. */
    private float charge = 0f;
    @Nullable
    private UUID holder;
    private long heardAt = -1000;
    private int chargeAge = 0;
    /** What each player and the well put into this charge, to give back when not one cast works. */
    private final Map<UUID, Float> paidBy = new HashMap<>();
    private float paidByWell = 0f;

    /** Firing: where it goes (null while not firing), for whom, how many casts, how many done and how many worked. */
    @Nullable
    private Vec3 spot;
    @Nullable
    private UUID caster;
    private int casts = 0;
    private int castsDone = 0;
    private int castsWorked = 0;
    private int fireAge = 0;

    private boolean clientFiring;
    @Nullable private Display clientDisplay;

    public ArrayKeystoneBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.ARRAY_KEYSTONE.get(), pos, state);
    }

    // ---- ticking

    public static void serverTick(Level level, BlockPos pos, BlockState state, ArrayKeystoneBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !be.resolveCopiedLinks(sl)) return;
        long now = sl.getGameTime();
        if (be.cooldownTicks > 0 && --be.cooldownTicks % 20 == 0) be.setChanged();
        if (be.busy() && !be.cornersStand(sl)) be.breakOff(sl);
        if (!be.busy() && (be.lookAgain || (now + pos.asLong()) % 10 == 0)) be.findShape(sl);
        for (BlockPos p : be.corners) {
            if (sl.isLoaded(p) && sl.getBlockEntity(p) instanceof SpellCircleNodeBlockEntity circle) circle.joinArray(pos, now + 12, be.busy());
        }
        if (be.isFiring()) be.fireTick(sl);
        else if (be.busy()) be.chargeTick(sl, now);
    }

    public boolean isFiring() { return spot != null; }
    private boolean busy() { return isFiring() || holder != null || charge > 0; }

    /** Every loaded circle on this level, face up, near enough and not part of another array. Then the biggest shape they make. */
    private void findShape(ServerLevel sl) {
        lookAgain = false;
        GrandShape found = null;
        List<BlockPos> circles = List.of();
        List<GrandShape> shapes = RADataReload.grandShapes();
        double reach = shapes.stream().mapToDouble(s -> s.maxRadius() + s.tolerance()).max().orElse(0);
        List<BlockPos> near = reach > 0 ? circlesNear(sl, reach) : List.of();
        for (GrandShape s : shapes) {
            List<BlockPos> fit = ArrayShape.find(worldPosition, near, s.circles(), s.minRadius(), s.maxRadius(), s.tolerance());
            if (fit != null) {
                found = s;
                circles = fit;
                break;
            }
        }
        ResourceLocation id = found == null ? null : found.id();
        if (Objects.equals(id, shapeId) && circles.equals(corners)) return;
        boolean opened = id != null && !id.equals(shapeId);
        shapeId = id;
        corners = List.copyOf(circles);
        if (opened) sl.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.5f);
        syncToClient();
    }

    private List<BlockPos> circlesNear(ServerLevel sl, double reach) {
        List<BlockPos> out = new ArrayList<>();
        int r = (int) Math.ceil(reach);
        for (int cx = (worldPosition.getX() - r) >> 4; cx <= (worldPosition.getX() + r) >> 4; cx++) {
            for (int cz = (worldPosition.getZ() - r) >> 4; cz <= (worldPosition.getZ() + r) >> 4; cz++) {
                LevelChunk chunk = sl.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos p = be.getBlockPos();
                    if (p.getY() != worldPosition.getY() || p.distSqr(worldPosition) > reach * reach) continue;
                    if (be instanceof SpellCircleNodeBlockEntity circle && faceUp(be) && circle.freeFor(worldPosition)) out.add(p);
                }
            }
        }
        out.sort(BlockPos::compareTo);   // the same circles always give the same shape
        return out;
    }

    private static boolean faceUp(BlockEntity circle) {
        BlockState s = circle.getBlockState();
        return s.hasProperty(SpellCircleNodeBlock.FACING) && s.getValue(SpellCircleNodeBlock.FACING) == Direction.UP;
    }

    private boolean cornersStand(ServerLevel sl) {
        if (corners.isEmpty() || shape() == null) return false;
        for (BlockPos p : corners) {
            if (!sl.isLoaded(p) || !(sl.getBlockEntity(p) instanceof SpellCircleNodeBlockEntity circle) || !faceUp(circle)) return false;
        }
        return true;
    }

    /** A circle of this array is being broken. */
    void circleLost(BlockPos circle) {
        if (!corners.contains(circle) || !(level instanceof ServerLevel sl)) return;
        corners = List.of();
        shapeId = null;
        breakOff(sl);
    }

    /** Stops charging or firing at once. The mana that went in is gone. */
    private void breakOff(ServerLevel sl) {
        if (busy()) sl.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.8f, 1.3f);
        clearCharge();
        lookAgain = true;
        syncToClient();
    }

    private void clearCharge() {
        charge = 0f;
        holder = null;
        chargeAge = 0;
        paidBy.clear();
        paidByWell = 0f;
        spot = null;
        caster = null;
    }

    // ---- charging

    /** The space a player stands in to use the Keystone, or a friend in to pour mana into a circle. */
    public static AABB standing(BlockPos pos) {
        return new AABB(pos.getX() + 0.05, pos.getY() + 0.6, pos.getZ() + 0.05, pos.getX() + 0.95, pos.getY() + 1.3, pos.getZ() + 0.95);
    }

    /** The holder's client says the button is down. Every rule is checked here, the message itself proves nothing. */
    public void hold(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl) || hasPendingLinkMove() || player.level() != sl || !player.isAlive() || player.isSpectator()
                || player.isShiftKeyDown() || !player.getBoundingBox().intersects(standing(worldPosition)) || isFiring()) return;
        if (holder != null && !holder.equals(player.getUUID()) && sl.getGameTime() - heardAt <= HOLD_GRACE) return;   // someone else is on it
        Component no = refusal(player);
        if (no != null) {
            player.displayClientMessage(no, true);
            return;
        }
        if (!player.getUUID().equals(holder) && !mayClick(sl, player)) {
            player.displayClientMessage(Component.translatable("message.runicarrays.array_protected"), true);
            return;
        }
        if (holder == null) sl.playSound(null, worldPosition, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.9f, 1.4f);
        holder = player.getUUID();
        heardAt = sl.getGameTime();
    }

    /** Holding is a click on the Keystone. It comes as our own message, so spawn protection and claim mods are asked here. */
    private boolean mayClick(ServerLevel sl, ServerPlayer player) {
        if (!sl.mayInteract(player, worldPosition)) return false;
        var click = CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, worldPosition,
                new BlockHitResult(Vec3.atCenterOf(worldPosition).add(0, 0.25, 0), Direction.UP, worldPosition, false));
        return !click.isCanceled() && !click.getUseBlock().isFalse();
    }

    /**
     * Whether this player may act where a cast comes down. Claim mods know no "may I cast here", so they are asked the
     * question they all answer: may this player place a block there. Nothing is placed.
     */
    public static boolean mayStrike(ServerLevel sl, ServerPlayer player, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return sl.mayInteract(player, pos) && !EventHooks.onBlockPlace(player, BlockSnapshot.create(sl.dimension(), sl, pos), Direction.UP);
    }

    /** Ticks this player still has to wait after their last volley, on any Keystone. */
    public static int restLeft(ServerPlayer player) {
        long left = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(REST) - player.level().getGameTime();
        return left > 0 && left <= MAX_REST ? (int) left : 0;
    }

    private static void rest(ServerPlayer player, int ticks) {
        CompoundTag kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (ticks > 0) kept.putLong(REST, player.level().getGameTime() + ticks);
        else kept.remove(REST);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        if (ticks > 0) player.getCooldowns().addCooldown(RAItems.ARRAY_KEYSTONE.get(), ticks);
        else player.getCooldowns().removeCooldown(RAItems.ARRAY_KEYSTONE.get());
    }

    public void release(ServerPlayer player) {
        if (level != null && player.getUUID().equals(holder)) heardAt = level.getGameTime() - HOLD_GRACE - 1;
    }

    /** Why this player cannot charge the array now, or null. */
    @Nullable
    private Component refusal(ServerPlayer player) {
        if (!DeviceAccess.mayUse(level, getLockOwner(), player)) return Component.translatable("message.runicarrays.not_owner");
        if (corners.isEmpty() || shape() == null) return Component.translatable("message.runicarrays.array_no_shape");
        if (!ArraySpells.canLoad(getActiveSpell())) return Component.translatable("message.runicarrays.array_no_spell");
        if (cooldownTicks > 0) return Component.translatable("message.runicarrays.array_cooldown", (cooldownTicks + 19) / 20);
        int wait = restLeft(player);
        if (wait > 0 && !player.getCooldowns().isOnCooldown(RAItems.ARRAY_KEYSTONE.get())) {
            player.getCooldowns().addCooldown(RAItems.ARRAY_KEYSTONE.get(), wait);   // the item forgets it on a relog
        }
        if (wait > 0) return Component.translatable("message.runicarrays.array_player_cooldown");
        return null;
    }

    private void chargeTick(ServerLevel sl, long now) {
        GrandShape shape = shape();
        AbstractSpell spell = getActiveSpell();
        if (shape == null || !ArraySpells.canLoad(spell)) {
            breakOff(sl);
            return;
        }
        ServerPlayer player = holder != null && sl.getPlayerByUUID(holder) instanceof ServerPlayer p ? p : null;
        boolean holding = player != null && now - heardAt <= HOLD_GRACE && player.isAlive() && !player.isSpectator()
                && player.getBoundingBox().intersects(standing(worldPosition));
        if (!holding) {
            holder = null;
            if (charge <= 0 || now - heardAt > KEEP_CHARGE) breakOff(sl);
            return;
        }
        chargeAge++;
        if (charge < 1f) {
            if (chargeAge % STEP == 0) pour(sl, shape, spell, player);
            return;
        }
        if (chargeAge % 5 != 0) return;
        Vec3 at = GrandStrike.aim(sl, worldPosition, player);
        if (at != null && !mayStrike(sl, player, at)) {
            if (chargeAge % 20 == 0) player.displayClientMessage(Component.translatable("message.runicarrays.array_protected"), true);
        } else if (at != null && restLeft(player) == 0) {   // a second Keystone charged beside this one may have fired first
            fire(sl, shape, spell, player, at);
        } else if (chargeAge % 20 == 0) {
            player.displayClientMessage(Component.translatable("message.runicarrays.array_no_target", RAConfig.GRAND_ARRAY_RANGE.get()), true);
        }
    }

    /** The whole price of one firing. */
    public float price(GrandShape shape, AbstractSpell spell) {
        return (float) (spell.getManaCost(spellLevel) * shape.manaMultiplier() * RAConfig.MANA_COST_MULTIPLIER.get()
                * RADataReload.getSpellBehavior(spell.getSpellResource()).manaMultiplier());
    }

    /** Players sneaking on the outer circles, the way a well is fed. Nobody pays by only standing there. */
    private List<ServerPlayer> pouring(ServerLevel sl, ServerPlayer player) {
        List<ServerPlayer> out = new ArrayList<>();
        for (BlockPos p : corners) {
            for (ServerPlayer f : sl.getEntitiesOfClass(ServerPlayer.class, standing(p), f -> f.isAlive() && !f.isSpectator() && f.isShiftKeyDown())) {
                if (f != player && !out.contains(f)) out.add(f);
            }
        }
        return out;
    }

    /**
     * Half a second of charging. The mana due is shared out between the friends pouring in and the player on the
     * Keystone, whose share comes from the linked well first. The charge grows by what was really paid, so with little
     * mana it only takes longer.
     */
    private void pour(ServerLevel sl, GrandShape shape, AbstractSpell spell, ServerPlayer player) {
        List<ServerPlayer> with = pouring(sl, player);
        float speed = Math.min(3f, 1f + 0.5f * with.size());
        float part = Math.min(1f - charge, speed * STEP / shape.chargeTicks());
        float price = price(shape, spell);
        float grown = part;
        if (price > 0.01f && !player.getAbilities().instabuild) {
            float due = price * part, share = due / (with.size() + 1), paid = 0f;
            for (ServerPlayer f : with) paid += take(f, share);
            ArcaneWellBlockEntity well = resolveWell(sl);
            float drawn = well == null ? 0f : Math.min(due - paid, well.getStoredMana());
            if (drawn > 0f && well.consumeMana(drawn)) {
                paidByWell += drawn;
                paid += drawn;
            }
            if (due - paid > 0.001f) paid += take(player, due - paid);
            if (paid < due - 0.01f) grown = part * paid / due;
        }
        charge = charge + grown > 0.9995f ? 1f : charge + grown;
        int percent = (int) (charge * 100);
        for (ServerPlayer f : with) f.displayClientMessage(Component.translatable("message.runicarrays.array_pouring", percent), true);
        player.displayClientMessage(charge >= 1f ? Component.translatable("message.runicarrays.array_ready")
                : Component.translatable(grown <= 0f ? "message.runicarrays.array_dry" : "message.runicarrays.array_charging", percent), true);
        sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 0.6f + charge * 1.2f);
        syncToClient();
    }

    private float take(ServerPlayer from, float amount) {
        MagicData data = MagicData.getPlayerMagicData(from);
        float drawn = Math.min(amount, Math.max(0f, data.getMana()));
        if (drawn <= 0f) return 0f;
        give(from, -drawn);
        paidBy.merge(from.getUUID(), drawn, Float::sum);
        return drawn;
    }

    private static void give(ServerPlayer to, float mana) {
        MagicData data = MagicData.getPlayerMagicData(to);
        data.setMana(data.getMana() + mana);
        PacketDistributor.sendToPlayer(to, new SyncManaPacket(data));
    }

    // ---- firing

    private void fire(ServerLevel sl, GrandShape shape, AbstractSpell spell, ServerPlayer player, Vec3 at) {
        spot = at;
        caster = player.getUUID();
        casts = Math.min(shape.casts(), RAConfig.GRAND_ARRAY_MAX_CASTS.get());
        castsDone = 0;
        castsWorked = 0;
        fireAge = 0;
        holder = null;
        charge = 0f;
        double slower = RADataReload.getSpellBehavior(spell.getSpellResource()).cooldownMultiplier();
        cooldownTicks = (int) Math.min(MAX_REST, Math.max(shape.cooldownTicks() * slower, spell.getSpellCooldown()));
        // Also on the player: picking the Keystone up and setting it down again, or walking to a second one, does not skip the wait
        rest(player, cooldownTicks);
        sl.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.2f, 0.8f);
        syncToClient();
    }

    private void fireTick(ServerLevel sl) {
        GrandShape shape = shape();
        AbstractSpell spell = getActiveSpell();
        if (shape == null || caster == null || !ArraySpells.canLoad(spell)) {
            breakOff(sl);
            return;
        }
        Vec3 middle = Vec3.atCenterOf(worldPosition);
        ServerPlayer by = sl.getPlayerByUUID(caster) instanceof ServerPlayer p ? p : null;
        boolean onePerTick = shape.fireTicks() >= casts;
        while (castsDone < casts && (long) fireAge * casts >= (long) castsDone * shape.fireTicks()) {
            Vec3 at = GrandStrike.landing(sl, shape, middle, spot, castsDone, casts);
            // The aimed spot was allowed when it fired. A cast beside it has to be allowed too, or it goes to the spot
            if (!at.equals(spot) && (by == null || !mayStrike(sl, by, at))) at = spot;
            castsDone++;
            if (GrandStrike.cast(sl, shape, middle, at, spell, spellLevel, caster)) castsWorked++;
            if (onePerTick) break;
        }
        fireAge++;
        if (castsDone < casts) return;
        if (castsWorked == 0) giveBack(sl);
        clearCharge();
        syncToClient();
    }

    /** Not one cast worked (nobody to heal, no room in a cave): everyone gets their mana back and the wait is short. */
    private void giveBack(ServerLevel sl) {
        ArcaneWellBlockEntity well = resolveWell(sl);
        if (well != null) well.refundMana(paidByWell);
        var players = sl.getServer().getPlayerList();
        paidBy.forEach((id, mana) -> {
            ServerPlayer p = players.getPlayer(id);
            if (p != null) give(p, mana);
        });
        cooldownTicks = 100;
        ServerPlayer p = caster == null ? null : players.getPlayer(caster);
        if (p == null) return;
        rest(p, 0);
        p.displayClientMessage(Component.translatable("message.runicarrays.array_failed"), true);
    }

    @Nullable
    private ArcaneWellBlockEntity resolveWell(ServerLevel sl) {
        int range = RAConfig.WELL_LINK_RANGE.get();
        return linkedWellPos != null && linkedWellPos.distSqr(worldPosition) <= (double) range * range && sl.isLoaded(linkedWellPos)
                && sl.getBlockEntity(linkedWellPos) instanceof ArcaneWellBlockEntity well ? well : null;
    }

    // ---- clicks

    /** Scroll or spellbook in, sneak with an empty hand to take it out, a plain click tells how the array stands. */
    public boolean handleInteract(Player player, ItemStack held, boolean sneaking) {
        if (level == null || (!held.isEmpty() && !ArraySpells.actsOnCaster(held, sneaking))) return false;
        if (level.isClientSide) return true;
        if (held.isEmpty() && !sneaking) {
            GrandShape shape = shape();
            player.displayClientMessage(shape == null || corners.isEmpty() ? Component.translatable("message.runicarrays.array_no_shape")
                    : Component.translatable("message.runicarrays.array_shape", shape.displayName()), true);
            return true;
        }
        if (!DeviceAccess.mayChange(level, getLockOwner(), player) || busy()) return true;   // while busy, the spell is on its way
        if (held.isEmpty()) {
            claim(player);
            returnScroll(player);
            spellId = null;
            spellLevel = 1;
            syncToClient();
            return true;
        }
        AbstractSpell spell;
        int lvl;
        boolean book = held.getItem() instanceof SpellBook;
        if (book) {
            List<SpellSlot> slots = ISpellContainer.get(held).getActiveSpells();
            if (slots.isEmpty()) return true;
            SpellSlot slot = slots.get(bookSlotCursor % slots.size());
            bookSlotCursor = (bookSlotCursor + 1) % slots.size();
            spell = slot.getSpell();
            lvl = slot.getLevel();
        } else {
            SpellData data = ISpellContainer.get(held).getSpellAtIndex(0);
            if (data == null || data == SpellData.EMPTY || data.getSpell() == SpellRegistry.none()) return true;
            spell = data.getSpell();
            lvl = data.getLevel();
        }
        if (!ArraySpells.canLoad(spell)) {
            player.displayClientMessage(Component.translatable("message.runicarrays.unsupported"), true);
            return true;
        }
        claim(player);
        returnScroll(player);
        if (!book) {
            storedScroll = held.copyWithCount(1);
            if (!player.getAbilities().instabuild) held.shrink(1);
        }
        spellId = spell.getSpellResource();
        spellLevel = Math.max(1, lvl);
        syncToClient();
        level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.7f, 1.2f);
        player.displayClientMessage(Component.translatable("message.runicarrays.imprinted", spell.getDisplayName(player), spellLevel), true);
        return true;
    }

    private void claim(Player player) {
        if (ownerUuid == null) { ownerUuid = player.getUUID(); openToAll = true; setChanged(); }
    }

    private void returnScroll(Player player) {
        if (storedScroll.isEmpty()) return;
        if (!player.getInventory().add(storedScroll.copy())) player.drop(storedScroll.copy(), false);
        storedScroll = ItemStack.EMPTY;
    }

    // ---- state others read

    @Nullable public GrandShape shape() { return RADataReload.grandShape(shapeId); }
    @Nullable public ResourceLocation getShapeId() { return shapeId; }
    public List<BlockPos> getCorners() { return corners; }
    public float getCharge() { return charge; }
    public int getCooldownTicks() { return cooldownTicks; }
    public ItemStack getStoredScroll() { return storedScroll; }
    @Nullable public ResourceLocation getSpellId() { return spellId; }
    /** The owner the access setting guards. A block with no saved owner stays open after a player claims it. */
    @Nullable public UUID getLockOwner() { return openToAll ? null : ownerUuid; }
    @Nullable public UUID getOwnerUuid() { return ownerUuid; }
    public void setOwnerUuid(@Nullable UUID uuid) { ownerUuid = uuid; setChanged(); }
    @Nullable public BlockPos getLinkedWellPos() { return linkedWellPos; }
    public void setLinkedWellPos(@Nullable BlockPos pos) { linkedWellPos = pos; syncToClient(); }

    public void setSpellDirect(ResourceLocation id, int lvl) {
        spellId = id;
        spellLevel = Math.max(1, lvl);
        syncToClient();
    }

    @Nullable
    public AbstractSpell getActiveSpell() { return spellId != null ? SpellRegistry.getSpell(spellId) : null; }

    /** Client: a held button charges this array instead of using the item in hand. */
    public boolean clientReady() { return !corners.isEmpty() && spellId != null; }

    /** Client: what the light above the Keystone shows, carried on frame by frame between the server's half-second updates. */
    public Display clientDisplay(double time) {
        if (clientDisplay == null) clientDisplay = new Display(time, clientFiring);
        clientDisplay.advance(time, charge, clientFiring);
        return clientDisplay;
    }

    /** Client-side motion of the rings. All of it follows the charge and the firing state; nothing here feeds back. */
    public static final class Display {
        private static final float OPEN_TICKS = 50, CLOSE_TICKS = 22;
        private static final double FLASH_RISE = 3, FLASH_FADE = 18;
        private double last, spin, fired = -1;
        private float charge, open;
        private boolean firing;

        private Display(double time, boolean firing) {
            last = spin = time;
            this.firing = firing;   // an array that was already firing when it came into view does not flash
        }

        private void advance(double time, float target, boolean nowFiring) {
            double passed = Math.min(20, Math.max(0, time - last));
            last = time;
            if (nowFiring && !firing) fired = time;
            firing = nowFiring;
            charge += ((firing ? 1f : target) - charge) * (float) (1 - Math.exp(-passed * 0.12));
            boolean up = firing || target > 0;
            open = Math.clamp(open + (float) passed / (up ? OPEN_TICKS : -CLOSE_TICKS), 0f, 1f);
            spin += passed * (1 + 2.2 * charge);
        }

        /** How far the charge has come, 0 to 1. */
        public float charge() { return charge; }

        /** How far the rings have risen, 0 to 1. */
        public float open() { return open; }

        /** Ticks that run faster while the array charges. */
        public double spin() { return spin; }

        /** The burst as the spell goes off, 0 to 1. */
        public float flash() {
            double age = last - fired;
            if (fired < 0 || age < 0 || age > FLASH_RISE + FLASH_FADE) return 0f;
            return (float) (age < FLASH_RISE ? age / FLASH_RISE : 1 - (age - FLASH_RISE) / FLASH_FADE);
        }
    }

    @Override
    protected boolean remapLinks(MovedLinks links) {
        BlockPos well = links.target(linkedWellPos, ArcaneWellBlockEntity.class);
        if (links.waiting()) return false;
        linkedWellPos = well;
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
        if (spellId != null) tag.putString("SpellId", spellId.toString());
        tag.putInt("SpellLevel", spellLevel);
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        if (openToAll) tag.putBoolean("OpenToAll", true);
        if (linkedWellPos != null) tag.put("WellPos", NbtUtils.writeBlockPos(linkedWellPos));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cooldownTicks = Math.max(0, tag.getInt("Cooldown"));
        storedScroll = tag.contains("StoredScroll") ? ItemStack.parseOptional(registries, tag.getCompound("StoredScroll")) : ItemStack.EMPTY;
        spellId = tag.contains("SpellId") ? ResourceLocation.tryParse(tag.getString("SpellId")) : null;
        spellLevel = Math.max(1, tag.getInt("SpellLevel"));
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        openToAll = tag.getBoolean("OpenToAll");
        linkedWellPos = tag.contains("WellPos") ? NbtUtils.readBlockPos(tag, "WellPos").orElse(null) : null;
        if (!tag.contains("Corners")) return;   // the rest is only in the client's copy
        List<BlockPos> list = new ArrayList<>();
        for (long p : tag.getLongArray("Corners")) list.add(BlockPos.of(p));
        corners = List.copyOf(list);
        charge = tag.getFloat("Charge");
        clientFiring = tag.getBoolean("Firing");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        tag.putLongArray("Corners", corners.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putFloat("Charge", charge);
        tag.putBoolean("Firing", isFiring());
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
