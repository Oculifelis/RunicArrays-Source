package dev.oculifelis.runicarrays.block;

import com.mojang.serialization.MapCodec;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class SpellCircleNodeBlock extends LinkedArrayBlock {
    public static final MapCodec<SpellCircleNodeBlock> CODEC = simpleCodec(SpellCircleNodeBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** Shift-placed: the node hovers instead of standing on its surface. */
    public static final BooleanProperty FLOATING = BooleanProperty.create("floating");

    // Floor shapes (facing up) as from/to boxes, turned to each facing below
    private static final double[][] STANDING = {{3, 0, 3, 13, 8, 13}, {1, 8, 1, 15, 12, 15}};
    private static final double[][] HOVERING = {{5, 1, 5, 11, 8, 11}, {1, 8, 1, 15, 12, 15}};
    private static final VoxelShape[] STANDING_SHAPES = new VoxelShape[6];
    private static final VoxelShape[] HOVERING_SHAPES = new VoxelShape[6];

    static {
        for (Direction d : Direction.values()) {
            STANDING_SHAPES[d.get3DDataValue()] = turned(STANDING, d);
            HOVERING_SHAPES[d.get3DDataValue()] = turned(HOVERING, d);
        }
    }

    private static VoxelShape turned(double[][] boxes, Direction facing) {
        VoxelShape shape = Shapes.empty();
        for (double[] b : boxes) {
            double x0 = b[0], y0 = b[1], z0 = b[2], x1 = b[3], y1 = b[4], z1 = b[5];
            VoxelShape s = switch (facing) {
                case DOWN -> Block.box(x0, 16 - y1, 16 - z1, x1, 16 - y0, 16 - z0);
                case NORTH -> Block.box(x0, z0, 16 - y1, x1, z1, 16 - y0);
                case SOUTH -> Block.box(16 - x1, z0, y0, 16 - x0, z1, y1);
                case EAST -> Block.box(y0, z0, x0, y1, z1, x1);
                case WEST -> Block.box(16 - y1, z0, 16 - x1, 16 - y0, z1, 16 - x0);
                default -> Block.box(x0, y0, z0, x1, y1, z1);
            };
            shape = Shapes.or(shape, s);
        }
        return shape;
    }

    public SpellCircleNodeBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(FLOATING, false));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, FLOATING);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getClickedFace()).setValue(FLOATING, ctx.isSecondaryUseActive());
    }

    /** A circle on a wall keeps to its wall when a structure is placed turned or mirrored. */
    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return super.rotate(state, rotation).setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return super.mirror(state, mirror).setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int i = state.getValue(FACING).get3DDataValue();
        return state.getValue(FLOATING) ? HOVERING_SHAPES[i] : STANDING_SHAPES[i];
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpellCircleNodeBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, RABlockEntities.SPELL_CIRCLE_NODE.get(), SpellCircleNodeBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player p && level.getBlockEntity(pos) instanceof SpellCircleNodeBlockEntity be) {
            be.setOwnerUuid(p.getUUID());
        }
        super.setPlacedBy(level, pos, state, placer, stack);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof SpellCircleNodeBlockEntity be && be.handleInteract(player, stack, player.isShiftKeyDown())) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof SpellCircleNodeBlockEntity be && be.handleInteract(player, ItemStack.EMPTY, player.isShiftKeyDown())) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof SpellCircleNodeBlockEntity be) {
            be.stopBurning();
            be.leaveArray();
            if (!be.getStoredScroll().isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, be.getStoredScroll());
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
