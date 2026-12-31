package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.block.LinkedArrayBlock;
import dev.oculifelis.runicarrays.config.RAConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Rebases saved links when a linked device is loaded at a different position, turned or mirrored. */
public abstract class LinkedArrayBlockEntity extends BlockEntity {
    /** Where the links were saved, or null once they match this block. The turn and flip only count while it is set. */
    @Nullable
    private BlockPos savedPosition;
    private int savedTurn;
    private boolean savedFlipped;

    protected LinkedArrayBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public final boolean hasPendingLinkMove() { return savedPosition != null; }

    protected final boolean resolveCopiedLinks(ServerLevel level) {
        if (savedPosition == null) return true;
        var links = new MovedLinks(level, savedPosition);
        if (!remapLinks(links)) return false;
        savedPosition = null;
        syncToClient();
        return true;
    }

    protected abstract boolean remapLinks(MovedLinks links);

    public abstract void syncToClient();

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("SelfPos", NbtUtils.writeBlockPos(savedPosition == null ? worldPosition : savedPosition));
        tag.putInt("SelfTurn", savedPosition == null ? getBlockState().getValue(LinkedArrayBlock.TURN) : savedTurn);
        tag.putBoolean("SelfFlipped", savedPosition == null ? getBlockState().getValue(LinkedArrayBlock.FLIPPED) : savedFlipped);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int turn = getBlockState().getValue(LinkedArrayBlock.TURN);
        boolean flipped = getBlockState().getValue(LinkedArrayBlock.FLIPPED);
        savedPosition = NbtUtils.readBlockPos(tag, "SelfPos").orElse(null);
        savedTurn = tag.contains("SelfTurn") ? Math.floorMod(tag.getInt("SelfTurn"), 4) : turn;
        savedFlipped = tag.contains("SelfFlipped") ? tag.getBoolean("SelfFlipped") : flipped;
        if (worldPosition.equals(savedPosition) && savedTurn == turn && savedFlipped == flipped) savedPosition = null;
    }

    protected final class MovedLinks {
        private final ServerLevel level;
        private final BlockPos from;
        private final double rangeSquared;
        private boolean waiting;

        private MovedLinks(ServerLevel level, BlockPos from) {
            this.level = level;
            this.from = from;
            int range = RAConfig.WELL_LINK_RANGE.get();
            this.rangeSquared = (double) range * range;
        }

        boolean waiting() { return waiting; }

        @Nullable
        BlockPos target(@Nullable BlockPos original, Class<?> type) {
            return target(original, type::isInstance);
        }

        List<BlockPos> targets(List<BlockPos> originals, Predicate<BlockEntity> matches) {
            List<BlockPos> resolved = new ArrayList<>(originals.size());
            for (BlockPos original : originals) {
                BlockPos target = target(original, matches);
                if (target != null && !resolved.contains(target)) resolved.add(target);
            }
            return resolved;
        }

        @Nullable
        private BlockPos target(@Nullable BlockPos original, Predicate<BlockEntity> matches) {
            if (original == null) return null;
            BlockPos moved = worldPosition.offset(LinkedArrayBlock.reorient(original.subtract(from), savedTurn, savedFlipped,
                    getBlockState().getValue(LinkedArrayBlock.TURN), getBlockState().getValue(LinkedArrayBlock.FLIPPED)));
            if (inRange(moved)) {
                if (!level.isLoaded(moved)) {
                    waiting = true;
                    return null;
                }
                if (matches.test(level.getBlockEntity(moved))) return moved;
            }
            if (inRange(original)) {
                if (!level.isLoaded(original)) {
                    waiting = true;
                    return null;
                }
                if (matches.test(level.getBlockEntity(original))) return original;
            }
            return null;
        }

        private boolean inRange(BlockPos target) {
            return !target.equals(worldPosition) && target.distSqr(worldPosition) <= rangeSquared;
        }
    }
}
