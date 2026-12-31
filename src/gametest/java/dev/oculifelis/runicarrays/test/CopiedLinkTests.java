package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class CopiedLinkTests {
    @GameTest(template = "copy_links", batch = "copy_links", timeoutTicks = 45)
    public static void copiesRebaseOnlyExistingLinks(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.ARCANE_WELLS, RAFeatures.SPELL_PYLONS,
                RAFeatures.SPELL_CIRCLES, RAFeatures.CHAIN_RELAYS, RAFeatures.WARD_MIRRORS)) return;
        var level = helper.getLevel();
        BlockPos wellPos = new BlockPos(1, 2, 2);
        BlockPos pylonPos = wellPos.south();
        BlockPos circlePos = wellPos.south(2);
        BlockPos relayPos = wellPos.south(3);
        BlockPos mirrorPos = wellPos.south(4);
        helper.setBlock(wellPos, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pylonPos, RABlocks.SPELL_PYLON.get().defaultBlockState());
        helper.setBlock(circlePos, RABlocks.SPELL_CIRCLE_NODE.get().defaultBlockState());
        helper.setBlock(relayPos, RABlocks.CHAIN_RELAY.get().defaultBlockState());
        helper.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get().defaultBlockState());

        ArcaneWellBlockEntity well = (ArcaneWellBlockEntity) helper.getBlockEntity(wellPos);
        SpellPylonBlockEntity pylon = (SpellPylonBlockEntity) helper.getBlockEntity(pylonPos);
        SpellCircleNodeBlockEntity circle = (SpellCircleNodeBlockEntity) helper.getBlockEntity(circlePos);
        ChainRelayBlockEntity relay = (ChainRelayBlockEntity) helper.getBlockEntity(relayPos);
        WardMirrorBlockEntity mirror = (WardMirrorBlockEntity) helper.getBlockEntity(mirrorPos);
        BlockPos wellWorld = helper.absolutePos(wellPos);
        pylon.setLinkedWellPos(wellWorld);
        circle.setLinkedWellPos(wellWorld);
        relay.setLinkedWellPos(wellWorld);
        mirror.setLinkedWellPos(wellWorld);
        for (BlockPos node : List.of(pylonPos, circlePos, relayPos, mirrorPos)) well.addLinkedNode(helper.absolutePos(node));
        pylon.setChainTargetPos(helper.absolutePos(circlePos));
        circle.setChainTargetPos(helper.absolutePos(relayPos));
        relay.addTarget(helper.absolutePos(pylonPos));
        relay.addTarget(helper.absolutePos(circlePos));

        var template = new StructureTemplate();
        template.fillFromWorld(level, wellWorld, new BlockPos(1, 1, 5), false, null);
        place(helper, template, wellPos.east(10));
        var pylonOnly = new StructureTemplate();
        pylonOnly.fillFromWorld(level, helper.absolutePos(pylonPos), new BlockPos(1, 1, 1), false, null);
        BlockPos outOfRange = pylonPos.east(RAConfig.WELL_LINK_RANGE.get() + 1);
        BlockPos inRange = pylonPos.south(5);
        place(helper, pylonOnly, outOfRange);
        place(helper, pylonOnly, inRange);

        BlockPos legacyPos = inRange.east();
        helper.setBlock(legacyPos, RABlocks.SPELL_PYLON.get().defaultBlockState());
        SpellPylonBlockEntity legacy = (SpellPylonBlockEntity) helper.getBlockEntity(legacyPos);
        var oldTag = pylon.saveWithoutMetadata();
        oldTag.remove("SelfPos");
        legacy.load(oldTag);

        helper.runAfterDelay(25, () -> {
            ArcaneWellBlockEntity newWell = (ArcaneWellBlockEntity) helper.getBlockEntity(wellPos.east(10));
            SpellPylonBlockEntity newPylon = (SpellPylonBlockEntity) helper.getBlockEntity(pylonPos.east(10));
            SpellCircleNodeBlockEntity newCircle = (SpellCircleNodeBlockEntity) helper.getBlockEntity(circlePos.east(10));
            ChainRelayBlockEntity newRelay = (ChainRelayBlockEntity) helper.getBlockEntity(relayPos.east(10));
            WardMirrorBlockEntity newMirror = (WardMirrorBlockEntity) helper.getBlockEntity(mirrorPos.east(10));
            BlockPos newSource = wellWorld.east(10);
            BlockPos newPylonWorld = helper.absolutePos(pylonPos.east(10));
            BlockPos newCircleWorld = helper.absolutePos(circlePos.east(10));
            BlockPos newRelayWorld = helper.absolutePos(relayPos.east(10));
            BlockPos newMirrorWorld = helper.absolutePos(mirrorPos.east(10));
            helper.assertTrue(newSource.equals(newPylon.getLinkedWellPos()) && newSource.equals(newCircle.getLinkedWellPos())
                    && newSource.equals(newRelay.getLinkedWellPos()) && newSource.equals(newMirror.getLinkedWellPos()),
                    "Copied devices must use the copied well");
            helper.assertTrue(newWell.getLinkedNodes().equals(List.of(newPylonWorld, newCircleWorld, newRelayWorld, newMirrorWorld)),
                    "Copied well must list the copied devices in order");
            helper.assertTrue(newCircleWorld.equals(newPylon.getChainTargetPos()) && newRelayWorld.equals(newCircle.getChainTargetPos())
                    && newRelay.getTargets().equals(List.of(newPylonWorld, newCircleWorld)), "Copied chain links must use copied receivers");

            SpellPylonBlockEntity far = (SpellPylonBlockEntity) helper.getBlockEntity(outOfRange);
            SpellPylonBlockEntity near = (SpellPylonBlockEntity) helper.getBlockEntity(inRange);
            helper.assertTrue(far.getLinkedWellPos() == null && far.getChainTargetPos() == null,
                    "Pylon copied alone beyond link range must lose both links");
            helper.assertTrue(wellWorld.equals(near.getLinkedWellPos()), "Pylon moved alone within range must keep its well");
            helper.assertTrue(wellWorld.equals(legacy.getLinkedWellPos()) &&
                    helper.absolutePos(circlePos).equals(legacy.getChainTargetPos()), "Old tags must keep their saved links");
            helper.succeed();
        });
    }

    private static void place(GameTestHelper helper, StructureTemplate template, BlockPos pos) {
        var level = helper.getLevel();
        BlockPos absolute = helper.absolutePos(pos);
        helper.assertTrue(template.placeInWorld(level, absolute, absolute, new StructurePlaceSettings(), level.random, Block.UPDATE_ALL),
                "Could not place linked device structure");
    }
}
