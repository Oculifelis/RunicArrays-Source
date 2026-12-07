package dev.oculifelis.runicarrays.block;

import com.mojang.serialization.MapCodec;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class PocketArrayMarkerBlock extends BaseEntityBlock {
    public static final MapCodec<PocketArrayMarkerBlock> CODEC = simpleCodec(PocketArrayMarkerBlock::new);

    public PocketArrayMarkerBlock(Properties props) { super(props); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PocketArrayMarkerBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, RABlockEntities.POCKET_ARRAY_MARKER.get(), PocketArrayMarkerBlockEntity::serverTick);
    }
}
