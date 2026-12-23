package dev.oculifelis.runicarrays.test;

import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RABlocks;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Checks for the fixes from the December 17 code review. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class AuditFixTests {

    /** A teammate stays safe while the array's owner is in another dimension. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void teammateSparedWhileOwnerInOtherDimension(GameTestHelper h) {
        if (RAConfig.ALLOW_FRIENDLY_FIRE.get()) {
            h.succeed();
            return;
        }
        ServerLevel here = h.getLevel();
        ServerLevel away = here.getServer().getLevel(Level.NETHER);
        if (away == null) away = here.getServer().getLevel(Level.END);
        if (away == null) {
            h.succeed();   // no second dimension on this test server
            return;
        }
        String tag = Long.toHexString(here.getGameTime() & 0xFFFFFF);
        ServerPlayer owner = new FakePlayer(away, new GameProfile(UUID.randomUUID(), "RaOwner" + tag));
        away.addNewPlayer(owner);
        ServerPlayer mate = new FakePlayer(here, new GameProfile(UUID.randomUUID(), "RaMate" + tag));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2)));
        mate.moveTo(c.x, c.y, c.z);
        here.addNewPlayer(mate);
        var board = here.getScoreboard();
        PlayerTeam team = board.addPlayerTeam("ra_t" + tag);
        board.addPlayerToTeam(owner.getScoreboardName(), team);
        board.addPlayerToTeam(mate.getScoreboardName(), team);
        try {
            h.assertTrue(here.getPlayerByUUID(owner.getUUID()) == null, "The owner must be outside the test level");
            h.assertTrue(ArrayCasterEntity.sparesFor(here, owner.getUUID(), mate),
                    "An array must spare its owner's teammate while the owner is in another dimension");
        } finally {
            board.removePlayerTeam(team);
            owner.discard();
            mate.discard();
        }
        h.succeed();
    }

    /** A pylon pays for its own cast before a mirror bounce can spend the same well. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void pylonPaysBeforeMirrorBounce(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell blast = SpellRegistry.getSpell(new ResourceLocation("irons_spellbooks:eldritch_blast"));
        if (blast == null || blast == SpellRegistry.none()) {
            h.succeed();
            return;
        }
        BlockPos wellPos = new BlockPos(1, 2, 5);
        BlockPos pylonPos = new BlockPos(1, 2, 2);
        BlockPos mirrorPos = new BlockPos(6, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(pylonPos, RABlocks.SPELL_PYLON.get());
        h.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, wellPos);
        SpellPylonBlockEntity pylon = FeatureGate.blockEntity(h, pylonPos);
        WardMirrorBlockEntity mirror = FeatureGate.blockEntity(h, mirrorPos);
        pylon.setLinkedWellPos(h.absolutePos(wellPos));
        mirror.setLinkedWellPos(h.absolutePos(wellPos));
        pylon.setImprintedSpellDirect(blast.getSpellResource(), 1);
        float cost = (float) (blast.getManaCost(1) * RAConfig.MANA_COST_MULTIPLIER.get());
        well.addMana(cost + 5f);   // covers the cast, not the cast plus a 10-mana bounce
        Vec3 aim = Vec3.atCenterOf(h.absolutePos(mirrorPos)).add(0, 0.3, 0);
        h.assertTrue(pylon.castSpellAt(h.getLevel(), aim, null, 4), "Eldritch Blast pylon must cast");
        h.assertTrue(Math.abs(well.getStoredMana() - 5f) < 0.01f,
                "The pylon's cast must be paid first and the bounce refused; well holds " + well.getStoredMana());
        h.succeed();
    }

    /** Tridents are never split, so no copy can return to the owner through Loyalty. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void splitLensNeverCopiesTridents(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        ServerLevel sl = h.getLevel();
        BlockPos wellPos = new BlockPos(2, 2, 5);
        BlockPos mirrorPos = new BlockPos(2, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, wellPos);
        WardMirrorBlockEntity mirror = FeatureGate.blockEntity(h, mirrorPos);
        well.addMana(500f);
        mirror.setLinkedWellPos(h.absolutePos(wellPos));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
        ThrownTrident trident = EntityType.TRIDENT.create(sl);
        Vec3 c = Vec3.atCenterOf(h.absolutePos(mirrorPos));
        trident.setPos(c.x, c.y, c.z);
        trident.setDeltaMovement(new Vec3(1, 0, 0));
        sl.addFreshEntity(trident);
        h.assertTrue(mirror.interceptProjectile(sl, trident), "The mirror must still turn the trident");
        List<ThrownTrident> all = sl.getEntitiesOfClass(ThrownTrident.class, new AABB(h.absolutePos(mirrorPos)).inflate(4));
        h.assertTrue(all.size() == 1, "A Split lens must not copy a trident; found " + all.size());
        h.assertTrue(Math.abs(well.getStoredMana() - 490f) < 0.01f, "The trident must pay the Redirect price; well " + well.getStoredMana());
        h.succeed();
    }

    /** Arrows from a datapack tag follow the 60% Split rule. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void splitArrowsTakeSixtyPercent(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        ServerLevel sl = h.getLevel();
        BlockPos wellPos = new BlockPos(2, 2, 5);
        BlockPos mirrorPos = new BlockPos(2, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, wellPos);
        WardMirrorBlockEntity mirror = FeatureGate.blockEntity(h, mirrorPos);
        well.addMana(500f);
        mirror.setLinkedWellPos(h.absolutePos(wellPos));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
        Arrow arrow = EntityType.ARROW.create(sl);
        arrow.setBaseDamage(2.0);
        Vec3 c = Vec3.atCenterOf(h.absolutePos(mirrorPos));
        arrow.setPos(c.x, c.y, c.z);
        arrow.setDeltaMovement(new Vec3(1, 0, 0));
        sl.addFreshEntity(arrow);
        h.assertTrue(mirror.interceptProjectile(sl, arrow), "The mirror must split the arrow");
        List<Arrow> all = sl.getEntitiesOfClass(Arrow.class, new AABB(h.absolutePos(mirrorPos)).inflate(4));
        h.assertTrue(all.size() == 3, "Split must make three arrows; found " + all.size());
        for (Arrow a : all) {
            h.assertTrue(Math.abs(a.getBaseDamage() - 1.2) < 0.001, "Each split arrow must keep 60% damage; got " + a.getBaseDamage());
            if (a != arrow) h.assertTrue(a.pickup != AbstractArrow.Pickup.ALLOWED, "A split copy must not be pickable");
        }
        h.succeed();
    }

    /** Clicking a mirror with an item in hand keeps that item's use and leaves the aim alone. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void mirrorTurnsOnlyWithEmptyHand(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS)) return;
        BlockPos mirrorPos = new BlockPos(2, 2, 2);
        h.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get());
        WardMirrorBlockEntity mirror = FeatureGate.blockEntity(h, mirrorPos);
        var player = h.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        h.useBlock(mirrorPos, player);
        h.assertTrue(mirror.getYawStep() == 0, "A held item must not turn the mirror");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.useBlock(mirrorPos, player);
        h.assertTrue(mirror.getYawStep() == 1, "An empty hand must turn the mirror");
        h.succeed();
    }

    /** A relay forgets receivers that were removed, frees the slot and charges nothing for an empty pulse. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void relayDropsRemovedReceivers(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.CHAIN_RELAYS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos wellPos = new BlockPos(2, 2, 2);
        BlockPos relayPos = new BlockPos(3, 2, 2);
        BlockPos pylonPos = new BlockPos(5, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(relayPos, RABlocks.CHAIN_RELAY.get());
        h.setBlock(pylonPos, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, wellPos);
        ChainRelayBlockEntity relay = FeatureGate.blockEntity(h, relayPos);
        well.addMana(100f);
        relay.setLinkedWellPos(h.absolutePos(wellPos));
        h.assertTrue(relay.addTarget(h.absolutePos(pylonPos)), "Relay must link the pylon");
        h.setBlock(pylonPos, Blocks.AIR);
        h.assertTrue(!relay.triggerFromChain(4, null), "A relay with no receivers left must not fire");
        h.assertTrue(relay.getTargets().isEmpty(), "The removed pylon's link must be dropped");
        h.assertTrue(well.getStoredMana() == 100f, "An empty pulse must not cost mana; well " + well.getStoredMana());
        h.succeed();
    }

    /** With PvP off on the server an array hurts no player but still hurts mobs. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pvpOffSparesPlayers(GameTestHelper h) {
        ServerLevel sl = h.getLevel();
        ServerPlayer other = new FakePlayer(sl, new GameProfile(UUID.randomUUID(), "RaPvp"));
        var zombie = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        UUID owner = UUID.randomUUID();
        boolean was = sl.getServer().isPvpAllowed();
        try {
            sl.getServer().setPvpAllowed(false);
            h.assertTrue(ArrayCasterEntity.pvpForbids(sl, owner, other), "With PvP off a player must be safe");
            h.assertTrue(!ArrayCasterEntity.pvpForbids(sl, owner, zombie), "Mobs are never safe");
            sl.getServer().setPvpAllowed(true);
            h.assertTrue(!ArrayCasterEntity.pvpForbids(sl, owner, other), "With PvP on a player can be hit");
        } finally {
            sl.getServer().setPvpAllowed(was);
        }
        h.succeed();
    }
}
