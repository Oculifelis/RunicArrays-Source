package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.HeldCast;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity.TriggerMode;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.entity.spells.AbstractConeProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Held spells: they burn while wanted, cost mana the whole time and leave nothing behind when they stop. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class HeldCastTests {
    private static final BlockPos AT = new BlockPos(2, 2, 2);
    private static final BlockPos WELL = new BlockPos(0, 2, 0);
    private static final BlockPos POWER = new BlockPos(3, 2, 2);

    private static SpellCircleNodeBlockEntity circle(GameTestHelper h, AbstractSpell spell, TriggerMode mode, float mana) {
        h.setBlock(AT, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity circle = h.getBlockEntity(AT);
        circle.setSpellDirect(spell.getSpellResource(), 1);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        for (int i = 0; i < 8 && circle.getTriggerMode() != mode; i++) circle.cycleTriggerMode(player);
        h.assertTrue(circle.getTriggerMode() == mode, "The circle must reach " + mode);
        circle.setLinkedWellPos(h.absolutePos(WELL));
        well(h, mana);
        return circle;
    }

    private static ArcaneWellBlockEntity well(GameTestHelper h, float mana) {
        h.setBlock(WELL, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        well.addMana(mana);
        return well;
    }

    private static AABB near(GameTestHelper h) { return new AABB(h.absolutePos(AT)).inflate(5); }
    private static int casters(GameTestHelper h) { return h.getLevel().getEntitiesOfClass(ArrayCasterEntity.class, near(h)).size(); }
    private static int flames(GameTestHelper h) { return h.getLevel().getEntitiesOfClass(AbstractConeProjectile.class, near(h)).size(); }

    /** Redstone on: one caster, one flame, mana going down on the half second. Redstone off: all of it gone at once. */
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void circleBurnsWhilePowered(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell spell = SpellRegistry.CONE_OF_COLD_SPELL.get();
        circle(h, spell, TriggerMode.REDSTONE, 1000);
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        h.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        // 115 ticks is past one full Iron's cast (100), so the burn has been renewed once
        h.runAfterDelay(115, () -> {
            h.assertTrue(casters(h) == 1 && flames(h) == 1, "One caster and one flame must burn, got " + casters(h) + " and " + flames(h));
            float spent = 1000 - well.getStoredMana();
            float step = HeldCast.stepCost(spell, 1);
            h.assertTrue(spent >= step * 11 && spent <= step * 13, "The well must pay about 12 half seconds of " + step + ", paid " + spent);
            h.setBlock(POWER, Blocks.AIR);
            h.runAfterDelay(3, () -> {
                float left = well.getStoredMana();
                h.assertTrue(casters(h) == 0 && flames(h) == 0, "Nothing may stay behind, got " + casters(h) + " and " + flames(h));
                h.runAfterDelay(20, () -> {
                    h.assertTrue(well.getStoredMana() == left && casters(h) == 0, "A stopped circle must cost nothing");
                    h.succeed();
                });
            });
        });
    }

    /** Breaking a burning circle takes the caster and the flame with it. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void brokenCircleLeavesNothing(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        circle(h, SpellRegistry.POISON_BREATH_SPELL.get(), TriggerMode.REDSTONE, 1000);
        h.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(15, () -> {
            h.assertTrue(casters(h) == 1, "The circle must be burning first");
            h.setBlock(AT, Blocks.AIR);
            h.runAfterDelay(2, () -> {
                h.assertTrue(casters(h) == 0 && flames(h) == 0, "A broken circle must leave nothing");
                h.succeed();
            });
        });
    }

    /** A caster no block looks after (an unload, a crash) removes itself and its flame, and is never written to disk. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void forgottenCasterRemovesItself(GameTestHelper h) {
        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(h.getLevel());
        boolean on = caster.startHolding(h.getLevel(), h.absoluteVec(new Vec3(2.5, 3, 2.5)), new Vec3(1, 0, 0),
                SpellRegistry.CONE_OF_COLD_SPELL.get(), 1, null);
        h.assertTrue(on && caster.isHolding() && flames(h) == 1, "The caster must hold the spell first");
        h.assertTrue(!caster.shouldBeSaved(), "A hidden caster must never be saved");
        h.assertTrue(!caster.blocksBuilding && caster.isIgnoringBlockTriggers(), "A hidden caster must not refuse blocks or press plates");
        h.runAfterDelay(8, () -> {
            h.assertTrue(caster.isRemoved() && flames(h) == 0, "A forgotten caster must remove itself and its flame");
            h.succeed();
        });
    }

    /** A well with one half second in it burns one half second. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void emptyWellPutsItOut(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell spell = SpellRegistry.CONE_OF_COLD_SPELL.get();
        circle(h, spell, TriggerMode.REDSTONE, HeldCast.stepCost(spell, 1) * 1.5f);
        h.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(6, () -> h.assertTrue(casters(h) == 1, "It must burn while there is mana"));
        h.runAfterDelay(30, () -> {
            h.assertTrue(casters(h) == 0 && flames(h) == 0, "An empty well must put it out");
            h.succeed();
        });
    }

    /** A pylon burns a zombie it can see, counts as its owner's, spares the owner in the flame, and stops with no target. */
    @GameTest(template = "empty", timeoutTicks = 140)
    public static void pylonBurnsWhatItSees(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pos = new BlockPos(1, 2, 1);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
        pylon.setImprintedSpellDirect(SpellRegistry.CONE_OF_COLD_SPELL.get().getSpellResource(), 1);
        well(h, 1000);
        pylon.setLinkedWellPos(h.absolutePos(WELL));
        ServerPlayer owner = TestPlayers.join(h, GameType.SURVIVAL, new Vec3(3.2, 2, 1.5));
        pylon.setOwnerUuid(owner.getUUID());
        for (int x = 0; x < 5; x++) h.setBlock(new BlockPos(x, 1, 1), Blocks.STONE);
        // A player who just joined cannot be hurt for 60 ticks, which would hide a flame that burns its owner
        h.runAfterDelay(70, () -> burnBeside(h, pylon, owner));
    }

    private static void burnBeside(GameTestHelper h, SpellPylonBlockEntity pylon, ServerPlayer owner) {
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(3, 2, 1));
        float mine = owner.getHealth();
        h.runAfterDelay(30, () -> {
            boolean hurt = zombie.getHealth() < zombie.getMaxHealth();
            boolean credit = zombie.getKillCredit() == owner;
            boolean spared = owner.getHealth() == mine;
            boolean canBeHurt = owner.hurt(h.getLevel().damageSources().generic(), 1f);
            boolean lit = pylon.isBurning();
            zombie.discard();
            TestPlayers.leave(h, owner);
            h.assertTrue(lit && hurt, "The pylon must burn the zombie, burning=" + lit + " hurt=" + hurt);
            h.assertTrue(credit, "The hit must count as the owner's");
            h.assertTrue(canBeHurt, "The owner must be open to damage, or being spared proves nothing");
            h.assertTrue(spared, "The owner must not be hurt");
            h.runAfterDelay(12, () -> {
                h.assertTrue(!pylon.isBurning() && casters(h) == 0 && flames(h) == 0, "With no target the flame must stop");
                h.succeed();
            });
        });
    }

    /** A wall between a pylon and its target: no flame and no mana spent. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void pylonWaitsBehindAWall(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pos = new BlockPos(1, 2, 1);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
        pylon.setImprintedSpellDirect(SpellRegistry.CONE_OF_COLD_SPELL.get().getSpellResource(), 1);
        ArcaneWellBlockEntity well = well(h, 1000);
        pylon.setLinkedWellPos(h.absolutePos(WELL));
        for (int y = 2; y < 6; y++) for (int z = 0; z < 4; z++) h.setBlock(new BlockPos(2, y, z), Blocks.STONE);
        h.setBlock(new BlockPos(4, 1, 1), Blocks.STONE);
        h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(4, 2, 1));
        h.runAfterDelay(20, () -> {
            h.assertTrue(!pylon.isBurning() && well.getStoredMana() == 1000f, "A pylon must not burn a wall");
            h.succeed();
        });
    }

    /** heldCastsPerArea holds: the next circle stays dark and pays nothing. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "heldLimit")
    public static void areaLimitHolds(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        int was = RAConfig.HELD_CASTS_PER_AREA.get();
        RAConfig.HELD_CASTS_PER_AREA.set(1);
        circle(h, SpellRegistry.CONE_OF_COLD_SPELL.get(), TriggerMode.REDSTONE, 1000);
        BlockPos second = new BlockPos(4, 2, 2);
        h.setBlock(second, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity other = h.getBlockEntity(second);
        other.setSpellDirect(SpellRegistry.CONE_OF_COLD_SPELL.get().getSpellResource(), 1);
        for (int i = 0; i < 8 && other.getTriggerMode() != TriggerMode.REDSTONE; i++) other.cycleTriggerMode(h.makeMockPlayer(GameType.SURVIVAL));
        other.setLinkedWellPos(h.absolutePos(WELL));
        h.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(25, () -> {
            int lit = casters(h);
            RAConfig.HELD_CASTS_PER_AREA.set(was);
            h.assertTrue(lit == 1, "Only one held spell may burn here, got " + lit);
            h.succeed();
        });
    }

    /** What is on the list, what is left off it, and the heldCasts switch. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void heldListAndSwitch(GameTestHelper h) {
        for (var spell : java.util.List.of(SpellRegistry.FIRE_BREATH_SPELL.get(), SpellRegistry.CONE_OF_COLD_SPELL.get(),
                SpellRegistry.POISON_BREATH_SPELL.get(), SpellRegistry.ELECTROCUTE_SPELL.get(), SpellRegistry.DRAGON_BREATH_SPELL.get())) {
            h.assertTrue(ArraySpells.held(spell), spell.getSpellId() + " must be a held spell");
        }
        h.assertTrue(!ArraySpells.held(SpellRegistry.RAY_OF_SIPHONING_SPELL.get()), "Ray of Siphoning needs a body");
        h.assertTrue(!ArraySpells.held(SpellRegistry.TELEKINESIS_SPELL.get()), "Telekinesis needs a player");
        h.assertTrue(!ArraySpells.held(SpellRegistry.FIREBOLT_SPELL.get()), "Firebolt is not a held spell");
        try {
            RAConfig.HELD_CASTS.set(false);
            h.assertTrue(!ArraySpells.circleTakes(SpellRegistry.FIRE_BREATH_SPELL.get()) && !ArraySpells.pylonTakes(SpellRegistry.FIRE_BREATH_SPELL.get()),
                    "With heldCasts off nothing may take Fire Breath");
        } finally {
            RAConfig.HELD_CASTS.set(true);
        }
        h.succeed();
    }

    /** A held spell loaded while the last spell still rests answers a chain pulse once that wait is over. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void waitRunsOutUnderAHeldSpell(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell bolt = SpellRegistry.FIREBOLT_SPELL.get();
        SpellCircleNodeBlockEntity circle = circle(h, bolt, TriggerMode.CHAIN_ONLY, 1000);
        h.assertTrue(circle.triggerFromChain(4, null), "The first spell must fire");
        circle.setSpellDirect(SpellRegistry.CONE_OF_COLD_SPELL.get().getSpellResource(), 1);
        h.assertTrue(!circle.triggerFromChain(4, null), "The wait must hold at first");
        int wait = Math.max(20, (int) (Math.max(20, bolt.getSpellCooldown()) * RAConfig.COOLDOWN_MULTIPLIER.get()
                * dev.oculifelis.runicarrays.data.RADataReload.getSpellBehavior(bolt.getSpellResource()).cooldownMultiplier()));
        h.runAfterDelay(wait + 5, () -> {
            h.assertTrue(circle.triggerFromChain(4, null), "After the wait a pulse must light the held spell");
            h.succeed();
        });
    }

    /** A held spell lit by a chain pulse passes on what that pulse had left, not a fresh chain. */
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void heldSpellSpendsAHop(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        AbstractSpell spell = SpellRegistry.CONE_OF_COLD_SPELL.get();
        SpellCircleNodeBlockEntity first = circle(h, spell, TriggerMode.CHAIN_ONLY, 1000);
        BlockPos next = new BlockPos(0, 2, 4);
        h.setBlock(next, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity second = h.getBlockEntity(next);
        second.setSpellDirect(spell.getSpellResource(), 1);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        for (int i = 0; i < 8 && second.getTriggerMode() != TriggerMode.CHAIN_ONLY; i++) second.cycleTriggerMode(player);
        second.setLinkedWellPos(h.absolutePos(WELL));
        first.setChainTargetPos(h.absolutePos(next));
        h.assertTrue(first.triggerFromChain(1, null), "The pulse must light the first circle");
        h.runAfterDelay(20, () -> h.assertTrue(first.isBurning() && !second.isBurning(), "A pulse with one hop must stop at the first circle"));
        h.runAfterDelay(60, () -> h.assertTrue(!first.isBurning() && first.triggerFromChain(2, null), "The first circle must light again"));
        h.runAfterDelay(80, () -> {
            h.assertTrue(first.isBurning() && second.isBurning(), "A pulse with two hops must reach the second circle");
            h.succeed();
        });
    }
}
