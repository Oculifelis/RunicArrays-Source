package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.DeviceAccess;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity.TriggerMode;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.registry.RABlocks;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Stride circles: who casts, who pays, who is skipped and when a pad refuses to move someone. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class StrideCircleTests {
    private static final BlockPos PAD = new BlockPos(2, 2, 2);
    private static final BlockPos WELL = new BlockPos(0, 2, 0);

    private static SpellCircleNodeBlockEntity pad(GameTestHelper h, AbstractSpell spell, float mana) {
        h.setBlock(PAD, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity pad = h.getBlockEntity(PAD);
        load(h, pad, spell);
        h.setBlock(WELL, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        well.addMana(mana);
        pad.setLinkedWellPos(h.absolutePos(WELL));
        return pad;
    }

    private static void load(GameTestHelper h, SpellCircleNodeBlockEntity pad, AbstractSpell spell) {
        ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.set(scroll, ISpellContainer.createScrollContainer(spell, 1, scroll));
        Player hand = h.makeMockPlayer(GameType.SURVIVAL);
        hand.setItemInHand(InteractionHand.MAIN_HAND, scroll);
        pad.handleInteract(hand, scroll, false);
    }

    private static final Vec3 ON = new Vec3(2.5, 2.75, 2.5);
    private static final Vec3 OFF = new Vec3(4.5, 2.0, 4.5);

    /** A self spell goes into a circle, switches it to Stride and lands on the player who steps on, paid by the well. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void strideCastsOnWhoSteps(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell spell = SpellRegistry.OAKSKIN_SPELL.get();
        SpellCircleNodeBlockEntity pad = pad(h, spell, 1000);
        h.assertTrue(pad.getTriggerMode() == TriggerMode.STRIDE, "A self spell must switch the circle to Stride");
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        float cost = (float) (spell.getManaCost(1) * RAConfig.MANA_COST_MULTIPLIER.get());
        h.runAfterDelay(4, () -> {
            boolean got = p.hasEffect(MobEffectRegistry.OAKSKIN);
            float left = well.getStoredMana();
            p.removeEffect(MobEffectRegistry.OAKSKIN);
            h.runAfterDelay(50, () -> {
                boolean again = p.hasEffect(MobEffectRegistry.OAKSKIN);
                TestPlayers.leave(h, p);
                h.assertTrue(got, "The player on the pad must get Oakskin");
                h.assertTrue(Math.abs(left - (1000 - cost)) < 0.01f, "The well must pay " + cost + ", holds " + left);
                h.assertTrue(!again && well.getStoredMana() == left, "Standing still must not fire the pad again");
                h.succeed();
            });
        });
    }

    /** Stepping off and back on fires the pad again once the spell's own cooldown is over, not before. */
    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void strideWaitsTheSpellsOwnCooldown(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell spell = SpellRegistry.OAKSKIN_SPELL.get();
        int own = spell.getSpellCooldown();
        h.assertTrue(own > 200 && own < 3800, "Oakskin's cooldown does not suit this test: " + own);
        pad(h, spell, 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        float[] paid = new float[1];
        h.runAfterDelay(4, () -> {
            paid[0] = well.getStoredMana();
            TestPlayers.put(h, p, OFF);
        });
        h.runAfterDelay(60, () -> TestPlayers.put(h, p, ON));
        h.runAfterDelay(66, () -> {
            if (paid[0] >= 1000f || well.getStoredMana() != paid[0]) {
                TestPlayers.leave(h, p);
                h.fail("The pad must cast once and then wait " + own + " ticks, the well held " + paid[0] + " and holds " + well.getStoredMana());
            }
            TestPlayers.put(h, p, OFF);
        });
        h.runAfterDelay(own - 20, () -> TestPlayers.put(h, p, ON));
        h.runAfterDelay(own - 14, () -> {
            if (well.getStoredMana() != paid[0]) { TestPlayers.leave(h, p); h.fail("The pad worked before the cooldown was over"); }
            TestPlayers.put(h, p, OFF);
        });
        h.runAfterDelay(own + 15, () -> TestPlayers.put(h, p, ON));
        h.runAfterDelay(own + 21, () -> {
            TestPlayers.leave(h, p);
            h.assertTrue(well.getStoredMana() < paid[0], "The pad must work again after the cooldown");
            h.succeed();
        });
    }

    /** The wait is saved with the pad, and it belongs to the spell: another spell on the same pad works at once. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void strideWaitIsSavedPerSpell(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        SpellCircleNodeBlockEntity pad = pad(h, SpellRegistry.OAKSKIN_SPELL.get(), 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        float[] paid = new float[1];
        h.runAfterDelay(4, () -> {
            paid[0] = well.getStoredMana();
            TestPlayers.put(h, p, OFF);
            var registries = h.getLevel().registryAccess();
            var saved = pad.saveWithoutMetadata(registries);
            h.setBlock(PAD, Blocks.AIR);
            h.setBlock(PAD, RABlocks.SPELL_CIRCLE_NODE.get());
            SpellCircleNodeBlockEntity loaded = h.getBlockEntity(PAD);
            loaded.loadWithComponents(saved, registries);
        });
        h.runAfterDelay(60, () -> TestPlayers.put(h, p, ON));
        h.runAfterDelay(66, () -> {
            if (paid[0] >= 1000f || well.getStoredMana() != paid[0]) {
                TestPlayers.leave(h, p);
                h.fail("A loaded pad must keep the wait, the well held " + paid[0] + " and holds " + well.getStoredMana());
            }
            TestPlayers.put(h, p, OFF);
            SpellCircleNodeBlockEntity loaded = h.getBlockEntity(PAD);
            loaded.setSpellDirect(SpellRegistry.HASTE_SPELL.get().getSpellResource(), 1);
        });
        h.runAfterDelay(72, () -> TestPlayers.put(h, p, ON));
        h.runAfterDelay(78, () -> {
            TestPlayers.leave(h, p);
            h.assertTrue(well.getStoredMana() < paid[0], "Haste must not wait for Oakskin's cooldown");
            h.succeed();
        });
    }

    /** A pad that refused to cast does not hold the player for the spell's whole cooldown. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void strideRetriesSoonAfterRefusal(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        pad(h, SpellRegistry.BURNING_DASH_SPELL.get(), 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        BlockPos ceiling = PAD.above(3);
        h.setBlock(ceiling, Blocks.STONE);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        float[] kept = new float[1];
        h.runAfterDelay(4, () -> {
            kept[0] = well.getStoredMana();
            h.setBlock(ceiling, Blocks.AIR);
            TestPlayers.put(h, p, OFF);
        });
        h.runAfterDelay(60, () -> TestPlayers.put(h, p, ON));
        h.runAfterDelay(66, () -> {
            TestPlayers.leave(h, p);
            h.assertTrue(kept[0] == 1000f, "The low ceiling must stop the pad for free, the well held " + kept[0]);
            h.assertTrue(well.getStoredMana() < 1000f, "The pad must work again soon after a refused cast");
            h.succeed();
        });
    }

    /** Sneaking, flying and spectating players cross a pad untouched, and an empty well casts nothing. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void strideSkips(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        SpellCircleNodeBlockEntity pad = pad(h, SpellRegistry.OAKSKIN_SPELL.get(), 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer sneaker = TestPlayers.join(h, GameType.SURVIVAL, ON);
        sneaker.setShiftKeyDown(true);
        ServerPlayer flyer = TestPlayers.join(h, GameType.SURVIVAL, ON);
        flyer.getAbilities().flying = true;
        ServerPlayer watcher = TestPlayers.join(h, GameType.SPECTATOR, ON);
        h.runAfterDelay(6, () -> {
            float mana = well.getStoredMana();
            boolean any = sneaker.hasEffect(MobEffectRegistry.OAKSKIN) || flyer.hasEffect(MobEffectRegistry.OAKSKIN)
                    || watcher.hasEffect(MobEffectRegistry.OAKSKIN);
            well.consumeMana(mana);
            sneaker.setShiftKeyDown(false);
            boolean fired = pad.strideFire(h.getLevel(), sneaker);
            boolean got = sneaker.hasEffect(MobEffectRegistry.OAKSKIN);
            TestPlayers.leave(h, sneaker, flyer, watcher);
            h.assertTrue(!any && mana == 1000f, "Nobody may be cast on, the well holds " + mana);
            h.assertTrue(!fired && !got, "An empty well must cast nothing");
            h.succeed();
        });
    }

    /** With OWNER access a stranger on the pad gets nothing and costs nothing; the owner is served. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "strideOwner")
    public static void strideFollowsOwnerOnly(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        SpellCircleNodeBlockEntity pad = ownedPad(h, UUID.randomUUID());
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        DeviceAccess.Access was = RAConfig.DEVICE_ACCESS.get();
        RAConfig.DEVICE_ACCESS.set(DeviceAccess.Access.OWNER);
        ServerPlayer stranger = TestPlayers.join(h, GameType.SURVIVAL, ON);
        h.runAfterDelay(6, () -> {
            boolean strangerGot = stranger.hasEffect(MobEffectRegistry.OAKSKIN);
            float before = well.getStoredMana();
            TestPlayers.leave(h, stranger);
            ServerPlayer owner = TestPlayers.join(h, GameType.SURVIVAL, ON);
            pad.setOwnerUuid(owner.getUUID());
            h.runAfterDelay(6, () -> {
                boolean ownerGot = owner.hasEffect(MobEffectRegistry.OAKSKIN);
                RAConfig.DEVICE_ACCESS.set(was);
                TestPlayers.leave(h, owner);
                h.assertTrue(!strangerGot && before == 1000f, "A stranger must get nothing from the pad and cost nothing, well holds " + before);
                h.assertTrue(ownerGot, "The owner must get Oakskin from the same pad");
                h.succeed();
            });
        });
    }

    /** An Oakskin pad with a saved owner, set to Stride, and a well with 1000 mana. */
    private static SpellCircleNodeBlockEntity ownedPad(GameTestHelper h, UUID owner) {
        h.setBlock(PAD, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity pad = h.getBlockEntity(PAD);
        pad.setOwnerUuid(owner);
        pad.setSpellDirect(SpellRegistry.OAKSKIN_SPELL.get().getSpellResource(), 1);
        if (pad.getTriggerMode() != TriggerMode.STRIDE) pad.cycleTriggerMode(h.makeMockPlayer(GameType.SURVIVAL));
        h.assertTrue(pad.getTriggerMode() == TriggerMode.STRIDE, "Stride is the only mode a self spell fits");
        h.setBlock(WELL, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        well.addMana(1000);
        pad.setLinkedWellPos(h.absolutePos(WELL));
        return pad;
    }

    /** Burning Dash refuses under a low ceiling and against a wall, costs nothing then, and pushes in the open. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void strideNeedsRoom(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        SpellCircleNodeBlockEntity pad = pad(h, SpellRegistry.BURNING_DASH_SPELL.get(), 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, OFF);
        TestPlayers.put(h, p, ON);
        BlockPos ceiling = PAD.above(3);
        h.setBlock(ceiling, Blocks.STONE);
        boolean low = pad.strideFire(h.getLevel(), p);
        h.setBlock(ceiling, Blocks.AIR);
        BlockPos wall = PAD.south().above();
        h.setBlock(wall, Blocks.STONE);
        h.setBlock(wall.above(), Blocks.STONE);
        boolean into = pad.strideFire(h.getLevel(), p);
        float kept = well.getStoredMana();
        h.setBlock(wall, Blocks.AIR);
        h.setBlock(wall.above(), Blocks.AIR);
        boolean open = pad.strideFire(h.getLevel(), p);
        Vec3 push = p.getDeltaMovement();
        TestPlayers.leave(h, p);
        h.assertTrue(!low, "A low ceiling must stop the pad");
        h.assertTrue(!into, "A wall in front must stop the pad");
        h.assertTrue(kept == 1000f, "A refused pad must give the mana back, holds " + kept);
        h.assertTrue(open && push.horizontalDistance() > 0.3, "In the open the player must be pushed, got " + push);
        h.succeed();
    }

    /** Only listed spells: Portal, Recall and a plain attack are not stride spells, and Portal cannot be loaded. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void strideListAndBlacklist(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES)) return;
        h.assertTrue(!ArraySpells.stride(SpellRegistry.PORTAL_SPELL.get()), "Portal must stay blocked");
        h.assertTrue(!ArraySpells.stride(SpellRegistry.RECALL_SPELL.get()), "Recall must stay blocked");
        h.assertTrue(!ArraySpells.stride(SpellRegistry.FIREBOLT_SPELL.get()), "Firebolt is not a stride spell");
        for (var spell : java.util.List.of(SpellRegistry.ASCENSION_SPELL.get(), SpellRegistry.BURNING_DASH_SPELL.get(),
                SpellRegistry.BLOOD_STEP_SPELL.get(), SpellRegistry.TELEPORT_SPELL.get(), SpellRegistry.HASTE_SPELL.get())) {
            h.assertTrue(ArraySpells.stride(spell), spell.getSpellId() + " must be a stride spell");
        }
        h.setBlock(PAD, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity pad = h.getBlockEntity(PAD);
        load(h, pad, SpellRegistry.PORTAL_SPELL.get());
        h.assertTrue(pad.getSpellId() == null, "Portal must not load");
        load(h, pad, SpellRegistry.FIREBOLT_SPELL.get());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        for (int i = 0; i < 7; i++) {
            h.assertTrue(pad.getTriggerMode() != TriggerMode.STRIDE, "Firebolt must never reach Stride");
            pad.cycleTriggerMode(player);
        }
        h.succeed();
    }

    /** With strideMode off, a self spell does not load and an existing pad does nothing until it is on again. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "strideOff")
    public static void strideSwitchOff(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        pad(h, SpellRegistry.OAKSKIN_SPELL.get(), 1000);
        boolean was = RAConfig.STRIDE_MODE.get();
        RAConfig.STRIDE_MODE.set(false);
        boolean self = ArraySpells.circleTakes(SpellRegistry.OAKSKIN_SPELL.get());
        boolean bolt = ArraySpells.circleTakes(SpellRegistry.FIREBOLT_SPELL.get());
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        h.runAfterDelay(6, () -> {
            boolean off = p.hasEffect(MobEffectRegistry.OAKSKIN);
            RAConfig.STRIDE_MODE.set(true);
            h.runAfterDelay(6, () -> {
                boolean on = p.hasEffect(MobEffectRegistry.OAKSKIN);
                RAConfig.STRIDE_MODE.set(was);
                TestPlayers.leave(h, p);
                h.assertTrue(!self, "Oakskin must not load with strideMode off");
                h.assertTrue(bolt, "Firebolt must still load");
                h.assertTrue(!off, "A pad set before must do nothing with strideMode off");
                h.assertTrue(on, "The same pad must work once strideMode is on again");
                h.succeed();
            });
        });
    }

    /** Blood Step with lava on the landing spot: no hop, no invisibility and no mana spent. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void refusedTeleportLeavesNothing(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        SpellCircleNodeBlockEntity pad = pad(h, SpellRegistry.BLOOD_STEP_SPELL.get(), 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        ServerPlayer p = TestPlayers.join(h, GameType.SURVIVAL, ON);
        for (int x = 1; x <= 3; x++) for (int y = 2; y <= 8; y++) h.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, 3), Blocks.LAVA);
        boolean fired = pad.strideFire(h.getLevel(), p);
        boolean hidden = p.hasEffect(MobEffectRegistry.TRUE_INVISIBILITY);
        float left = well.getStoredMana();
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, 3), Blocks.AIR);
        boolean again = pad.strideFire(h.getLevel(), p);
        double moved = p.getZ() - h.absoluteVec(ON).z;
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 8; y++) h.setBlock(new BlockPos(x, y, 4), Blocks.AIR);
        TestPlayers.leave(h, p);
        h.assertTrue(!fired && left == 1000f, "Lava must stop the pad for free, fired " + fired + " left " + left);
        h.assertTrue(again && moved > 0.5, "Without the lava it must hop up to the wall, fired " + again + " moved " + moved);
        h.assertTrue(!hidden, "A refused pad must not leave its invisibility on the player");
        h.succeed();
    }
}
