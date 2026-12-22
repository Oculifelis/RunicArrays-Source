package dev.oculifelis.runicarrays.item;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.DeviceAccess;
import dev.oculifelis.runicarrays.block.entity.IChainTriggerable;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.registry.RADataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

public class AttuningWandItem extends Item {
    public AttuningWandItem(Properties props) { super(props); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        if (player == null) return InteractionResult.PASS;

        BlockEntity be = level.getBlockEntity(clicked);

        // Sneak-click binds a source (Well, Pylon, Circle, or Chain Relay)
        if (player.isShiftKeyDown()) {
            if (be instanceof ArcaneWellBlockEntity || be instanceof SpellPylonBlockEntity
                    || be instanceof SpellCircleNodeBlockEntity || be instanceof ChainRelayBlockEntity) {
                stack.set(RADataComponents.BOUND_POS, clicked.immutable());
                stack.set(RADataComponents.BOUND_DIMENSION, level.dimension().location());
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.wand_bound",
                            clicked.getX(), clicked.getY(), clicked.getZ()), true);
                    level.playSound(null, clicked, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.3f);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (stack.has(RADataComponents.BOUND_POS)) {
                stack.remove(RADataComponents.BOUND_POS);
                stack.remove(RADataComponents.BOUND_DIMENSION);
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("message.runicarrays.wand_cleared"), true);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            return InteractionResult.PASS;
        }

        BlockPos source = stack.get(RADataComponents.BOUND_POS);
        if (source != null && !level.dimension().location().equals(stack.get(RADataComponents.BOUND_DIMENSION))) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.runicarrays.rebind"), true);
            return InteractionResult.FAIL;
        }
        if (source != null && !source.equals(clicked)) {
            int range = RAConfig.WELL_LINK_RANGE.get();
            if (source.distSqr(clicked) <= (double) range * range && !level.isClientSide) {
                BlockEntity srcBe = level.isLoaded(source) ? level.getBlockEntity(source) : null;
                // A well link changes the clicked device; a chain link changes the source caster or relay
                if (!DeviceAccess.mayChange(level, ownerOf(srcBe instanceof ArcaneWellBlockEntity ? be : srcBe), player)) {
                    return InteractionResult.FAIL;
                }
                // A well link also spends the well's mana, so the well's owner must allow it too
                if (srcBe instanceof ArcaneWellBlockEntity srcWell && !DeviceAccess.mayChange(level, srcWell.getOwnerUuid(), player)) {
                    return InteractionResult.FAIL;
                }
                if (srcBe instanceof ArcaneWellBlockEntity well) {
                    if (be instanceof SpellPylonBlockEntity p) { p.setLinkedWellPos(source.immutable()); well.addLinkedNode(clicked); }
                    else if (be instanceof SpellCircleNodeBlockEntity c) { c.setLinkedWellPos(source.immutable()); well.addLinkedNode(clicked); }
                    else if (be instanceof ChainRelayBlockEntity r) { r.setLinkedWellPos(source.immutable()); well.addLinkedNode(clicked); }
                    else if (be instanceof WardMirrorBlockEntity m) { m.setLinkedWellPos(source.immutable()); well.addLinkedNode(clicked); }
                    else return InteractionResult.PASS;
                    player.displayClientMessage(Component.translatable("message.runicarrays.wand_linked_well"), true);
                    level.playSound(null, clicked, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.6f);
                    return InteractionResult.SUCCESS;
                } else if (srcBe instanceof ChainRelayBlockEntity relay && be instanceof IChainTriggerable) {
                    if (!relay.addTarget(clicked)) {
                        player.displayClientMessage(Component.translatable("message.runicarrays.relay_full"), true);
                        return InteractionResult.FAIL;
                    }
                    player.displayClientMessage(Component.translatable("message.runicarrays.wand_linked_chain"), true);
                    level.playSound(null, clicked, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.65f);
                    return InteractionResult.SUCCESS;
                } else if (srcBe instanceof SpellPylonBlockEntity p && be instanceof IChainTriggerable) {
                    p.setChainTargetPos(clicked.immutable());
                    player.displayClientMessage(Component.translatable("message.runicarrays.wand_linked_chain"), true);
                    level.playSound(null, clicked, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.65f);
                    return InteractionResult.SUCCESS;
                } else if (srcBe instanceof SpellCircleNodeBlockEntity c && be instanceof IChainTriggerable) {
                    c.setChainTargetPos(clicked.immutable());
                    player.displayClientMessage(Component.translatable("message.runicarrays.wand_linked_chain"), true);
                    level.playSound(null, clicked, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.65f);
                    return InteractionResult.SUCCESS;
                }
            }
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.runicarrays.link_failed"), true);
            return level.isClientSide ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }

        // Plain right-click cycles modes/angles when unbound
        if (!level.isClientSide && (be == null || DeviceAccess.mayChange(level, ownerOf(be), player))) {
            if (be instanceof SpellPylonBlockEntity p) { p.cycleTargetMode(player); return InteractionResult.SUCCESS; }
            if (be instanceof SpellCircleNodeBlockEntity c) { c.cycleTriggerMode(player); return InteractionResult.SUCCESS; }
            if (be instanceof WardMirrorBlockEntity m) { m.rotateFacing(false, player); return InteractionResult.SUCCESS; }
            if (be instanceof ChainRelayBlockEntity r) { r.cycleDelay(player); return InteractionResult.SUCCESS; }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    private static UUID ownerOf(@Nullable BlockEntity be) {
        if (be instanceof SpellPylonBlockEntity p) return p.getOwnerUuid();
        if (be instanceof SpellCircleNodeBlockEntity c) return c.getOwnerUuid();
        if (be instanceof WardMirrorBlockEntity m) return m.getOwnerUuid();
        if (be instanceof ChainRelayBlockEntity r) return r.getOwnerUuid();
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        BlockPos bound = stack.get(RADataComponents.BOUND_POS);
        if (bound != null) {
            tooltip.add(Component.translatable("tooltip.runicarrays.bound_pos", bound.getX(), bound.getY(), bound.getZ()));
        } else {
            tooltip.add(Component.translatable("tooltip.runicarrays.attuning_wand"));
        }
    }
}
