package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.config.RAFeatures;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAItems;
import io.redspace.ironsspellbooks.entity.spells.firebolt.FireboltProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Lens handling, mirror mana rules, split copies and array friendly fire. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class MirrorSafetyTests {

    private static FireboltProjectile shotAt(ServerLevel sl, Vec3 at, Player owner) {
        FireboltProjectile proj = new FireboltProjectile(sl, owner);
        proj.setPos(at.x, at.y, at.z);
        proj.setDamage(10.0f);
        proj.setDeltaMovement(new Vec3(1.0, 0.0, 0.0));
        sl.addFreshEntity(proj);
        return proj;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void mirrorLensSwapGivesOldLensBack(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS)) return;
        BlockPos pMirror = new BlockPos(2, 2, 2);
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RAItems.SPLIT_LENS.get(), 2));
        helper.useBlock(pMirror, player);
        if (mirror.getLensMode() != WardMirrorBlockEntity.LensMode.SPLIT || !mirror.getLens().is(RAItems.SPLIT_LENS.get())) {
            helper.fail("Split lens was not slotted");
            return;
        }
        if (player.getMainHandItem().getCount() != 1) {
            helper.fail("Slotting a lens must take exactly one; hand has " + player.getMainHandItem().getCount());
            return;
        }
        // Using the same lens again must not take a second one.
        helper.useBlock(pMirror, player);
        if (player.getMainHandItem().getCount() != 1) {
            helper.fail("Same lens again must not be consumed");
            return;
        }

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RAItems.OVERCHARGE_LENS.get()));
        helper.useBlock(pMirror, player);
        if (mirror.getLensMode() != WardMirrorBlockEntity.LensMode.OVERCHARGE) {
            helper.fail("Overcharge lens was not slotted");
            return;
        }
        // The hand's last split lens was replaced above, so the only split lens left is the one given back.
        if (player.getInventory().countItem(RAItems.SPLIT_LENS.get()) != 1) {
            helper.fail("Swapped-out split lens must come back; player holds "
                    + player.getInventory().countItem(RAItems.SPLIT_LENS.get()));
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void brokenMirrorDropsItsLens(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS)) return;
        BlockPos pMirror = new BlockPos(2, 2, 2);
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        mirror.swapLens(new ItemStack(RAItems.OVERCHARGE_LENS.get()));
        helper.destroyBlock(pMirror);
        helper.assertItemEntityPresent(RAItems.OVERCHARGE_LENS.get(), pMirror, 2.0);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void unlinkedMirrorBouncesOnlyHandCastsForFree(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS)) return;
        BlockPos pMirror = new BlockPos(5, 2, 5);
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        ServerLevel sl = helper.getLevel();
        Vec3 c = Vec3.atCenterOf(helper.absolutePos(pMirror));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);

        if (!mirror.interceptProjectile(sl, shotAt(sl, c, player))) {
            helper.fail("Unlinked mirror should bounce a player's hand cast for free");
            return;
        }
        FireboltProjectile ownerless = shotAt(sl, c, null);
        ownerless.getPersistentData().putBoolean(WardMirrorBlockEntity.TAG_ARRAY_SHOT, true);
        if (mirror.interceptProjectile(sl, ownerless)) {
            helper.fail("Unlinked mirror must not bounce an array shot for free");
            return;
        }
        FireboltProjectile allyShot = shotAt(sl, c, player);
        allyShot.getPersistentData().putBoolean(WardMirrorBlockEntity.TAG_ARRAY_SHOT, true);
        if (mirror.interceptProjectile(sl, allyShot)) {
            helper.fail("A player-owned array shot is not a hand cast and must not bounce for free");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void linkedMirrorAlwaysPaysFromItsWell(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pMirror = new BlockPos(5, 2, 5);
        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());
        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        mirror.setLinkedWellPos(helper.absolutePos(pWell));
        ServerLevel sl = helper.getLevel();
        Vec3 c = Vec3.atCenterOf(helper.absolutePos(pMirror));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);

        if (mirror.interceptProjectile(sl, shotAt(sl, c, player))) {
            helper.fail("A mirror linked to an empty well must not bounce a hand cast for free");
            return;
        }
        well.addMana(15f);
        if (!mirror.interceptProjectile(sl, shotAt(sl, c, player))) {
            helper.fail("A mirror linked to a well with mana should bounce a hand cast");
            return;
        }
        if (Math.abs(well.getStoredMana() - 5f) > 0.01f) {
            helper.fail("Redirect should cost 10 well mana; well holds " + well.getStoredMana());
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void splitCopiesKeepSpellState(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pMirror = new BlockPos(5, 2, 5);
        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());
        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        well.addMana(500f);
        mirror.setLinkedWellPos(helper.absolutePos(pWell));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
        ServerLevel sl = helper.getLevel();
        FireboltProjectile proj = shotAt(sl, Vec3.atCenterOf(helper.absolutePos(pMirror)), null);
        proj.getPersistentData().putString("runicarrays_spell", "irons_spellbooks:firebolt");
        proj.getPersistentData().putBoolean(WardMirrorBlockEntity.TAG_ARRAY_SHOT, true);

        if (!mirror.interceptProjectile(sl, proj)) {
            helper.fail("Split mirror should intercept");
            return;
        }
        List<FireboltProjectile> all = sl.getEntitiesOfClass(FireboltProjectile.class, new AABB(helper.absolutePos(pMirror)).inflate(4.0));
        if (all.size() != 3) {
            helper.fail("Expected 3 shots after split, got " + all.size());
            return;
        }
        for (FireboltProjectile shot : all) {
            if (!"irons_spellbooks:firebolt".equals(shot.getPersistentData().getString("runicarrays_spell"))
                    || !shot.getPersistentData().getBoolean(WardMirrorBlockEntity.TAG_ARRAY_SHOT)) {
                helper.fail("A split copy lost its spell tags");
                return;
            }
            if (Math.abs(shot.getDamage() - 6.0f) > 0.01f) {
                helper.fail("Split shots should deal 60% damage; got " + shot.getDamage());
                return;
            }
            if (shot != proj && shot.getUUID().equals(proj.getUUID())) {
                helper.fail("A split copy reused the original's UUID");
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void arrayShotsSpareOwnersPets(GameTestHelper helper) {
        ServerLevel sl = helper.getLevel();
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        Wolf wolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 2, 2));
        wolf.setTame(true, false);
        wolf.setOwnerUUID(owner.getUUID());
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 2, 5));

        if (!ArrayCasterEntity.sparesFor(sl, owner.getUUID(), owner)) {
            helper.fail("An array must spare its owner");
            return;
        }
        FireboltProjectile shot = shotAt(sl, Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 4, 3))), null);
        shot.getPersistentData().putUUID(ArrayCasterEntity.TAG_ARRAY_OWNER, owner.getUUID());
        float wolfHp = wolf.getHealth();
        wolf.hurt(sl.damageSources().thrown(shot, null), 4f);
        if (wolf.getHealth() < wolfHp) {
            helper.fail("Array shot hurt the owner's pet");
            return;
        }
        float zHp = zombie.getHealth();
        zombie.hurt(sl.damageSources().thrown(shot, null), 4f);
        if (zombie.getHealth() >= zHp) {
            helper.fail("Array shot should still hurt hostiles");
            return;
        }
        helper.succeed();
    }
}
