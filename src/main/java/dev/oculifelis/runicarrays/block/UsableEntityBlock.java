package dev.oculifelis.runicarrays.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A device block whose click runs in two steps: first with the held item, then, for a main-hand click the item step
 * left alone (PASS), as a plain click on the block.
 */
public abstract class UsableEntityBlock extends BaseEntityBlock {
    protected UsableEntityBlock(Properties props) { super(props); }

    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    @Override
    public final InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        InteractionResult withItem = useItemOn(player.getItemInHand(hand), state, level, pos, player, hand, hit);
        if (withItem != InteractionResult.PASS || hand != InteractionHand.MAIN_HAND) return withItem;
        return useWithoutItem(state, level, pos, player, hit);
    }
}
