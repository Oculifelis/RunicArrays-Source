package dev.oculifelis.runicarrays.test;

import com.google.gson.JsonParser;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity.TriggerMode;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class CircleSpellTests {
    private static final BlockPos CIRCLE = new BlockPos(5, 2, 5);
    private static final BlockPos WELL = new BlockPos(1, 2, 1);
    /** How long one cast gets to reach the zombie. */
    private static final int OBSERVE_TICKS = 200;

    /**
     * One test for each Iron's attack: a zombie stands on a floor circle and takes the spell cast straight up from the
     * plate, then a fresh zombie takes the same spell from the circle itself. Every spell in array_aimed_spells has to
     * reach the second zombie. The CIRCLE_SPELL lines in the log are the table of both casts.
     */
    @GameTestGenerator
    public static List<TestFunction> ironAttacksOnFloorCircle() throws Exception {
        String path = "/data/runicarrays/tags/irons_spellbooks/spells/array_attacks.json";
        List<TestFunction> tests = new ArrayList<>();
        try (var reader = new InputStreamReader(dev.oculifelis.runicarrays.data.ArraySpells.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
            for (var value : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("values")) {
                if (!value.isJsonPrimitive() || !value.getAsString().startsWith("irons_spellbooks:")) continue;
                ResourceLocation spell = ResourceLocation.parse(value.getAsString());
                // A batch each: area spells reach into the plots of tests that run beside them.
                tests.add(new TestFunction("circle_spell_" + spell.getPath(), "circlespelltests." + spell.getPath(),
                        "runicarrays_test:empty", 2 * OBSERVE_TICKS + 20, 0, true, helper -> new Trial(helper, spell).start()));
            }
        }
        return tests;
    }

    /** What a cast did to the zombie. */
    private static final class Outcome {
        boolean paid, hurt, held, effect, moved;

        boolean reached() { return hurt || held || effect; }

        @Override
        public String toString() {
            return (reached() ? "reached" : moved ? "pushed" : "missed")
                    + "[paid=" + paid + " hurt=" + hurt + " held=" + held + " effect=" + effect + " moved=" + moved + "]";
        }
    }

    private static final class Trial {
        private final GameTestHelper helper;
        private final ResourceLocation id;
        private final AbstractSpell spell;
        private final Outcome straight = new Outcome();
        private final Outcome circle = new Outcome();
        private boolean onCircle;
        private boolean done;
        private int age;
        private float mana;
        private Zombie zombie;
        private Vec3 stood;

        Trial(GameTestHelper helper, ResourceLocation id) {
            this.helper = helper;
            this.id = id;
            this.spell = SpellRegistry.getSpell(id);
        }

        void start() {
            if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
            if (!ArraySpells.accepts(spell, false)) {
                helper.fail(id + " is listed as an array attack but circles refuse it");
                return;
            }
            stage();
            helper.onEachTick(this::tick);
        }

        private void stage() {
            clear(helper);
            floor(helper);
            SpellCircleNodeBlockEntity node = circle(helper, CIRCLE, Direction.UP, null);
            helper.assertTrue(node.getTriggerMode() == TriggerMode.STEP, "A new circle must be in Step mode");
            mana = helper.<ArcaneWellBlockEntity>getBlockEntity(WELL).getStoredMana();
            zombie = zombie(helper, CIRCLE);
            // On top of the plate, where a mob really stands. Inside the block, Arrow Volley would start in stone.
            double top = node.getBlockState().getCollisionShape(helper.getLevel(), node.getBlockPos()).max(Direction.Axis.Y);
            zombie.setPos(zombie.getX(), node.getBlockPos().getY() + top, zombie.getZ());
            stood = zombie.position();
            age = 0;
            if (onCircle) {
                node.setSpellDirect(id, 1);
            } else {
                ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(helper.getLevel());
                Vec3 plate = Vec3.atCenterOf(helper.absolutePos(CIRCLE)).add(0, 0.45, 0);
                straight.paid = caster.castAt(helper.getLevel(), plate, new Vec3(0, 1, 0), spell, 1, zombie);
            }
        }

        private void tick() {
            if (done) return;
            Outcome now = onCircle ? circle : straight;
            if (onCircle && !now.paid && helper.getLevel().getBlockEntity(helper.absolutePos(WELL)) instanceof ArcaneWellBlockEntity well
                    && well.getStoredMana() < mana) {
                now.paid = true;
                // One cast only
                if (helper.getLevel().getBlockEntity(helper.absolutePos(CIRCLE)) instanceof SpellCircleNodeBlockEntity node) node.setSpellDirect(null, 1);
            }
            now.hurt |= zombie.getHealth() < zombie.getMaxHealth();
            now.held |= zombie.isPassenger();
            now.effect |= !zombie.getActiveEffects().isEmpty() || zombie.getTicksFrozen() > 0;
            now.moved |= zombie.position().subtract(stood).horizontalDistanceSqr() > 0.0625;
            boolean refused = !onCircle && !straight.paid;
            if (++age < OBSERVE_TICKS && !refused && !(now.paid && now.reached())) return;
            if (!onCircle) {
                onCircle = true;
                stage();
                return;
            }
            done = true;
            clear(helper);
            boolean aimed = ArraySpells.aimsAtTrigger(spell);
            System.out.println("CIRCLE_SPELL " + id + " aimed=" + aimed + " straight=" + straight + " circle=" + circle);
            helper.assertTrue(!aimed || (circle.paid && circle.reached()), id + " is an aimed spell but its circle gave " + circle);
            helper.succeed();
        }
    }

    /** A circle on a wall in Proximity mode turns Scorch on a zombie that is well off the straight line. */
    @GameTest(template = "empty", batch = "circle_wall", timeoutTicks = 80)
    public static void wallCircleAimsScorchInProximityMode(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        clear(helper);
        floor(helper);
        BlockPos wall = new BlockPos(3, 3, 4);
        helper.setBlock(wall.west(), Blocks.STONE);
        SpellCircleNodeBlockEntity node = circle(helper, wall, Direction.EAST, null);
        node.cycleTriggerMode(helper.makeMockPlayer(GameType.SURVIVAL));
        helper.assertTrue(node.getTriggerMode() == TriggerMode.PROXIMITY, "One click must select Proximity");
        Zombie zombie = zombie(helper, new BlockPos(5, 2, 6));
        node.setSpellDirect(scorch(), 1);
        helper.succeedWhen(() -> helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Scorch must burn the zombie beside the wall"));
    }

    /** Black Hole pulls toward a point well above where it opens, so it has to open on the ground and not on the zombie. */
    @GameTest(template = "empty", batch = "circle_black_hole", timeoutTicks = 120)
    public static void wallCircleOpensBlackHoleUnderItsTarget(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        clear(helper);
        floor(helper);
        BlockPos wall = new BlockPos(3, 3, 4);
        helper.setBlock(wall.west(), Blocks.STONE);
        SpellCircleNodeBlockEntity node = circle(helper, wall, Direction.EAST, null);
        Zombie zombie = zombie(helper, new BlockPos(5, 2, 6));
        node.setSpellDirect(SpellRegistry.BLACK_HOLE_SPELL.get().getSpellResource(), 1);
        helper.assertTrue(node.castAlongNormal(helper.getLevel(), zombie, 0), "The circle must cast Black Hole");
        helper.succeedWhen(() -> {
            helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Black Hole must lift and hurt the zombie");
            clear(helper);
        });
    }

    /** The owner stands on the plate while a relay or lever fires it: the spell goes to the zombie, not to the owner. */
    @GameTest(template = "empty", batch = "circle_owner", timeoutTicks = 80)
    public static void aimedCircleNeverHitsItsOwner(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        clear(helper);
        floor(helper);
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        owner.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(CIRCLE)));
        owner.setNoGravity(true);
        helper.getLevel().addFreshEntity(owner);
        SpellCircleNodeBlockEntity node = circle(helper, CIRCLE, Direction.UP, owner);
        node.setSpellDirect(scorch(), 1);
        float health = owner.getHealth();
        ArcaneWellBlockEntity well = helper.getBlockEntity(WELL);
        float mana = well.getStoredMana();
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(well.getStoredMana() >= mana, "The owner's own step must not fire the circle");
            Zombie zombie = zombie(helper, CIRCLE.east(2));
            helper.assertTrue(node.triggerFromChain(4, null), "A chained circle must cast at the zombie beside it");
            helper.runAfterDelay(30, () -> {
                boolean burned = zombie.getHealth() < zombie.getMaxHealth();
                boolean ownerSafe = owner.getHealth() == health && owner.getActiveEffects().isEmpty() && !owner.isOnFire();
                boolean canBeHurt = owner.hurt(helper.getLevel().damageSources().generic(), 1f);
                owner.discard();
                helper.assertTrue(burned, "The chained Scorch must burn the zombie");
                helper.assertTrue(ownerSafe, "Scorch must leave the owner on the plate alone");
                helper.assertTrue(canBeHurt, "The owner in this test must be able to take damage");
                helper.succeed();
            });
        });
    }

    /** Two blocks of headroom rule out the shot from above, so the circle takes one from the side. */
    @GameTest(template = "empty", batch = "circle_ceiling", timeoutTicks = 80)
    public static void aimedCircleWorksUnderLowCeiling(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        clear(helper);
        floor(helper);
        for (BlockPos pos : BlockPos.betweenClosed(CIRCLE.offset(-2, 2, -2), CIRCLE.offset(2, 2, 2))) helper.setBlock(pos, Blocks.STONE);
        SpellCircleNodeBlockEntity node = circle(helper, CIRCLE, Direction.UP, null);
        Zombie zombie = zombie(helper, CIRCLE);
        node.setSpellDirect(scorch(), 1);
        helper.succeedWhen(() -> helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Scorch must reach the zombie from the side"));
    }

    /** A zombie walled in on every side leaves no clear point to aim from: nothing is cast and nothing is spent. */
    @GameTest(template = "empty", batch = "circle_walled_in", timeoutTicks = 80)
    public static void aimedCircleWithNoClearShotSpendsNoMana(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        clear(helper);
        floor(helper);
        for (BlockPos pos : BlockPos.betweenClosed(CIRCLE.offset(-1, 0, -1), CIRCLE.offset(1, 2, 1))) {
            boolean shaft = pos.getX() == CIRCLE.getX() && pos.getZ() == CIRCLE.getZ() && pos.getY() < CIRCLE.getY() + 2;
            helper.setBlock(pos, shaft ? Blocks.AIR : Blocks.STONE);
        }
        SpellCircleNodeBlockEntity node = circle(helper, CIRCLE, Direction.UP, null);
        Zombie zombie = zombie(helper, CIRCLE);
        node.setSpellDirect(scorch(), 1);
        ArcaneWellBlockEntity well = helper.getBlockEntity(WELL);
        float mana = well.getStoredMana();
        helper.assertTrue(!node.castAlongNormal(helper.getLevel(), zombie, 0), "A walled-in zombie leaves no point to cast from");
        helper.runAtTickTime(60, () -> {
            helper.assertTrue(well.getStoredMana() >= mana, "A cast that never happened must not spend mana");
            helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "Nothing may reach the walled-in zombie");
            helper.succeed();
        });
    }

    /** A spell outside the tag keeps flying straight out of the plate, whoever set it off. */
    @GameTest(template = "empty", batch = "circle_untagged", timeoutTicks = 80)
    public static void untaggedSpellStillFliesStraightOut(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        clear(helper);
        floor(helper);
        AbstractSpell firebolt = SpellRegistry.FIREBOLT_SPELL.get();
        helper.assertTrue(!ArraySpells.aimsAtTrigger(firebolt), "Firebolt must not be an aimed spell");
        SpellCircleNodeBlockEntity node = circle(helper, CIRCLE, Direction.UP, null);
        Zombie zombie = zombie(helper, CIRCLE.east(2));
        node.setSpellDirect(firebolt.getSpellResource(), 1);
        helper.assertTrue(node.castAlongNormal(helper.getLevel(), zombie, 0), "The circle must cast Firebolt");
        AABB above = new AABB(helper.absolutePos(CIRCLE)).inflate(1, 4, 1);
        List<Projectile> shots = helper.getLevel().getEntitiesOfClass(Projectile.class, above);
        helper.assertTrue(shots.size() == 1, "Expected one Firebolt above the plate, found " + shots.size());
        Vec3 flight = shots.get(0).getDeltaMovement();
        helper.assertTrue(flight.y > 0 && flight.horizontalDistance() < 0.01 * flight.y, "Firebolt must fly straight up, not " + flight);
        clear(helper);
        helper.succeed();
    }

    private static ResourceLocation scorch() { return SpellRegistry.SCORCH_SPELL.get().getSpellResource(); }

    private static void floor(GameTestHelper helper) {
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(11, 1, 11))) helper.setBlock(pos, Blocks.STONE);
    }

    /** A circle with no spell yet, linked to a well that holds 500 mana. */
    private static SpellCircleNodeBlockEntity circle(GameTestHelper helper, BlockPos pos, Direction facing, Player owner) {
        helper.setBlock(WELL, Blocks.AIR);
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(WELL, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pos, RABlocks.SPELL_CIRCLE_NODE.get().defaultBlockState().setValue(SpellCircleNodeBlock.FACING, facing));
        helper.<ArcaneWellBlockEntity>getBlockEntity(WELL).addMana(500);
        SpellCircleNodeBlockEntity node = helper.getBlockEntity(pos);
        node.setLinkedWellPos(helper.absolutePos(WELL));
        if (owner != null) node.setOwnerUuid(owner.getUUID());
        return node;
    }

    private static Zombie zombie(GameTestHelper helper, BlockPos pos) {
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, pos);
        zombie.setBaby(false);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));   // no sunburn
        return zombie;
    }

    /** Removes what an earlier cast left around the plot. */
    private static void clear(GameTestHelper helper) {
        AABB plot = new AABB(helper.absolutePos(CIRCLE)).inflate(48);
        for (Entity e : helper.getLevel().getEntitiesOfClass(Entity.class, plot, e -> !(e instanceof Player))) e.discard();
    }
}
