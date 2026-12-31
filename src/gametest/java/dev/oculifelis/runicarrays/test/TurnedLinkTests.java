package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Links in structures placed with every rotation and mirror, and in turned copies of turned copies. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class TurnedLinkTests {
    private static final BlockPos SIZE = new BlockPos(3, 2, 3);
    /** Well, pylon, circle, relay, mirror and Keystone: no turn or reflection maps this layout onto itself. */
    private static final List<BlockPos> LAYOUT = List.of(BlockPos.ZERO, new BlockPos(2, 0, 0), new BlockPos(0, 0, 1),
            new BlockPos(2, 1, 1), new BlockPos(1, 0, 2), new BlockPos(1, 1, 0));
    private static final int STEP = 8;

    @GameTest(template = "copy_links", batch = "turned_links", timeoutTicks = 130)
    public static void linksFollowEveryTurnAndMirror(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.ARCANE_WELLS, RAFeatures.SPELL_PYLONS,
                RAFeatures.SPELL_CIRCLES, RAFeatures.CHAIN_RELAYS, RAFeatures.WARD_MIRRORS,
                RAFeatures.GRAND_ARRAYS)) return;
        var level = helper.getLevel();
        List<BlockPos> source = at(helper.absolutePos(new BlockPos(2, 2, 2)), LAYOUT, new StructurePlaceSettings());
        build(level, source);
        var template = new StructureTemplate();
        template.fillFromWorld(level, source.get(0), SIZE, false, null);
        BlockPos firstPlace = helper.absolutePos(new BlockPos(12, 2, 4));
        BlockPos secondPlace = helper.absolutePos(new BlockPos(22, 2, 4));

        int run = 0;
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                int start = 1 + STEP * run++;
                String name = mirror + " and " + rotation;
                var settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
                List<BlockPos> first = at(firstPlace, LAYOUT, settings);
                BlockPos corner = first.stream().reduce(first.get(0), (a, b) ->
                        new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())));
                // The copy is saved again and placed with another turn and mirror.
                var again = new StructurePlaceSettings().setMirror(Mirror.FRONT_BACK).setRotation(Rotation.CLOCKWISE_90);
                List<BlockPos> second = at(secondPlace, first.stream().map(pos -> pos.subtract(corner)).toList(), again);

                helper.runAtTickTime(start, () -> place(helper, template, firstPlace, settings));
                helper.runAtTickTime(start + 3, () -> {
                    check(helper, first, name);
                    var copy = new StructureTemplate();
                    copy.fillFromWorld(level, corner, SIZE, false, null);
                    place(helper, copy, secondPlace, again);
                });
                helper.runAtTickTime(start + 6, () -> {
                    check(helper, first, name + ", later");
                    check(helper, second, name + ", copied again");
                    check(helper, source, "the source after " + name);
                    clear(level, first);
                    clear(level, second);
                });
            }
        }

        // Turned about the well: the well keeps its position and only its links change.
        int last = 1 + STEP * run;
        var quarter = new StructurePlaceSettings().setRotation(Rotation.CLOCKWISE_90);
        List<BlockPos> turned = at(firstPlace, LAYOUT, quarter);
        helper.runAtTickTime(last, () -> place(helper, template, firstPlace, new StructurePlaceSettings()));
        helper.runAtTickTime(last + 3, () -> {
            List<BlockPos> straight = at(firstPlace, LAYOUT, new StructurePlaceSettings());
            check(helper, straight, "no turn");
            var copy = new StructureTemplate();
            copy.fillFromWorld(level, firstPlace, SIZE, false, null);
            clear(level, straight);
            place(helper, copy, firstPlace, quarter);
        });
        helper.runAtTickTime(last + 6, () -> {
            check(helper, turned, "a turn in place");
            helper.succeed();
        });
    }

    private static List<BlockPos> at(BlockPos origin, List<BlockPos> layout, StructurePlaceSettings settings) {
        return layout.stream().map(pos -> StructureTemplate.calculateRelativePosition(settings, pos).offset(origin)).toList();
    }

    private static void build(ServerLevel level, List<BlockPos> at) {
        level.setBlockAndUpdate(at.get(0), RABlocks.ARCANE_WELL.get().defaultBlockState());
        level.setBlockAndUpdate(at.get(1), RABlocks.SPELL_PYLON.get().defaultBlockState());
        level.setBlockAndUpdate(at.get(2), RABlocks.SPELL_CIRCLE_NODE.get().defaultBlockState());
        level.setBlockAndUpdate(at.get(3), RABlocks.CHAIN_RELAY.get().defaultBlockState());
        level.setBlockAndUpdate(at.get(4), RABlocks.WARD_MIRROR.get().defaultBlockState());
        level.setBlockAndUpdate(at.get(5), RABlocks.ARRAY_KEYSTONE.get().defaultBlockState());
        var well = (ArcaneWellBlockEntity) level.getBlockEntity(at.get(0));
        var pylon = (SpellPylonBlockEntity) level.getBlockEntity(at.get(1));
        var circle = (SpellCircleNodeBlockEntity) level.getBlockEntity(at.get(2));
        var relay = (ChainRelayBlockEntity) level.getBlockEntity(at.get(3));
        var mirror = (WardMirrorBlockEntity) level.getBlockEntity(at.get(4));
        var keystone = (ArrayKeystoneBlockEntity) level.getBlockEntity(at.get(5));
        pylon.setLinkedWellPos(at.get(0));
        circle.setLinkedWellPos(at.get(0));
        relay.setLinkedWellPos(at.get(0));
        mirror.setLinkedWellPos(at.get(0));
        keystone.setLinkedWellPos(at.get(0));
        for (BlockPos node : at.subList(1, 6)) well.addLinkedNode(node);
        pylon.setChainTargetPos(at.get(2));
        circle.setChainTargetPos(at.get(3));
        relay.addTarget(at.get(1));
        relay.addTarget(at.get(2));
    }

    private static void check(GameTestHelper helper, List<BlockPos> at, String name) {
        var level = helper.getLevel();
        if (level.getBlockEntity(at.get(0)) instanceof ArcaneWellBlockEntity well
                && level.getBlockEntity(at.get(1)) instanceof SpellPylonBlockEntity pylon
                && level.getBlockEntity(at.get(2)) instanceof SpellCircleNodeBlockEntity circle
                && level.getBlockEntity(at.get(3)) instanceof ChainRelayBlockEntity relay
                && level.getBlockEntity(at.get(4)) instanceof WardMirrorBlockEntity mirror
                && level.getBlockEntity(at.get(5)) instanceof ArrayKeystoneBlockEntity keystone) {
            BlockPos source = at.get(0);
            helper.assertTrue(source.equals(pylon.getLinkedWellPos()) && source.equals(circle.getLinkedWellPos())
                    && source.equals(relay.getLinkedWellPos()) && source.equals(mirror.getLinkedWellPos())
                    && source.equals(keystone.getLinkedWellPos()),
                    "Wrong well link for " + name);
            helper.assertTrue(well.getLinkedNodes().equals(at.subList(1, 6)), "Wrong devices on the well for " + name);
            helper.assertTrue(at.get(2).equals(pylon.getChainTargetPos()) && at.get(3).equals(circle.getChainTargetPos())
                    && relay.getTargets().equals(at.subList(1, 3)), "Wrong chain link for " + name);
        } else {
            helper.fail("A device is missing for " + name);
        }
    }

    private static void place(GameTestHelper helper, StructureTemplate template, BlockPos pos, StructurePlaceSettings settings) {
        var level = helper.getLevel();
        helper.assertTrue(template.placeInWorld(level, pos, pos, settings, level.random, Block.UPDATE_ALL),
                "Could not place linked device structure");
    }

    private static void clear(ServerLevel level, List<BlockPos> at) {
        for (BlockPos pos : at) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }
}
