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
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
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
import net.minecraft.world.entity.projectile.Projectile;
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

    /**
     * Whatever a datapack puts in prism_interceptable, a Split lens never copies a shot that could hand back an item:
     * a modded projectile of any registered type is only turned, and so is an Iron's shot with an item in its data.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void splitLensNeverCopiesCarriedItems(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        ServerLevel sl = h.getLevel();
        BlockPos wellPos = new BlockPos(2, 2, 5);
        BlockPos mirrorPos = new BlockPos(2, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(mirrorPos, RABlocks.WARD_MIRROR.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(h, wellPos);
        WardMirrorBlockEntity mirror = FeatureGate.blockEntity(h, mirrorPos);
        mirror.setLinkedWellPos(h.absolutePos(wellPos));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
        Vec3 c = Vec3.atCenterOf(h.absolutePos(mirrorPos));
        AABB area = new AABB(h.absolutePos(mirrorPos)).inflate(4);
        int modded = 0;
        for (EntityType<?> type : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) {
            if (EntityType.getKey(type).getNamespace().equals("minecraft")) continue;
            net.minecraft.world.entity.Entity made;
            try {
                made = type.create(sl);
            } catch (RuntimeException e) {
                continue; // a type that cannot be made without its shooter cannot be copied either
            }
            if (!(made instanceof Projectile shot)) continue;
            boolean magic = shot instanceof AbstractMagicProjectile;
            if (magic) shot.getPersistentData().put("held", new ItemStack(Items.DIAMOND).save(new net.minecraft.nbt.CompoundTag()));
            else modded++;
            well.addMana(500f);
            shot.setPos(c.x, c.y, c.z);
            shot.setDeltaMovement(new Vec3(1, 0, 0));
            h.assertTrue(mirror.interceptProjectile(sl, shot), "The mirror must still turn " + EntityType.getKey(type));
            // The shot itself was never added to the level, so anything found here is a copy.
            List<Projectile> copies = sl.getEntitiesOfClass(Projectile.class, area);
            h.assertTrue(copies.isEmpty(), "A Split lens copied " + EntityType.getKey(type) + " with its item");
            shot.discard();
        }
        h.assertTrue(modded > 0, "No modded projectile was there to try");
        h.succeed();
    }

    /** A modded thrown weapon meets a Split lens: it is turned for the Redirect price, and its item still exists once. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void splitLensLeavesOneCarriedItem(GameTestHelper h) {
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
        AABB area = new AABB(h.absolutePos(mirrorPos)).inflate(4);
        CarrierShot shot = CarrierShot.type.create(sl);
        shot.carried = new ItemStack(Items.HEART_OF_THE_SEA);
        Vec3 c = Vec3.atCenterOf(h.absolutePos(mirrorPos));
        shot.setPos(c.x, c.y, c.z);
        shot.setDeltaMovement(new Vec3(1, 0, 0));
        sl.addFreshEntity(shot);
        h.assertTrue(CarrierShot.count(sl, area, Items.HEART_OF_THE_SEA) == 1, "The test must start with one item");
        h.assertTrue(mirror.interceptProjectile(sl, shot), "The mirror must still turn the shot");
        h.assertTrue(shot.position().distanceTo(c) > 0.5, "The shot must leave from the mirror's face");
        h.assertTrue(Math.abs(well.getStoredMana() - 490f) < 0.01f, "The shot must pay the Redirect price; well " + well.getStoredMana());
        int held = CarrierShot.count(sl, area, Items.HEART_OF_THE_SEA);
        h.assertTrue(held == 1, "After the Split lens " + held + " of the carried item exist");
        CarrierShot.landAll(sl, area);
        int dropped = CarrierShot.count(sl, area, Items.HEART_OF_THE_SEA);
        h.assertTrue(dropped == 1, "After landing " + dropped + " of the carried item exist");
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
        h.assertTrue(mirror.getAimYaw() == 0, "A held item must not turn the mirror");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.useBlock(mirrorPos, player);
        h.assertTrue(mirror.getAimYaw() == 45, "An empty hand must turn the mirror");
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

    /** A monster that joins the world while an array casts is nobody's: only what the spell made carries the owner. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void wildMonstersAreNotAdopted(GameTestHelper h) {
        ServerLevel sl = h.getLevel();
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 2, 3)));
        var wild = EntityType.SILVERFISH.create(sl);
        var cloud = EntityType.AREA_EFFECT_CLOUD.create(sl);
        wild.setNoAi(true);
        wild.setPos(c);
        cloud.setPos(c);
        AbstractSpell spell = new AbstractSpell() {
            @Override public ResourceLocation getSpellResource() { return new ResourceLocation("runicarrays_test", "bystander"); }
            @Override public io.redspace.ironsspellbooks.api.config.DefaultConfig getDefaultConfig() {
                return new io.redspace.ironsspellbooks.api.config.DefaultConfig();
            }
            @Override public io.redspace.ironsspellbooks.api.spells.CastType getCastType() {
                return io.redspace.ironsspellbooks.api.spells.CastType.INSTANT;
            }
            @Override public boolean checkPreCastConditions(Level level, int spellLevel, net.minecraft.world.entity.LivingEntity entity,
                    io.redspace.ironsspellbooks.api.magic.MagicData data) { return true; }
            @Override public int getManaCost(int level) { return 1; }
            @Override public void onServerPreCast(Level level, int spellLevel, net.minecraft.world.entity.LivingEntity entity,
                    io.redspace.ironsspellbooks.api.magic.MagicData data) {}
            @Override public void onCast(Level level, int spellLevel, net.minecraft.world.entity.LivingEntity entity,
                    io.redspace.ironsspellbooks.api.spells.CastSource source, io.redspace.ironsspellbooks.api.magic.MagicData data) {
                level.addFreshEntity(wild);
                level.addFreshEntity(cloud);
            }
            @Override public void onServerCastComplete(Level level, int spellLevel, net.minecraft.world.entity.LivingEntity entity,
                    io.redspace.ironsspellbooks.api.magic.MagicData data, boolean cancelled) {}
        };
        ArrayCasterEntity caster = dev.oculifelis.runicarrays.registry.RAEntities.ARRAY_CASTER.get().create(sl);
        caster.setOwnerUuid(UUID.randomUUID());
        try {
            h.assertTrue(caster.castAt(sl, c.add(0, 1, 0), new Vec3(1, 0, 0), spell, 1, null), "The test spell must cast");
            h.assertTrue(cloud.getPersistentData().hasUUID(ArrayCasterEntity.TAG_ARRAY_OWNER), "What the spell made must know its owner");
            h.assertTrue(!wild.getPersistentData().hasUUID(ArrayCasterEntity.TAG_ARRAY_OWNER),
                    "A silverfish that crawled out of a victim must not carry the array's owner");
        } finally {
            wild.discard();
            cloud.discard();
            caster.discard();
        }
        h.succeed();
    }

    /** On Easy and Hard a second hit within the half second after the first tops the damage up as on Normal. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void quickSecondHitIsEvenOnEveryDifficulty(GameTestHelper h) {
        ServerLevel sl = h.getLevel();
        ArrayCasterEntity caster = dev.oculifelis.runicarrays.registry.RAEntities.ARRAY_CASTER.get().create(sl);
        caster.setOwnerUuid(UUID.randomUUID());
        boolean pvp = sl.getServer().isPvpAllowed();
        net.minecraft.world.Difficulty was = sl.getDifficulty();
        try {
            sl.getServer().setPvpAllowed(true);
            for (net.minecraft.world.Difficulty d : new net.minecraft.world.Difficulty[]{net.minecraft.world.Difficulty.EASY,
                    net.minecraft.world.Difficulty.NORMAL, net.minecraft.world.Difficulty.HARD}) {
                sl.getServer().setDifficulty(d, true);
                var victim = h.makeMockPlayer();
                victim.hurt(sl.damageSources().mobAttack(caster), 6f);
                h.assertTrue(Math.abs(victim.getHealth() - 14f) < 0.01f, "First hit on " + d + " left " + victim.getHealth());
                victim.hurt(sl.damageSources().mobAttack(caster), 10f);
                h.assertTrue(Math.abs(victim.getHealth() - 10f) < 0.01f, "Second hit on " + d + " left " + victim.getHealth());
            }
        } finally {
            sl.getServer().setDifficulty(was, true);
            sl.getServer().setPvpAllowed(pvp);
        }
        h.succeed();
    }
}
