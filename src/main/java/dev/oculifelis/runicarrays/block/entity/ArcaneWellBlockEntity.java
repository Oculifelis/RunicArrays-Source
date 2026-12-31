package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.joml.Vector3f;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;

public class ArcaneWellBlockEntity extends LinkedArrayBlockEntity {
    private float storedMana = 0f;
    private final List<BlockPos> linkedNodes = new ArrayList<>();
    private int tickCounter = 0;
    /** The player who placed the well; only they feed it by sneaking nearby. Old wells are claimed by a sneak-click. */
    @Nullable
    private UUID ownerUuid;
    private boolean openToAll;
    /** Server: the player channelling right now, for the cyan ribbon. Client: the same, with its end time. */
    private int channelEntityId = -1;
    private long channelUntil = 0;
    private double clientSpinTime = -1;
    private double clientSpinAngle = 0;

    public ArcaneWellBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.ARCANE_WELL.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ArcaneWellBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !be.resolveCopiedLinks(sl)) return;
        be.tickCounter++;

        // Sneak aura: the owner sneaking within 3 blocks pours their mana in along a cyan ribbon.
        if (be.tickCounter % 10 == 0 && be.storedMana < be.getMaxMana() && be.ownerUuid != null) {
            List<ServerPlayer> nearby = sl.getEntitiesOfClass(ServerPlayer.class, new AABB(pos).inflate(3.0),
                    p -> p.isAlive() && p.isShiftKeyDown() && be.ownerUuid.equals(p.getUUID()));
            for (ServerPlayer sp : nearby) {
                MagicData data = MagicData.getPlayerMagicData(sp);
                float avail = data.getMana();
                float room = be.getMaxMana() - be.storedMana;
                float transfer = Math.min(20.0f, Math.min(avail, room));
                if (transfer >= 1.0f) {
                    data.setMana(avail - transfer);
                    PacketDistributor.sendToPlayer(sp, new SyncManaPacket(data));
                    be.markChannel(sp, 14);
                    be.addMana(transfer);
                    sl.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                            4, 0.25, 0.25, 0.25, 0.05);
                }
            }
        }

        if (be.tickCounter % 20 == 0) {
            if (be.storedMana > be.getMaxMana()) {   // wellMaxMana was lowered after this well filled
                be.storedMana = be.getMaxMana();
                be.syncToClient();
            }
            float trickle = RADataReload.getWellTrickle(sl.getBlockState(pos.below()));
            if (trickle > 0f) be.addMana(trickle);
            int range = RAConfig.WELL_LINK_RANGE.get();
            double rSq = (double) range * range;
            boolean changed = be.linkedNodes.removeIf(p -> {
                if (p.distSqr(pos) > rSq) return true;
                if (!sl.isLoaded(p)) return false;
                BlockEntity node = sl.getBlockEntity(p);
                if (node instanceof LinkedArrayBlockEntity device && device.hasPendingLinkMove()) return false;
                return !pos.equals(linkedSource(node));
            });
            if (changed) be.syncToClient();
        }
    }

    @Nullable
    private static BlockPos linkedSource(@Nullable BlockEntity node) {
        if (node instanceof SpellPylonBlockEntity pylon) return pylon.getLinkedWellPos();
        if (node instanceof SpellCircleNodeBlockEntity circle) return circle.getLinkedWellPos();
        if (node instanceof WardMirrorBlockEntity mirror) return mirror.getLinkedWellPos();
        if (node instanceof ChainRelayBlockEntity relay) return relay.getLinkedWellPos();
        if (node instanceof ArrayKeystoneBlockEntity keystone) return keystone.getLinkedWellPos();
        return null;
    }

    public float getStoredMana() { return storedMana; }
    public int getMaxMana() { return RAConfig.WELL_MAX_MANA.get(); }
    public float getFillRatio() { return Math.min(1f, Math.max(0f, storedMana / Math.max(1f, getMaxMana()))); }

    public boolean addMana(float amount) {
        int max = getMaxMana();
        if (amount <= 0f || storedMana >= max) return false;
        storedMana = Math.min(max, storedMana + amount);
        syncToClient();
        return true;
    }

    public boolean consumeMana(float amount) {
        if (amount <= 0f) return true;
        if (storedMana > getMaxMana()) storedMana = getMaxMana();
        if (storedMana < amount) return false;
        storedMana -= amount;
        syncToClient();
        return true;
    }

    /** Gives back mana taken for a cast that did not happen; never above the configured capacity. */
    public void refundMana(float amount) {
        if (amount <= 0f) return;
        storedMana = Math.min(getMaxMana(), storedMana + amount);
        syncToClient();
    }

    public void addLinkedNode(BlockPos nodePos) {
        if (!linkedNodes.contains(nodePos)) {
            linkedNodes.add(nodePos.immutable());
            syncToClient();
        }
    }

    public void removeLinkedNode(BlockPos nodePos) {
        if (linkedNodes.remove(nodePos)) syncToClient();
    }

    public List<BlockPos> getLinkedNodes() { return linkedNodes; }

    public boolean handleInteract(Player player, ItemStack held, boolean sneaking) {
        if (level == null || storedMana >= getMaxMana()) return false;
        if (level.isClientSide) {
            // The fuel list the server sent: a datapack can add or remove fuels the client does not ship with.
            return held.isEmpty() ? sneaking : RADataReload.clientIsWellFuel(held);
        }

        if (!held.isEmpty()) {
            RADataReload.WellFuel fuel = RADataReload.getWellFuel(held);
            if (fuel != null && fuel.mana() > 0 && addMana(fuel.mana())) {
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                    if (fuel.remainder() != null) {
                        ItemStack back = new ItemStack(BuiltInRegistries.ITEM.get(fuel.remainder()));
                        if (!back.isEmpty() && !player.getInventory().add(back)) player.drop(back, false);
                    }
                }
                level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.35f);
                if (level instanceof ServerLevel sl) {
                    int pc = RADataReload.palette().wellParticle();
                    sl.sendParticles(new DustParticleOptions(new Vector3f(RADataReload.VfxPalette.r(pc), RADataReload.VfxPalette.g(pc),
                                    RADataReload.VfxPalette.b(pc)), 0.9f),
                            worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5,
                            10, 0.2, 0.25, 0.2, 0.02);
                }
                return true;
            }
        }

        if (sneaking && held.isEmpty() && player instanceof ServerPlayer sp) {
            if (ownerUuid == null) { openToAll = true; setOwnerUuid(sp.getUUID()); }
            MagicData data = MagicData.getPlayerMagicData(sp);
            float avail = data.getMana();
            float room = getMaxMana() - storedMana;
            float transfer = Math.min(50.0f, Math.min(avail, room));
            if (transfer >= 1.0f) {
                data.setMana(avail - transfer);
                PacketDistributor.sendToPlayer(sp, new SyncManaPacket(data));
                markChannel(sp, 20);
                addMana(transfer);
                level.playSound(null, worldPosition, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.5f, 1.6f);
                return true;
            }
        }

        return false;
    }

    @Nullable public UUID getOwnerUuid() { return ownerUuid; }
    public void setOwnerUuid(@Nullable UUID uuid) { ownerUuid = uuid; setChanged(); }

    /** The owner the access setting guards. A block with no saved owner stays open after a player claims it. */
    @Nullable
    public UUID getLockOwner() { return openToAll ? null : ownerUuid; }

    /** Starts or extends the cyan ribbon to this player; the next client sync carries it. */
    private void markChannel(Player player, int ticks) {
        if (level == null) return;
        channelEntityId = player.getId();
        channelUntil = level.getGameTime() + ticks;
    }

    /** Client: the entity id the ribbon runs to while one is showing, else -1. */
    public int getClientChannelEntity() {
        return level != null && channelEntityId >= 0 && level.getGameTime() < channelUntil ? channelEntityId : -1;
    }

    /** Client: the crystal's angle in degrees, carried on frame by frame so a change of speed never makes it jump. */
    public float clientSpin(double time, float degreesPerTick) {
        double passed = time - clientSpinTime;
        if (clientSpinTime >= 0 && passed > 0 && passed < 40) clientSpinAngle = (clientSpinAngle + passed * degreesPerTick) % 360.0;
        clientSpinTime = time;
        return (float) clientSpinAngle;
    }

    public float getClientChannelFade(float partialTick) {
        if (level == null) return 0f;
        float left = channelUntil - level.getGameTime() - partialTick;
        return Math.max(0f, Math.min(1f, left / 6f));
    }

    @Override
    protected boolean remapLinks(MovedLinks links) {
        List<BlockPos> nodes = links.targets(linkedNodes, node -> node instanceof SpellPylonBlockEntity
                || node instanceof SpellCircleNodeBlockEntity || node instanceof WardMirrorBlockEntity
                || node instanceof ChainRelayBlockEntity || node instanceof ArrayKeystoneBlockEntity);
        if (links.waiting()) return false;
        linkedNodes.clear();
        linkedNodes.addAll(nodes);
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
        tag.putFloat("StoredMana", storedMana);
        ListTag list = new ListTag();
        for (BlockPos p : linkedNodes) list.add(NbtUtils.writeBlockPos(p));
        tag.put("LinkedNodes", list);
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        if (openToAll) tag.putBoolean("OpenToAll", true);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        storedMana = tag.getFloat("StoredMana");
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        openToAll = tag.getBoolean("OpenToAll");
        if (tag.contains("ChannelEntity") && level != null && level.isClientSide) {
            channelEntityId = tag.getInt("ChannelEntity");
            channelUntil = level.getGameTime() + tag.getInt("ChannelTicks");
        }
        linkedNodes.clear();
        if (tag.contains("LinkedNodes", Tag.TAG_LIST)) {
            ListTag list = tag.getList("LinkedNodes", Tag.TAG_INT_ARRAY);
            for (int i = 0; i < list.size(); i++) {
                int[] arr = list.getIntArray(i);
                if (arr.length == 3) linkedNodes.add(new BlockPos(arr[0], arr[1], arr[2]));
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        if (level != null && channelEntityId >= 0 && level.getGameTime() < channelUntil) {
            tag.putInt("ChannelEntity", channelEntityId);
            tag.putInt("ChannelTicks", (int) (channelUntil - level.getGameTime()));
        }
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
