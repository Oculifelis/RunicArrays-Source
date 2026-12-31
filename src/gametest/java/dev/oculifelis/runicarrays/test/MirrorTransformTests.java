package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class MirrorTransformTests {
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void structureTransformsMirrorAim(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS)) return;
        var level = helper.getLevel();
        BlockPos original = new BlockPos(2, 2, 2);
        BlockPos copy = new BlockPos(5, 2, 2);
        helper.setBlock(original, RABlocks.WARD_MIRROR.get().defaultBlockState());
        WardMirrorBlockEntity mirror = helper.getBlockEntity(original);
        helper.useBlock(original, helper.makeMockPlayer(GameType.SURVIVAL));
        helper.assertTrue(mirror.getAimYaw() == 45, "Empty-hand click must turn the mirror 45 degrees");
        mirror.rotateFacing(true, null);

        var template = new StructureTemplate();
        template.fillFromWorld(level, helper.absolutePos(original), new BlockPos(1, 1, 1), false, null);
        Vec3 aim = mirror.getAimVector();
        checkCopy(helper, template, copy, Rotation.CLOCKWISE_90, Mirror.NONE, new Vec3(-aim.z, aim.y, aim.x));
        checkCopy(helper, template, copy, Rotation.CLOCKWISE_180, Mirror.NONE, new Vec3(-aim.x, aim.y, -aim.z));
        checkCopy(helper, template, copy, Rotation.COUNTERCLOCKWISE_90, Mirror.NONE, new Vec3(aim.z, aim.y, -aim.x));
        checkCopy(helper, template, copy, Rotation.NONE, Mirror.LEFT_RIGHT, new Vec3(aim.x, aim.y, -aim.z));
        checkCopy(helper, template, copy, Rotation.NONE, Mirror.FRONT_BACK, new Vec3(-aim.x, aim.y, aim.z));

        checkCopy(helper, template, copy, Rotation.CLOCKWISE_90, Mirror.NONE, new Vec3(-aim.z, aim.y, aim.x));
        WardMirrorBlockEntity turned = helper.getBlockEntity(copy);
        Vec3 turnedAim = turned.getAimVector();
        template.fillFromWorld(level, helper.absolutePos(copy), new BlockPos(1, 1, 1), false, null);
        checkCopy(helper, template, copy, Rotation.NONE, Mirror.LEFT_RIGHT, new Vec3(turnedAim.x, turnedAim.y, -turnedAim.z));
        checkCopy(helper, template, copy, Rotation.NONE, Mirror.FRONT_BACK, new Vec3(-turnedAim.x, turnedAim.y, turnedAim.z));

        WardMirrorBlockEntity flipped = helper.getBlockEntity(copy);
        int before = flipped.getAimYaw();
        helper.useBlock(copy, helper.makeMockPlayer(GameType.SURVIVAL));
        helper.assertTrue(flipped.getAimYaw() == (before + 45) % 360, "Click must turn a flipped mirror 45 degrees");
        helper.succeed();
    }

    private static void checkCopy(GameTestHelper helper, StructureTemplate template, BlockPos pos,
                                  Rotation rotation, Mirror mirror, Vec3 expected) {
        var level = helper.getLevel();
        var absolute = helper.absolutePos(pos);
        var settings = new StructurePlaceSettings().setRotation(rotation).setMirror(mirror);
        helper.assertTrue(template.placeInWorld(level, absolute, absolute, settings, level.random, Block.UPDATE_ALL),
                "Could not place mirror structure");
        WardMirrorBlockEntity copied = helper.getBlockEntity(pos);
        helper.assertTrue(copied.getAimVector().distanceToSqr(expected) < 1e-9,
                "Wrong outgoing aim for " + mirror + " and " + rotation);
    }
}
