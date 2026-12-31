package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.network.RANetwork;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public class ChainRelayBlockEntity extends LinkedArrayBlockEntity implements IChainTriggerable {
    private static final int[] DELAY_STEPS = {5, 10, 20, 40}; // 0.25s, 0.5s, 1.0s, 2.0s

    private record PendingDispatch(long fireTick, int remainingDepth) {}
    public record ClientPulse(BlockPos targetPos, long startTick, int durationTicks, int color) {}

    @Nullable private BlockPos linkedWellPos;
    @Nullable private UUID ownerUuid;

    @Nullable public UUID getOwnerUuid() { return ownerUuid; }
    public void setOwnerUuid(@Nullable UUID uuid) { ownerUuid = uuid; setChanged(); }

    public void setLinkedWellPos(@Nullable BlockPos pos) { linkedWellPos = pos; syncToClient(); }
    @Nullable public BlockPos getLinkedWellPos() { return linkedWellPos; }

    private int delayIndex = 1; // default 0.5s
    private final List<BlockPos> targets = new ArrayList<>();
    private final List<PendingDispatch> queue = new ArrayList<>();
    private final Deque<ClientPulse> clientPulses = new ArrayDeque<>();

    public ChainRelayBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.CHAIN_RELAY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ChainRelayBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !be.resolveCopiedLinks(sl)) return;
        if (sl.getGameTime() % 40 == Math.floorMod(pos.asLong(), 40)) be.pruneTargets(sl);
        if (be.queue.isEmpty()) return;
        long now = sl.getGameTime();
        Iterator<PendingDispatch> it = new ArrayList<>(be.queue).iterator();
        while (it.hasNext()) {
            PendingDispatch item = it.next();
            if (now >= item.fireTick()) {
                be.queue.remove(item);
                be.setChanged();
                // A copy: a receiver can loop back into this relay, which may prune its list.
                for (BlockPos tPos : List.copyOf(be.targets)) {
                    if (sl.isLoaded(tPos) && sl.getBlockEntity(tPos) instanceof IChainTriggerable next) {
                        next.triggerFromChain(item.remainingDepth(), pos);
                    }
                }
            }
        }
    }

    @Override
    public boolean triggerFromChain(int remainingDepth, @Nullable BlockPos sourcePos) {
        // The relay spends one hop, so its recipients need at least one hop left.
        if (!(level instanceof ServerLevel sl) || remainingDepth <= 1 || hasPendingLinkMove()) return false;
        pruneTargets(sl);
        if (targets.isEmpty()) return false;
        if (queue.size() >= 8) return false;
        if (linkedWellPos == null || !sl.isLoaded(linkedWellPos)
                || !linkedWellPos.closerThan(worldPosition, RAConfig.WELL_LINK_RANGE.get() + 0.001)
                || !(sl.getBlockEntity(linkedWellPos) instanceof ArcaneWellBlockEntity well) || !well.consumeMana(5)) return false;
        setChanged();
        int delay = getDelayTicks();
        queue.add(new PendingDispatch(sl.getGameTime() + delay, remainingDepth - 1));
        for (BlockPos tPos : targets) {
            PacketDistributor.sendToPlayersTrackingChunk(sl, sl.getChunkAt(worldPosition).getPos(),
                    new RANetwork.FilamentPulse(worldPosition, tPos, delay, RADataReload.palette().chainPulse()));
        }
        return true;
    }

    public void cycleDelay(@Nullable Player player) {
        delayIndex = (delayIndex + 1) % DELAY_STEPS.length;
        syncToClient();
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.runicarrays.relay_delay",
                    String.format("%.2fs", getDelayTicks() / 20.0)), true);
        }
    }

    /**
     * Drops links whose receiver is gone. Only loaded positions are checked: a receiver in an unloaded chunk keeps
     * its link.
     */
    public void pruneTargets(ServerLevel sl) {
        if (hasPendingLinkMove()) return;
        if (targets.removeIf(t -> sl.isLoaded(t) && !(sl.getBlockEntity(t) instanceof IChainTriggerable))) syncToClient();
    }

    public boolean addTarget(BlockPos pos) {
        if (level instanceof ServerLevel sl) pruneTargets(sl);
        if (!pos.equals(worldPosition) && !targets.contains(pos) && targets.size() < 6) {
            targets.add(pos.immutable());
            syncToClient();
            return true;
        }
        return targets.contains(pos);
    }

    /** True when that block was a target and no longer is. */
    public boolean removeTarget(BlockPos pos) {
        if (!targets.remove(pos)) return false;
        syncToClient();
        return true;
    }

    public int getDelayIndex() { return delayIndex; }
    public int getDelayTicks() { return DELAY_STEPS[delayIndex % DELAY_STEPS.length]; }
    public List<BlockPos> getTargets() { return targets; }

    public void spawnClientPulse(BlockPos target, int durationTicks, int color) {
        if (level == null) return;
        while (clientPulses.size() >= 12) clientPulses.pollFirst();
        clientPulses.addLast(new ClientPulse(target, level.getGameTime(), Math.max(2, durationTicks), color));
    }

    public Deque<ClientPulse> getClientPulses() {
        if (level != null) {
            long now = level.getGameTime();
            while (!clientPulses.isEmpty() && now - clientPulses.peekFirst().startTick() > clientPulses.peekFirst().durationTicks()) {
                clientPulses.pollFirst();
            }
        }
        return clientPulses;
    }

    @Override
    protected boolean remapLinks(MovedLinks links) {
        BlockPos well = links.target(linkedWellPos, ArcaneWellBlockEntity.class);
        List<BlockPos> receivers = links.targets(targets, IChainTriggerable.class::isInstance);
        if (links.waiting()) return false;
        linkedWellPos = well;
        targets.clear();
        targets.addAll(receivers);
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
        tag.putInt("DelayIndex", delayIndex);
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        if (linkedWellPos != null) tag.put("WellPos", NbtUtils.writeBlockPos(linkedWellPos));
        ListTag pending = new ListTag();
        for (var dispatch : queue) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Due", dispatch.fireTick());
            entry.putInt("Depth", dispatch.remainingDepth());
            pending.add(entry);
        }
        tag.put("Pending", pending);
        ListTag list = new ListTag();
        for (BlockPos p : targets) list.add(NbtUtils.writeBlockPos(p));
        tag.put("Targets", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        delayIndex = Math.floorMod(tag.getInt("DelayIndex"), DELAY_STEPS.length);
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        linkedWellPos = tag.contains("WellPos") ? NbtUtils.readBlockPos(tag, "WellPos").orElse(null) : null;
        queue.clear();
        ListTag pending = tag.getList("Pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(8, pending.size()); i++) {
            CompoundTag entry = pending.getCompound(i);
            queue.add(new PendingDispatch(entry.getLong("Due"), entry.getInt("Depth")));
        }
        targets.clear();
        if (tag.contains("Targets", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Targets", Tag.TAG_INT_ARRAY);
            for (int i = 0; i < list.size(); i++) {
                int[] arr = list.getIntArray(i);
                if (arr.length == 3) targets.add(new BlockPos(arr[0], arr[1], arr[2]));
            }
        }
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
