package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.config.RAFeatures;

import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Owner mana, kill credit, well owner aura and ribbon, potion fuel, trickle blocks, ally pocket arrays, mirror beams. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class FeatureTests {
    private static final BlockPos A = new BlockPos(2, 2, 2);
    private static final BlockPos B = new BlockPos(4, 2, 2);

    /** A server player that is in the player list, so owner lookups find it. */
    private static ServerPlayer owner(GameTestHelper h, BlockPos at) {
        ServerPlayer p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "OwnerPlayer"));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(at));
        p.moveTo(c.x, c.y, c.z);
        h.getLevel().addNewPlayer(p);
        return p;
    }

    private static void leave(GameTestHelper h, ServerPlayer p) {
        p.discard();
    }

    @GameTest(template = "empty")
    public static void pylonDrawsOwnerManaWhenWellIsDry(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS)) return;
        ServerPlayer p = owner(h, new BlockPos(2, 2, 6));
        h.setBlock(B, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity py = FeatureGate.blockEntity(h, B);
        py.setOwnerUuid(p.getUUID());
        py.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);
        MagicData data = MagicData.getPlayerMagicData(p);
        data.setMana(200);
        Vec3 aim = Vec3.atCenterOf(h.absolutePos(new BlockPos(4, 3, 8)));
        h.assertTrue(py.castSpellAt(h.getLevel(), aim, null, 4), "Pylon with no well must cast on its owner's mana");
        h.assertTrue(data.getMana() < 200, "Owner mana must pay the cast");
        float left = data.getMana();
        p.moveTo(p.getX() + 200, p.getY(), p.getZ());
        h.assertTrue(!py.castSpellAt(h.getLevel(), aim, null, 4) && data.getMana() == left,
                "An owner out of range must not pay");
        leave(h, p);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void arrayKillsCreditOwner(GameTestHelper h) {
        ServerPlayer p = owner(h, new BlockPos(1, 2, 1));
        Zombie z = h.spawn(EntityType.ZOMBIE, new BlockPos(4, 2, 4));
        var arrow = EntityType.ARROW.create(h.getLevel());
        arrow.getPersistentData().putUUID(ArrayCasterEntity.TAG_ARRAY_OWNER, p.getUUID());
        z.hurt(h.getLevel().damageSources().arrow(arrow, null), 2f);
        h.assertTrue(z.getKillCredit() == p, "An array hit must count as the owner's hit for XP and loot");
        leave(h, p);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void wellAuraIsOwnerOnlyAndShowsRibbon(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.ARCANE_WELLS)) return;
        h.setBlock(A, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, A);
        ServerPlayer p = owner(h, new BlockPos(3, 2, 2));
        p.setShiftKeyDown(true);
        MagicData.getPlayerMagicData(p).setMana(300);
        well.setOwnerUuid(UUID.randomUUID());
        h.runAfterDelay(25, () -> {
            h.assertTrue(well.getStoredMana() == 0, "Another player's well must ignore a sneaking stranger");
            well.setOwnerUuid(p.getUUID());
        });
        h.runAfterDelay(50, () -> {
            h.assertTrue(well.getStoredMana() > 0, "The owner's sneak aura must fill the well");
            h.assertTrue(well.getClientChannelEntity() == p.getId(), "The ribbon must run to the owner while channelling");
            leave(h, p);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void manaPotionFuelsWellAndReturnsBottle(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.ARCANE_WELLS)) return;
        h.setBlock(A, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, A);
        var p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "FuelPlayer"));
        var potion = BuiltInRegistries.POTION.getOptional(new ResourceLocation("irons_spellbooks:instant_mana_one"));
        if (potion.isEmpty()) { h.fail("Iron's mana potion is missing"); return; }
        p.setItemInHand(InteractionHand.MAIN_HAND, PotionUtils.setPotion(new ItemStack(Items.POTION), potion.get()));
        var abs = h.absolutePos(A);
        p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
        h.assertTrue(well.getStoredMana() == 200, "Instant Mana I must add 200 well mana, got " + well.getStoredMana());
        h.assertTrue(p.getInventory().countItem(Items.GLASS_BOTTLE) == 1, "The empty bottle must come back");
        var ink = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("irons_spellbooks:common_ink")));
        p.setItemInHand(InteractionHand.MAIN_HAND, ink);
        p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
        h.assertTrue(well.getStoredMana() > 200 && ink.isEmpty(), "Ink must fuel the well");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cryingObsidianTricklesMana(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.ARCANE_WELLS)) return;
        h.setBlock(A.below(), net.minecraft.world.level.block.Blocks.CRYING_OBSIDIAN);
        h.setBlock(A, RABlocks.ARCANE_WELL.get());
        h.setBlock(B, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity fed = FeatureGate.blockEntity(h, A);
        ArcaneWellBlockEntity plain = FeatureGate.blockEntity(h, B);
        h.runAfterDelay(45, () -> {
            h.assertTrue(fed.getStoredMana() > 0, "A well on Crying Obsidian must gain mana; below is "
                    + h.getBlockState(A.below()) + ", trickle " + dev.oculifelis.runicarrays.data.RADataReload.getWellTrickle(h.getBlockState(A.below())));
            h.assertTrue(plain.getStoredMana() == 0, "A well on plain ground must not");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void pocketArrayHealsOwner(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        ServerPlayer p = owner(h, new BlockPos(2, 2, 5));
        p.setHealth(6);
        h.setBlock(A, RABlocks.POCKET_ARRAY_MARKER.get());
        PocketArrayMarkerBlockEntity marker = FeatureGate.blockEntity(h, A);
        marker.configure(new ResourceLocation("irons_spellbooks:blessing_of_life"), 3, p.getUUID(), 5);
        h.runAfterDelay(30, () -> {
            h.assertTrue(p.getHealth() > 6, "A pocket array with Blessing of Life must heal its owner");
            leave(h, p);
            h.succeed();
        });
    }

    private static boolean castBeamAtMirror(GameTestHelper h, BlockPos mirrorPos) {
        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(h.getLevel());
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 2, 2)));
        Vec3 to = Vec3.atCenterOf(h.absolutePos(mirrorPos));
        return caster.castAt(h.getLevel(), from, to.subtract(from), SpellRegistry.getSpell(
                new ResourceLocation("irons_spellbooks:eldritch_blast")), 1, null);
    }

    @GameTest(template = "empty")
    public static void mirrorTurnsBeamSpells(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos wellPos = new BlockPos(1, 2, 5);
        BlockPos mirrorPos = new BlockPos(5, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, wellPos);
        WardMirrorBlockEntity mirror = FeatureGate.blockEntity(h, mirrorPos);
        well.addMana(500);
        mirror.setLinkedWellPos(h.absolutePos(wellPos));
        h.assertTrue(castBeamAtMirror(h, mirrorPos), "Eldritch Blast must cast");
        h.assertTrue(well.getStoredMana() == 490, "A Redirect beam must cost the well 10 mana, left " + well.getStoredMana());
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
        int before = h.getLevel().getEntitiesOfClass(ArrayCasterEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(mirrorPos)).inflate(4)).size();
        h.assertTrue(castBeamAtMirror(h, mirrorPos), "Eldritch Blast must cast again");
        int after = h.getLevel().getEntitiesOfClass(ArrayCasterEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(mirrorPos)).inflate(4)).size();
        h.assertTrue(well.getStoredMana() == 445, "A Split beam must cost 45, left " + well.getStoredMana());
        h.assertTrue(after - before >= 4, "Split must recast three rays, casters added " + (after - before));
        well.consumeMana(well.getStoredMana());
        mirror.setLinkedWellPos(null);
        h.assertTrue(castBeamAtMirror(h, mirrorPos), "Eldritch Blast must cast a third time");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ArrayCasterEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(mirrorPos)).inflate(4)).size() == after + 1,
                "An unlinked mirror must not turn an array's beam for free");
        h.succeed();
    }
}
