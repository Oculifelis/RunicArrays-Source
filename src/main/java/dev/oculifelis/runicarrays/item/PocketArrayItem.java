package dev.oculifelis.runicarrays.item;

import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayDeque;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RADataComponents;
import dev.oculifelis.runicarrays.registry.RAItems;
import dev.oculifelis.runicarrays.registry.RATags;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import io.redspace.ironsspellbooks.setup.PacketDistributor;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerEvent;

import java.util.List;

public class PocketArrayItem extends Item {
    /** World time at which the player's next Pocket Array may be set down. */
    private static final String TAG_READY_AT = "runicarrays_pocket_ready_at";

    public PocketArrayItem(Properties props) { super(props); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        if (player == null) return InteractionResult.PASS;

        // Sneak-click a built Spell Pylon or Spell Circle to snapshot up to 3 linked spells
        if (player.isShiftKeyDown()) {
            BlockEntity be = level.getBlockEntity(clicked);
            if (be instanceof SpellPylonBlockEntity || be instanceof SpellCircleNodeBlockEntity) {
                if (!level.isClientSide) {
                    ListTag entries = new ListTag();
                    var pending = new ArrayDeque<BlockPos>();
                    var visited = new HashSet<BlockPos>();
                    pending.add(clicked);
                    while (!pending.isEmpty() && entries.size() < 3 && visited.size() < 64) {
                        BlockPos cursor = pending.removeFirst();
                        if (!visited.add(cursor) || !level.isLoaded(cursor)) continue;
                        BlockEntity node = level.getBlockEntity(cursor);
                        ResourceLocation spellId = null;
                        int spellLevel = 1;
                        BlockPos next = null;
                        if (node instanceof SpellPylonBlockEntity p) {
                            spellId = p.getImprintedSpellId();
                            spellLevel = p.getImprintedSpellLevel();
                            next = p.getChainTargetPos();
                        } else if (node instanceof SpellCircleNodeBlockEntity c) {
                            spellId = c.getSpellId();
                            spellLevel = c.getSpellLevel();
                            next = c.getChainTargetPos();
                        }
                        if (node instanceof ChainRelayBlockEntity relay) pending.addAll(relay.getTargets());
                        if (ArraySpells.pocket(spellId)) {
                            CompoundTag e = new CompoundTag();
                            e.putString("Spell", spellId.toString());
                            e.putInt("Level", spellLevel);
                            e.putInt("X", cursor.getX() - clicked.getX());
                            e.putInt("Y", cursor.getY() - clicked.getY());
                            e.putInt("Z", cursor.getZ() - clicked.getZ());
                            entries.add(e);
                        }
                        if (next != null) pending.add(next);
                    }
                    if (!entries.isEmpty()) {
                        CompoundTag bp = new CompoundTag();
                        bp.put("Entries", entries);
                        RADataComponents.POCKET_BLUEPRINT.set(stack, bp);
                        player.displayClientMessage(Component.translatable("message.runicarrays.pocket_saved", entries.size()), true);
                        level.playSound(null, clicked, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.7f, 1.4f);
                        return InteractionResult.SUCCESS;
                    }
                    player.displayClientMessage(Component.translatable("message.runicarrays.no_pocket_spells"), true);
                    return InteractionResult.FAIL;
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }

        // Deploy saved 3-circle array onto ground powered by player's own Iron's Mana bar
        CompoundTag bp = RADataComponents.POCKET_BLUEPRINT.get(stack);
        if (bp == null || !bp.contains("Entries", Tag.TAG_LIST)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.runicarrays.pocket_empty"), true);
            }
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            if (sp.getCooldowns().isOnCooldown(this)) return InteractionResult.FAIL;
            ListTag entries = bp.getList("Entries", Tag.TAG_COMPOUND);
            record Placement(BlockPos pos, ResourceLocation id, int spellLevel) {}
            List<Placement> plan = new ArrayList<>();
            BlockPos base = clicked.relative(ctx.getClickedFace());
            var positions = new HashSet<BlockPos>();
            float totalManaCost = 0f;
            for (int i = 0; i < Math.min(3, entries.size()); i++) {
                CompoundTag e = entries.getCompound(i);
                ResourceLocation id = ResourceLocation.tryParse(e.getString("Spell"));
                if (!ArraySpells.pocket(id)) continue;
                AbstractSpell spell = SpellRegistry.getSpell(id);
                int spellLevel = Mth.clamp(e.getInt("Level"), 1, Math.max(1, spell.getMaxLevel()));
                int legacyOffset = i == 1 ? 2 : i == 2 ? -2 : 0;
                BlockPos pos = base.offset(e.contains("X") ? e.getInt("X") : legacyOffset, e.getInt("Y"), e.getInt("Z"));
                if (!positions.add(pos) || !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !level.isLoaded(pos) || !makesRoom(level.getBlockState(pos))
                        || !level.mayInteract(sp, pos) || !sp.mayUseItemAt(pos, ctx.getClickedFace(), stack)) {
                    sp.displayClientMessage(Component.translatable("message.runicarrays.pocket_blocked"), true);
                    return InteractionResult.FAIL;
                }
                plan.add(new Placement(pos, id, spellLevel));
                totalManaCost += spell.getManaCost(spellLevel) * 1.5f * Math.max(0f, RADataReload.getSpellBehavior(id).manaMultiplier());
            }
            if (plan.isEmpty()) {
                sp.displayClientMessage(Component.translatable("message.runicarrays.no_pocket_spells"), true);
                return InteractionResult.FAIL;
            }
            MagicData magicData = MagicData.getPlayerMagicData(sp);
            if (!sp.getAbilities().instabuild && magicData.getMana() < totalManaCost) {
                sp.displayClientMessage(Component.translatable("message.runicarrays.pocket_no_mana", (int) Math.ceil(totalManaCost)), true);
                return InteractionResult.FAIL;
            }
            List<BlockPos> placed = new ArrayList<>();
            Map<BlockPos, BlockState> broken = new LinkedHashMap<>();
            for (Placement part : plan) {
                BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, part.pos());
                BlockState there = level.getBlockState(part.pos());
                BlockPos half = otherHalf(level, part.pos(), there);
                // The other half of a tall plant would pop off as an item, so it is not told and goes right after the marker stands.
                boolean created = makesRoom(there) && level.setBlock(part.pos(), RABlocks.POCKET_ARRAY_MARKER.get().defaultBlockState(),
                        half == null ? Block.UPDATE_ALL : Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE);
                if (created) {
                    placed.add(part.pos());
                    if (!there.isAir()) broken.put(part.pos(), there);
                    if (half != null) {
                        broken.put(half, level.getBlockState(half));
                        level.setBlock(half, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
                // The game asks protection mods about the first marker only, and the others can stand in somebody's claim.
                boolean refused = created && placed.size() > 1 && ForgeEventFactory.onBlockPlace(sp, before, ctx.getClickedFace());
                if (!created || refused || !(level.getBlockEntity(part.pos()) instanceof PocketArrayMarkerBlockEntity marker)) {
                    for (BlockPos pos : placed) {
                        if (level.getBlockState(pos).is(RABlocks.POCKET_ARRAY_MARKER.get())) level.removeBlock(pos, false);
                    }
                    broken.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL));
                    if (refused) sp.displayClientMessage(Component.translatable("message.runicarrays.pocket_blocked"), true);
                    return InteractionResult.FAIL;
                }
                marker.configure(part.id(), part.spellLevel(), sp.getUUID(), placed.size() * 10);
            }
            float charged = sp.getAbilities().instabuild ? 0f : totalManaCost;
            if (charged > 0f) {
                magicData.setMana(magicData.getMana() - charged);
                PacketDistributor.sendToPlayer(sp, new SyncManaPacket(magicData));
            }
            broken.forEach((pos, state) -> level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state)));
            startCooldown(sp);
            refundIfUndone(sp, placed, charged);
            level.playSound(null, base, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8f, 1.4f);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Air, or a plant or thin snow that a marker breaks for good. Snow of two layers and more stays in the way. */
    private static boolean makesRoom(BlockState state) {
        return state.isAir() || (state.is(RATags.POCKET_ARRAY_BREAKS)
                && !(state.hasProperty(SnowLayerBlock.LAYERS) && state.getValue(SnowLayerBlock.LAYERS) > 1));
    }

    /** Where the other half of a two-block plant stands, null for everything else. */
    @Nullable
    private static BlockPos otherHalf(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof DoublePlantBlock)) return null;
        BlockPos other = state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        return level.getBlockState(other).is(state.getBlock()) ? other : null;
    }

    /** Starts the wait and keeps its end in the player's saved data: the game itself forgets item cooldowns on a relog. */
    private void startCooldown(ServerPlayer sp) {
        int ticks = RAConfig.POCKET_ARRAY_COOLDOWN_TICKS.get();
        sp.getCooldowns().addCooldown(this, ticks);
        saved(sp).putLong(TAG_READY_AT, worldTime(sp) + ticks);
    }

    /** Ticks of the saved wait still left, never more than the config's wait; 0 when it is over. */
    public static int cooldownLeft(ServerPlayer sp) {
        long left = saved(sp).getLong(TAG_READY_AT) - worldTime(sp);
        return (int) Math.max(0, Math.min(left, RAConfig.POCKET_ARRAY_COOLDOWN_TICKS.get()));
    }

    /** Login, respawn and dimension change: puts the rest of the wait back, on the server and on the player's screen. */
    public static void restoreCooldown(PlayerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        int left = cooldownLeft(sp);
        if (left > 0) sp.getCooldowns().addCooldown(RAItems.POCKET_ARRAY.get(), left);
        else saved(sp).remove(TAG_READY_AT);
    }

    private static long worldTime(ServerPlayer sp) {
        return sp.server.overworld().getGameTime();
    }

    /** The part of the player's saved data that also outlives death. */
    private static CompoundTag saved(ServerPlayer sp) {
        CompoundTag data = sp.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    /**
     * A protection mod can cancel the placement after this method returns; Forge then puts the old blocks back.
     * Once the server gets to its queued tasks, a deployment with none of its markers left gets its mana and
     * cooldown back.
     */
    private void refundIfUndone(ServerPlayer sp, List<BlockPos> placed, float charged) {
        ServerLevel sl = sp.serverLevel();
        MinecraftServer server = sl.getServer();
        List<BlockPos> spots = List.copyOf(placed);
        server.tell(new TickTask(server.getTickCount(), () -> {
            for (BlockPos pos : spots) {
                if (sl.getBlockEntity(pos) instanceof PocketArrayMarkerBlockEntity) return;
            }
            sp.getCooldowns().removeCooldown(this);
            saved(sp).remove(TAG_READY_AT);
            if (charged > 0f && !sp.isRemoved()) {
                MagicData data = MagicData.getPlayerMagicData(sp);
                data.setMana(data.getMana() + charged);
                PacketDistributor.sendToPlayer(sp, new SyncManaPacket(data));
            }
        }));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level ctx, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag bp = RADataComponents.POCKET_BLUEPRINT.get(stack);
        int n = bp != null && bp.contains("Entries", Tag.TAG_LIST) ? bp.getList("Entries", Tag.TAG_COMPOUND).size() : 0;
        tooltip.add(Component.translatable("tooltip.runicarrays.pocket_array", n));
    }
}
