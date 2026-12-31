package dev.oculifelis.runicarrays.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A device with saved links. Structure placement turns and mirrors block states but tells the block entity nothing,
 * so the state keeps the total turn for the block entity to turn its links by.
 */
public abstract class LinkedArrayBlock extends BaseEntityBlock {
    /** Clockwise quarter turns, applied after {@link #FLIPPED}. */
    public static final IntegerProperty TURN = IntegerProperty.create("turn", 0, 3);
    /** Reflected along X, as {@link Mirror#FRONT_BACK} does. */
    public static final BooleanProperty FLIPPED = BooleanProperty.create("flipped");

    protected LinkedArrayBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(TURN, 0).setValue(FLIPPED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TURN, FLIPPED);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        int steps = switch (rotation) {
            case NONE -> 0;
            case CLOCKWISE_90 -> 1;
            case CLOCKWISE_180 -> 2;
            case COUNTERCLOCKWISE_90 -> 3;
        };
        return state.setValue(TURN, (state.getValue(TURN) + steps) % 4);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        // Left/right reflects Z (180 - yaw); front/back reflects X (-yaw).
        int halfTurn = mirror == Mirror.LEFT_RIGHT ? 2 : 0;
        return state.setValue(TURN, Math.floorMod(halfTurn - state.getValue(TURN), 4))
                .cycle(FLIPPED);
    }

    /** Carries an offset saved under one orientation over to another. */
    public static BlockPos reorient(BlockPos offset, int fromTurn, boolean fromFlipped, int toTurn, boolean toFlipped) {
        BlockPos original = flip(turn(offset, 4 - fromTurn), fromFlipped);
        return turn(flip(original, toFlipped), toTurn);
    }

    private static BlockPos flip(BlockPos offset, boolean flipped) {
        return flipped ? new BlockPos(-offset.getX(), offset.getY(), offset.getZ()) : offset;
    }

    private static BlockPos turn(BlockPos offset, int steps) {
        return switch (steps % 4) {
            case 1 -> offset.rotate(Rotation.CLOCKWISE_90);
            case 2 -> offset.rotate(Rotation.CLOCKWISE_180);
            case 3 -> offset.rotate(Rotation.COUNTERCLOCKWISE_90);
            default -> offset;
        };
    }
}
