package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ArrayShape;
import dev.oculifelis.runicarrays.block.entity.GrandStrike;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.data.GrandShape;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAItems;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** The Grand Array: finding shapes, charging, sharing mana, firing, and what stops it. Each test runs alone, the shapes are wide. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class GrandArrayTests {
    private static final BlockPos KEY = new BlockPos(2, 2, 2);
    private static final Vec3 ON = new Vec3(2.5, 2.75, 2.5);
    private static final BlockPos WELL = new BlockPos(2, 2, 4);

    private static GrandShape shape(String name) { return RADataReload.grandShape(dev.oculifelis.runicarrays.RunicArraysMod.id(name)); }

    /** Any size and turn of a triangle, square or hexagon, each corner on its nearest block, is found. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void shapesAtAnyTurn(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS)) return;
        BlockPos middle = new BlockPos(100, 64, -100);
        for (String name : List.of("triangle", "square", "hexagon")) {
            GrandShape s = shape(name);
            h.assertTrue(s != null, "Shape file missing: " + name);
            for (double r = s.minRadius(); r <= s.maxRadius(); r += 0.5) {
                for (int deg = 0; deg < 360 / s.circles(); deg += 3) {
                    List<BlockPos> put = new ArrayList<>();
                    for (int k = 0; k < s.circles(); k++) {
                        double a = Math.toRadians(deg + 360.0 * k / s.circles());
                        put.add(middle.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r)));
                    }
                    List<BlockPos> got = ArrayShape.find(middle, put, s.circles(), s.minRadius(), s.maxRadius(), s.tolerance());
                    h.assertTrue(got != null && got.size() == s.circles(), name + " not found at radius " + r + " turned " + deg);
                }
            }
        }
        List<BlockPos> bent = List.of(middle.offset(5, 0, 0), middle.offset(0, 0, 5), middle.offset(-5, 0, 0));
        h.assertTrue(ArrayShape.find(middle, bent, 3, 3, 8, 0.8) == null, "Three corners of a square are no triangle");
        List<BlockPos> uneven = List.of(middle.offset(4, 0, 0), middle.offset(0, 0, 4), middle.offset(-7, 0, 0), middle.offset(0, 0, -4));
        h.assertTrue(ArrayShape.find(middle, uneven, 4, 3, 8, 0.8) == null, "A pulled-out corner breaks the square");
        h.succeed();
    }

    private static ArrayKeystoneBlockEntity build(GameTestHelper h, AbstractSpell spell, float mana) {
        h.setBlock(KEY, RABlocks.ARRAY_KEYSTONE.get());
        for (int[] p : new int[][]{{3, 3}, {3, -3}, {-3, -3}, {-3, 3}}) h.setBlock(KEY.offset(p[0], 0, p[1]), RABlocks.SPELL_CIRCLE_NODE.get());
        ArrayKeystoneBlockEntity key = h.getBlockEntity(KEY);
        key.setSpellDirect(spell.getSpellResource(), 1);
        if (mana > 0) {
            h.setBlock(WELL, RABlocks.ARCANE_WELL.get());
            ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
            well.addMana(mana);
            key.setLinkedWellPos(h.absolutePos(WELL));
        }
        return key;
    }

    private static void clear(GameTestHelper h) {
        for (int[] p : new int[][]{{3, 3}, {3, -3}, {-3, -3}, {-3, 3}}) h.setBlock(KEY.offset(p[0], 0, p[1]), Blocks.AIR);
        for (int x = -3; x <= 3; x++) for (int z = 5; z <= 9; z++) h.setBlock(KEY.offset(x, -1, z), Blocks.AIR);
    }

    /** Ground to aim at, 5 to 9 blocks south, and the player looking at it from the Keystone. */
    private static ServerPlayer aimer(GameTestHelper h) {
        for (int x = -3; x <= 3; x++) for (int z = 5; z <= 9; z++) h.setBlock(KEY.offset(x, -1, z), Blocks.STONE);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        p.setXRot(18f);
        p.setYRot(0f);
        p.setYHeadRot(0f);
        MagicData.getPlayerMagicData(p).setMana(0);
        return p;
    }

    private static void holdFor(GameTestHelper h, ArrayKeystoneBlockEntity key, ServerPlayer p, int from, int to) {
        for (int t = from; t <= to; t += 5) h.runAfterDelay(t, () -> key.hold(p));
    }

    /** The square is found, charges from the well, fires where the player looks, and then rests, the player too. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "grandFire")
    public static void squareChargesAndFires(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell spell = SpellRegistry.FIREBOLT_SPELL.get();
        ArrayKeystoneBlockEntity key = build(h, spell, 2000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = aimer(h);
        h.runAfterDelay(12, () -> {
            h.assertTrue(shape("square").id().equals(key.getShapeId()) && key.getCorners().size() == 4, "The square must be found, got " + key.getShapeId());
            h.assertTrue(GrandStrike.aim(h.getLevel(), h.absolutePos(KEY), p) != null, "The player must have a target in view");
        });
        holdFor(h, key, p, 15, 135);
        h.runAfterDelay(170, () -> {
            float price = key.price(shape("square"), spell), spent = 2000 - well.getStoredMana();
            boolean rests = p.getCooldowns().isOnCooldown(RAItems.ARRAY_KEYSTONE.get());
            int wait = key.getCooldownTicks(), kept = ArrayKeystoneBlockEntity.restLeft(p);
            TestPlayers.leave(h, p);
            clear(h);
            h.assertTrue(Math.abs(spent - price) < 1f, "The well must pay " + price + ", paid " + spent);
            h.assertTrue(wait > 1300 && rests, "Keystone and player must rest, keystone " + wait + " player " + rests);
            h.assertTrue(kept > 1300, "The wait must be in the player's saved data, or a relog skips it, left " + kept);
            h.succeed();
        });
    }

    /** A mod that refuses clicks on the Keystone (a land claim) also stops the held button. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "grandClaim")
    public static void claimStopsTheHold(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        ArrayKeystoneBlockEntity key = build(h, SpellRegistry.FIREBOLT_SPELL.get(), 2000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = aimer(h);
        java.util.function.Consumer<PlayerInteractEvent.RightClickBlock> claim = e -> { if (e.getEntity() == p) e.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerInteractEvent.RightClickBlock.class, claim);
        holdFor(h, key, p, 15, 50);
        h.runAfterDelay(55, () -> {
            NeoForge.EVENT_BUS.unregister(claim);
            float charge = key.getCharge(), left = well.getStoredMana();
            TestPlayers.leave(h, p);
            clear(h);
            h.assertTrue(charge == 0 && left == 2000f, "A refused click must charge nothing, charge " + charge + " well " + left);
            h.succeed();
        });
    }

    /** A place where a claim refuses this player's blocks is no target either, and asking changes nothing there. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void claimIsNoTarget(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        Vec3 at = h.absoluteVec(new Vec3(2.5, 4.5, 2.5));
        java.util.function.Consumer<BlockEvent.EntityPlaceEvent> claim = e -> { if (e.getEntity() == p) e.setCanceled(true); };
        boolean open = ArrayKeystoneBlockEntity.mayStrike(h.getLevel(), p, at);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, BlockEvent.EntityPlaceEvent.class, claim);
        boolean claimed = ArrayKeystoneBlockEntity.mayStrike(h.getLevel(), p, at);
        NeoForge.EVENT_BUS.unregister(claim);
        TestPlayers.leave(h, p);
        h.assertTrue(open && !claimed, "Open ground " + open + ", claimed ground " + claimed);
        h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(at)).isAir(), "Asking must place nothing");
        h.succeed();
    }

    /** A row at a wall stops in front of it. Before, half of it came down in the room behind. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void rowStopsAtAWall(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS)) return;
        BlockPos at = new BlockPos(2, 32, 2);
        for (int y = -1; y <= 6; y++) for (int z = -1; z <= 1; z++) h.setBlock(at.offset(2, y, z), Blocks.STONE);
        Vec3 spot = h.absoluteVec(new Vec3(2.5, 32.1, 2.5)), from = spot.add(0, 0, -20);
        double wall = h.absolutePos(at.offset(2, 0, 0)).getX();
        boolean through = false;
        for (int i = 0; i < 9; i++) through |= GrandStrike.landing(h.getLevel(), shape("square"), from, spot, i, 9).x > wall;
        for (int y = -1; y <= 6; y++) for (int z = -1; z <= 1; z++) h.setBlock(at.offset(2, y, z), Blocks.AIR);
        h.assertTrue(!through, "No cast may land behind the wall");
        h.succeed();
    }

    /** Ice Spikes run along the ground, so the array has to cast them from there to reach anything. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void iceSpikesReachTheTarget(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS)) return;
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var zombie = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(2, 2, 3));
        Vec3 at = zombie.position().add(0, 0.1, 0);
        boolean ok = GrandStrike.cast(h.getLevel(), shape("triangle"), at.add(0, 0, -20), at, SpellRegistry.ICE_SPIKES_SPELL.get(), 1, java.util.UUID.randomUUID());
        int spikes = h.getLevel().getEntitiesOfClass(io.redspace.ironsspellbooks.entity.spells.ice_spike.IceSpikeEntity.class,
                new net.minecraft.world.phys.AABB(at, at).inflate(4)).size();
        zombie.discard();
        h.assertTrue(ok && spikes > 0, "Ice Spikes must rise at the target, cast " + ok + " spikes " + spikes);
        h.succeed();
    }

    /** A level 1 Black Hole opens on the ground under the target. On the target itself it would be too high to pull. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "grand_black_hole")
    public static void blackHoleHurtsTheTarget(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS)) return;
        for (int x = 0; x <= 11; x++) for (int z = 0; z <= 11; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var husk = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.HUSK, new BlockPos(6, 2, 6));
        Vec3 at = husk.position().add(0, 0.1, 0);
        h.assertTrue(GrandStrike.cast(h.getLevel(), shape("triangle"), at.add(0, 0, -20), at, SpellRegistry.BLACK_HOLE_SPELL.get(), 1,
                java.util.UUID.randomUUID()), "The array must cast Black Hole");
        h.succeedWhen(() -> {
            h.assertTrue(husk.getHealth() < husk.getMaxHealth(), "Black Hole must lift and hurt the husk");
            husk.discard();
            h.getLevel().getEntitiesOfClass(io.redspace.ironsspellbooks.entity.spells.black_hole.BlackHole.class,
                    husk.getBoundingBox().inflate(32)).forEach(net.minecraft.world.entity.Entity::discard);
        });
    }

    /** Breaking a circle ends the shape and the charge at once. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "grandBreak")
    public static void brokenCircleEndsIt(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        ArrayKeystoneBlockEntity key = build(h, SpellRegistry.FIREBOLT_SPELL.get(), 2000);
        ServerPlayer p = aimer(h);
        holdFor(h, key, p, 15, 45);
        h.runAfterDelay(48, () -> {
            boolean charging = key.getCharge() > 0;
            h.setBlock(KEY.offset(3, 0, 3), Blocks.AIR);
            boolean gone = key.getCharge() == 0 && key.getCorners().isEmpty();
            TestPlayers.leave(h, p);
            clear(h);
            h.assertTrue(charging, "It must be charging first");
            h.assertTrue(gone, "A broken circle must end the charge at once");
            h.succeed();
        });
    }

    /** Alone and with an empty bar nothing charges. A friend sneaking on a circle pays, a friend who only stands there does not. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "grandFriends")
    public static void friendsPourWhenTheySneak(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS, RAFeatures.SPELL_CIRCLES)) return;
        ArrayKeystoneBlockEntity key = build(h, SpellRegistry.FIREBOLT_SPELL.get(), 0);
        ServerPlayer p = aimer(h);
        ServerPlayer helper = TestPlayers.join(h, GameType.SURVIVAL, new Vec3(5.5, 2.75, 5.5));
        ServerPlayer watcher = TestPlayers.join(h, GameType.SURVIVAL, new Vec3(-0.5, 2.75, -0.5));
        helper.setShiftKeyDown(true);
        for (ServerPlayer each : List.of(helper, watcher)) MagicData.getPlayerMagicData(each).setMana(80);
        holdFor(h, key, p, 15, 40);
        h.runAfterDelay(42, () -> {
            float a = MagicData.getPlayerMagicData(helper).getMana(), b = MagicData.getPlayerMagicData(watcher).getMana(), charge = key.getCharge();
            TestPlayers.leave(h, p, helper, watcher);
            clear(h);
            h.assertTrue(charge > 0, "The friend's mana must charge the array");
            h.assertTrue(a < 80 && b >= 80, "Only the sneaking friend pays, helper " + a + " watcher " + b);
            h.succeed();
        });
    }

    /** The server checks the message: too far away, sneaking, spectating or no target in view never fires. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "grandRules", skyAccess = true)   // the test frame puts a barrier roof over a structure, and that is a fair target
    public static void serverChecksTheHolder(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        ArrayKeystoneBlockEntity key = build(h, SpellRegistry.FIREBOLT_SPELL.get(), 2000);
        ServerPlayer far = TestPlayers.join(h, GameType.SURVIVAL, new Vec3(2.5, 2.75, 5));
        ServerPlayer sneak = TestPlayers.join(h, GameType.SURVIVAL, ON);
        sneak.setShiftKeyDown(true);
        ServerPlayer ghost = TestPlayers.join(h, GameType.SPECTATOR, ON);
        for (ServerPlayer p : List.of(far, sneak, ghost)) holdFor(h, key, p, 15, 50);
        h.runAfterDelay(55, () -> {
            float charge = key.getCharge();
            sneak.setShiftKeyDown(false);
            sneak.setXRot(-89f);
            Vec3 sky = GrandStrike.aim(h.getLevel(), h.absolutePos(KEY), sneak);
            sneak.setXRot(89f);
            Vec3 feet = GrandStrike.aim(h.getLevel(), h.absolutePos(KEY), sneak);
            TestPlayers.leave(h, far, sneak, ghost);
            clear(h);
            h.assertTrue(charge == 0, "Nobody here may charge the array");
            h.assertTrue(sky == null && feet == null, "The sky and the Keystone itself are no targets");
            h.succeed();
        });
    }

    /** The shapes land the way their files say. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void patternsLand(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS)) return;
        Vec3 key = h.absoluteVec(ON).add(0, 30, 0), spot = key.add(0, 0, 20);   // high above every other test's blocks
        GrandShape focus = shape("triangle"), row = shape("square"), rain = shape("hexagon");
        h.assertTrue(focus.pattern() == GrandShape.Pattern.FOCUS && row.pattern() == GrandShape.Pattern.ROW && rain.pattern() == GrandShape.Pattern.RAIN,
                "Triangle, square and hexagon must focus, line up and rain");
        for (int i = 0; i < 6; i++) h.assertTrue(GrandStrike.landing(h.getLevel(), focus, key, spot, i, 6).equals(spot), "Every triangle cast hits one spot");
        Vec3 first = GrandStrike.landing(h.getLevel(), row, key, spot, 0, 9), last = GrandStrike.landing(h.getLevel(), row, key, spot, 8, 9);
        h.assertTrue(Math.abs(Math.abs(first.x - last.x) - row.spread()) < 0.01 && Math.abs(first.z - last.z) < 0.01, "The row must run across the line of fire");
        for (int i = 0; i < 40; i++) {
            Vec3 at = GrandStrike.landing(h.getLevel(), rain, key, spot, i, 40);
            h.assertTrue(Math.hypot(at.x - spot.x, at.z - spot.z) <= rain.spread() + 0.01, "Rain must stay in its patch");
        }
        h.assertTrue(rain.casts() <= RAConfig.GRAND_ARRAY_MAX_CASTS.get(), "The shipped hexagon must fit the default cap");
        h.succeed();
    }
}
