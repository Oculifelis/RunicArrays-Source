package dev.oculifelis.runicarrays.test;

import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAItems;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class PocketArrayTests {
    @GameTest(template = "empty", timeoutTicks = 1100)
    public static void pocketArrayCanDeployAgainAfterCooldown(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.POCKET_ARRAYS, RAFeatures.SPELL_CIRCLES)) return;
        BlockPos source = new BlockPos(2, 2, 2);
        BlockPos first = new BlockPos(5, 1, 5);
        BlockPos second = new BlockPos(8, 1, 5);
        helper.setBlock(source, RABlocks.SPELL_CIRCLE_NODE.get().defaultBlockState());
        helper.setBlock(first, Blocks.STONE);
        helper.setBlock(second, Blocks.STONE);
        SpellCircleNodeBlockEntity circle = (SpellCircleNodeBlockEntity) helper.getBlockEntity(source);
        circle.setSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);

        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "PocketPlayer"));
        player.getAbilities().instabuild = true;
        var item = RAItems.POCKET_ARRAY.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        player.setShiftKeyDown(true);
        helper.assertTrue(useOn(player, helper.absolutePos(source)).consumesAction(), "Expected to store Firebolt in the Pocket Array");
        player.setShiftKeyDown(false);

        helper.assertTrue(useOn(player, helper.absolutePos(first)).consumesAction(), "Expected first Pocket Array placement");
        helper.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), first.above());
        helper.assertTrue(player.getCooldowns().isOnCooldown(item), "Expected a cooldown after using the Pocket Array");

        int ready = Math.max(900, RAConfig.POCKET_ARRAY_COOLDOWN_TICKS.get()) + 2;
        // The player has no connection to the game and does not tick in the level.
        for (int tick = 1; tick < ready; tick++) helper.runAtTickTime(tick, player.getCooldowns()::tick);
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(useOn(player, helper.absolutePos(second)) == InteractionResult.FAIL,
                    "Pocket Array must refuse clear ground during the cooldown");
            helper.assertBlockPresent(Blocks.AIR, second.above());
        });
        helper.runAtTickTime(310, () -> helper.assertBlockPresent(Blocks.AIR, first.above()));
        helper.runAtTickTime(ready, () -> {
            helper.assertTrue(!player.getCooldowns().isOnCooldown(item), "Expected the cooldown to have ended");
            helper.assertBlockPresent(Blocks.AIR, second.above());
            helper.assertTrue(useOn(player, helper.absolutePos(second)).consumesAction(), "Expected second Pocket Array placement");
            helper.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), second.above());
            helper.succeed();
        });
    }

    private static InteractionResult useOn(Player player, BlockPos ground) {
        var hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false);
        return player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }
}
