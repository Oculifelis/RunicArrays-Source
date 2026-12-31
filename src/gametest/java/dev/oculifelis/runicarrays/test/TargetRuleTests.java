package dev.oculifelis.runicarrays.test;

import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.entity.MirrorBeams;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAEntities;
import dev.oculifelis.runicarrays.registry.RAItems;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import io.redspace.ironsspellbooks.entity.mobs.SummonedZombie;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Checks for the December 23 audit: targets in sight, hurt friends first, own summons, late shots, stored weapons. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class TargetRuleTests {
    private static final BlockPos WELL = new BlockPos(9, 2, 9);
    private static final BlockPos PYLON = new BlockPos(2, 2, 4);

    private static AbstractSpell spell(String name) {
        return SpellRegistry.getSpell(ResourceLocation.parse("irons_spellbooks:" + name));
    }

    private static ServerPlayer player(GameTestHelper h, BlockPos at) {
        ServerPlayer p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "TargetPlayer"));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(at));
        p.moveTo(c.x, c.y, c.z);
        h.getLevel().addNewPlayer(p);
        return p;
    }

    /** Stone on every side of the box, so nothing outside the test is in sight from inside. */
    private static void shell(GameTestHelper h, BlockPos from, BlockPos to) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) {
            boolean edge = p.getX() == from.getX() || p.getX() == to.getX() || p.getY() == from.getY() || p.getY() == to.getY()
                    || p.getZ() == from.getZ() || p.getZ() == to.getZ();
            h.setBlock(p, edge ? Blocks.STONE : Blocks.AIR);
        }
    }

    private static ArcaneWellBlockEntity well(GameTestHelper h) {
        h.setBlock(WELL, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(WELL);
        well.addMana(1000);
        return well;
    }

    private static SpellPylonBlockEntity pylon(GameTestHelper h, UUID owner, String spell) {
        h.setBlock(PYLON, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(PYLON);
        pylon.setOwnerUuid(owner);
        pylon.setLinkedWellPos(h.absolutePos(WELL));
        pylon.setImprintedSpellDirect(spell(spell).getSpellResource(), 1);
        return pylon;
    }

    private static SummonedZombie summon(GameTestHelper h, ServerPlayer owner, BlockPos at) {
        SummonedZombie z = new SummonedZombie(h.getLevel(), owner, false);
        SummonManager.setOwner(z, owner);
        z.setNoAi(true);
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(at));
        z.moveTo(c.x, c.y, c.z);
        h.getLevel().addFreshEntity(z);
        return z;
    }

    private static int castsLeft(GameTestHelper h, BlockPos at) {
        PocketArrayMarkerBlockEntity marker = h.getBlockEntity(at);
        return marker.saveWithoutMetadata(h.getLevel().registryAccess()).getInt("CastsRemaining");
    }

    /** A pylon keeps its mana while every hostile mob is behind a wall, and fires once one is in sight. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void pylonHoldsFireBehindWalls(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        ArcaneWellBlockEntity well = well(h);
        shell(h, new BlockPos(1, 1, 3), new BlockPos(3, 4, 5));
        pylon(h, UUID.randomUUID(), "firebolt");
        Mob husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 2, 4));
        h.runAfterDelay(30, () -> {
            h.assertTrue(well.getStoredMana() == 1000, "A walled-in pylon must not fire, well " + well.getStoredMana());
            h.setBlock(new BlockPos(3, 3, 4), Blocks.AIR);
        });
        h.runAfterDelay(60, () -> {
            h.assertTrue(well.getStoredMana() < 1000, "The pylon must fire at a mob in sight");
            husk.discard();
            h.succeed();
        });
    }

    /** A Ward Mirror between the pylon and the mob does not count as a wall. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void pylonFiresIntoMirror(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS, RAFeatures.WARD_MIRRORS)) return;
        ArcaneWellBlockEntity well = well(h);
        shell(h, new BlockPos(1, 1, 3), new BlockPos(3, 4, 5));
        h.setBlock(new BlockPos(3, 3, 4), RABlocks.WARD_MIRROR.get());
        pylon(h, UUID.randomUUID(), "firebolt");
        Mob husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 2, 4));
        h.runAfterDelay(30, () -> {
            h.assertTrue(well.getStoredMana() < 1000, "A mirror in the way must not stop the pylon");
            husk.discard();
            h.succeed();
        });
    }

    /** A healing pylon waits for a hurt friend and serves the hurt one before a nearer healthy one. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void healingPylonWaitsForTheHurt(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        ArcaneWellBlockEntity well = well(h);
        ServerPlayer owner = player(h, new BlockPos(4, 2, 4));
        ServerPlayer mate = player(h, new BlockPos(2, 2, 8));
        String tag = "ra_h" + Long.toHexString(h.getLevel().getGameTime() & 0xFFFFFF);
        var board = h.getLevel().getScoreboard();
        var team = board.addPlayerTeam(tag);
        // The two share a name on purpose: a fake player's team goes by it
        board.addPlayerToTeam(owner.getScoreboardName(), team);
        owner.setHealth(owner.getMaxHealth());
        mate.setHealth(mate.getMaxHealth());
        SpellPylonBlockEntity pylon = pylon(h, owner.getUUID(), "blessing_of_life");
        pylon.cycleTargetMode(owner);
        for (int i = 0; i < 4 && pylon.getTargetMode() != SpellPylonBlockEntity.TargetMode.ALLY; i++) pylon.cycleTargetMode(owner);
        h.runAfterDelay(30, () -> {
            h.assertTrue(well.getStoredMana() == 1000, "Nobody is hurt, so no mana may be spent; well " + well.getStoredMana());
            mate.setHealth(5);
        });
        h.runAfterDelay(60, () -> {
            float left = mate.getHealth();
            board.removePlayerTeam(team);
            owner.discard();
            mate.discard();
            h.assertTrue(left > 5, "The hurt teammate must be healed, health " + left);
            h.succeed();
        });
    }

    /** Chain Only works for a healing spell too, and the wand passes over modes the loaded spell can't fire in. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void chainOnlyTakesAllySpells(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        well(h);
        ServerPlayer owner = player(h, new BlockPos(5, 2, 4));
        try {
            SpellPylonBlockEntity pylon = pylon(h, owner.getUUID(), "blessing_of_life");
            pylon.cycleTargetMode(owner);
            h.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.ALLY, "Boss mode can't heal, got " + pylon.getTargetMode());
            pylon.cycleTargetMode(owner);
            h.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.CHAIN_ONLY, "Chain Only comes next");
            owner.setHealth(5);
            h.assertTrue(pylon.triggerFromChain(3, null) && owner.getHealth() > 5, "A chain pulse must heal the hurt owner");
            pylon.setImprintedSpellDirect(spell("firebolt").getSpellResource(), 1);
            pylon.cycleTargetMode(owner);
            pylon.cycleTargetMode(owner);
            pylon.cycleTargetMode(owner);
            h.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.CHAIN_ONLY, "Firebolt has three modes, got " + pylon.getTargetMode());
        } finally {
            owner.discard();
        }
        h.succeed();
    }

    /** A pylon opens a level 1 Black Hole on the ground under its target. On the target itself it would be too high to pull. */
    @GameTest(template = "empty", batch = "pylon_black_hole", timeoutTicks = 120)
    public static void pylonBlackHoleHurtsItsTarget(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(11, 1, 11))) h.setBlock(p, Blocks.STONE);
        well(h);
        SpellPylonBlockEntity pylon = pylon(h, UUID.randomUUID(), "black_hole");
        Mob husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 2, 7));
        h.assertTrue(pylon.castSpellAt(h.getLevel(), husk.getEyePosition(), husk, 0), "The pylon must cast Black Hole");
        blackHoleHurts(h, husk);
    }

    /** The same for a Pocket Array. */
    @GameTest(template = "empty", batch = "pocket_black_hole", timeoutTicks = 140)
    public static void pocketBlackHoleHurtsItsTarget(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(11, 1, 11))) h.setBlock(p, Blocks.STONE);
        BlockPos at = new BlockPos(3, 2, 3);
        h.setBlock(at, RABlocks.POCKET_ARRAY_MARKER.get());
        PocketArrayMarkerBlockEntity marker = h.getBlockEntity(at);
        marker.configure(spell("black_hole").getSpellResource(), 1, UUID.randomUUID(), 5);
        blackHoleHurts(h, h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 2, 7)));
    }

    private static void blackHoleHurts(GameTestHelper h, Mob husk) {
        h.succeedWhen(() -> {
            h.assertTrue(husk.getHealth() < husk.getMaxHealth(), "Black Hole must lift and hurt the husk");
            husk.discard();
            h.getLevel().getEntitiesOfClass(io.redspace.ironsspellbooks.entity.spells.black_hole.BlackHole.class,
                    husk.getBoundingBox().inflate(32)).forEach(net.minecraft.world.entity.Entity::discard);
        });
    }

    /** A Pocket Array keeps its casts while only the owner's own summon is near, or the mob is behind a wall. */
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void pocketArraySavesItsCasts(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        ServerPlayer owner = player(h, new BlockPos(10, 2, 10));
        shell(h, new BlockPos(1, 1, 1), new BlockPos(6, 5, 5));
        BlockPos at = new BlockPos(2, 2, 3);
        SummonedZombie own = summon(h, owner, new BlockPos(4, 2, 3));
        Mob outside = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 2, 3));
        h.setBlock(at, RABlocks.POCKET_ARRAY_MARKER.get());
        PocketArrayMarkerBlockEntity marker = h.getBlockEntity(at);
        marker.configure(spell("firebolt").getSpellResource(), 1, owner.getUUID(), 5);
        h.assertTrue(h.getBlockState(at).getShape(h.getLevel(), h.absolutePos(at)).isEmpty(), "A marker must not catch clicks");
        h.runAfterDelay(40, () -> {
            h.assertTrue(castsLeft(h, at) == 3, "No cast may go to a summon or a wall, casts left " + castsLeft(h, at));
            h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 2, 4));
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(castsLeft(h, at) < 3, "A real enemy in sight must be shot at");
            own.discard();
            outside.discard();
            owner.discard();
            h.succeed();
        });
    }

    /** The owner's own summon does not set off a spell circle; a hostile mob does. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void circleIgnoresOwnSummons(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        ArcaneWellBlockEntity well = well(h);
        ServerPlayer owner = player(h, new BlockPos(10, 2, 2));
        BlockPos at = new BlockPos(3, 2, 3);
        h.setBlock(at.below(), Blocks.STONE);
        h.setBlock(at, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity circle = h.getBlockEntity(at);
        circle.setOwnerUuid(owner.getUUID());
        circle.setLinkedWellPos(h.absolutePos(WELL));
        circle.setSpellDirect(spell("firebolt").getSpellResource(), 1);
        SummonedZombie own = summon(h, owner, at);
        h.runAfterDelay(25, () -> {
            h.assertTrue(well.getStoredMana() == 1000, "The owner's summon must not set off the circle, well " + well.getStoredMana());
            own.discard();
            h.spawnWithNoFreeWill(EntityType.HUSK, at);
        });
        h.runAfterDelay(50, () -> {
            h.assertTrue(well.getStoredMana() < 1000, "A hostile mob must set off the circle");
            owner.discard();
            h.succeed();
        });
    }

    /** A weapon that carries a spell stays in the hand; a scroll goes in. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void casterNeverSwallowsWeapons(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.SPELL_CIRCLES)) return;
        AbstractSpell bolt = spell("firebolt");
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        ISpellContainer.createImbuedContainer(bolt, 1, sword);
        ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.createScrollContainer(bolt, 2, scroll);
        h.assertTrue(ISpellContainer.isSpellContainer(sword) && ISpellContainer.isSpellContainer(scroll), "Test items must carry a spell");
        h.setBlock(PYLON, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(PYLON);
        BlockPos at = new BlockPos(5, 2, 4);
        h.setBlock(at, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity circle = h.getBlockEntity(at);
        Player p = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        p.setItemInHand(InteractionHand.MAIN_HAND, sword);
        h.assertTrue(!pylon.handleInteract(p, sword, false) && !circle.handleInteract(p, sword, false), "A weapon must pass through");
        h.assertTrue(sword.getCount() == 1 && pylon.getStoredScroll().isEmpty() && circle.getStoredScroll().isEmpty(), "The weapon must stay in the hand");
        h.assertTrue(pylon.handleInteract(p, scroll, false) && scroll.isEmpty() && pylon.getImprintedSpellLevel() == 2, "A scroll must go in");
        h.succeed();
    }

    /** A hand-cast ray keeps the player's own spell power when a mirror turns it. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void mirrorKeepsPlayerSpellPower(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS)) return;
        ServerPlayer p = player(h, new BlockPos(2, 2, 4));
        BlockPos at = new BlockPos(7, 3, 4);
        h.setBlock(at, RABlocks.WARD_MIRROR.get());
        p.setYRot(-90f);
        p.setXRot(0f);
        p.setYHeadRot(-90f);
        AbstractSpell ray = spell("ray_of_frost");
        try {
            p.getAttribute(AttributeRegistry.SPELL_POWER).setBaseValue(2.0);
            MirrorBeams.onPlayerCast(new SpellOnCastEvent(p, ray.getSpellId(), 1, 0, ray.getSchoolType(), CastSource.SPELLBOOK));
            var casters = h.getLevel().getEntitiesOfClass(ArrayCasterEntity.class, new AABB(h.absolutePos(at)).inflate(2));
            h.assertTrue(casters.size() == 1, "The mirror must cast the ray once, casters " + casters.size());
            float own = ray.getSpellPower(1, p);
            float turned = ray.getSpellPower(1, casters.get(0));
            h.assertTrue(own > 0 && Math.abs(own - turned) < 0.01f, "The turned ray must keep power " + own + ", got " + turned);
        } finally {
            p.discard();
        }
        h.succeed();
    }

    /** Casts a spell from the west at a cow that has the owner beside it. */
    private static void besideOwner(GameTestHelper h, String name, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect) {
        ServerPlayer owner = player(h, new BlockPos(9, 2, 5));
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(7, 1, 3), new BlockPos(11, 1, 7))) h.setBlock(p, Blocks.STONE);
        LivingEntity cow = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(9, 2, 4));
        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(h.getLevel());
        caster.setOwnerUuid(owner.getUUID());
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 2, 4)));
        Vec3 to = cow.getBoundingBox().getCenter();
        h.assertTrue(caster.castAt(h.getLevel(), from, to.subtract(from), spell(name), 1, cow), name + " must cast");
        boolean[] seen = new boolean[2];
        h.onEachTick(() -> {
            seen[0] |= cow.hasEffect(effect);
            seen[1] |= owner.hasEffect(effect);
        });
        h.runAfterDelay(50, () -> {
            owner.discard();
            cow.discard();
            h.assertTrue(seen[0], name + " must put its effect on the cow");
            h.assertTrue(!seen[1], name + " must not put its effect on the array's owner");
            h.succeed();
        });
    }

    /** Acid Orb never asks who is a friend, and it lands after a normal caster would be gone. */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void acidOrbSparesOwner(GameTestHelper h) {
        besideOwner(h, "acid_orb", io.redspace.ironsspellbooks.registries.MobEffectRegistry.REND);
    }

    /** The cloud of Poison Splash lingers long after the cast. */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void poisonCloudSparesOwner(GameTestHelper h) {
        besideOwner(h, "poison_splash", net.minecraft.world.effect.MobEffects.POISON);
    }

    /** Frostwave chills everybody around the caster in the same tick, except the owner. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void frostwaveSparesOwner(GameTestHelper h) {
        ServerPlayer owner = player(h, new BlockPos(5, 2, 4));
        LivingEntity cow = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 4));
        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(h.getLevel());
        caster.setOwnerUuid(owner.getUUID());
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(4, 3, 4)));
        try {
            h.assertTrue(caster.castAt(h.getLevel(), from, new Vec3(0, 1, 0), spell("frostwave"), 1, null), "Frostwave must cast");
            var chilled = io.redspace.ironsspellbooks.registries.MobEffectRegistry.CHILLED;
            h.assertTrue(cow.hasEffect(chilled), "Frostwave must chill the cow");
            h.assertTrue(!owner.hasEffect(chilled), "Frostwave must not chill the array's owner");
        } finally {
            owner.discard();
            cow.discard();
        }
        h.succeed();
    }

    /** Root refuses to take hold of the owner standing in the line of fire. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void rootNeverHoldsOwner(GameTestHelper h) {
        ServerPlayer owner = player(h, new BlockPos(4, 2, 4));
        LivingEntity cow = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(8, 2, 4));
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 2, 4)));
        Vec3 way = cow.getBoundingBox().getCenter().subtract(from);
        try {
            ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(h.getLevel());
            caster.setOwnerUuid(owner.getUUID());
            h.assertTrue(!caster.castAt(h.getLevel(), from, way, spell("root"), 1, cow), "The shot must be held while the owner is in the way");
            h.assertTrue(owner.getVehicle() == null, "The owner must not be rooted");
            owner.moveTo(owner.getX(), owner.getY(), owner.getZ() + 4);
            caster = RAEntities.ARRAY_CASTER.get().create(h.getLevel());
            caster.setOwnerUuid(owner.getUUID());
            h.assertTrue(caster.castAt(h.getLevel(), from, way, spell("root"), 1, cow) && cow.getVehicle() != null, "The cow must be rooted");
            cow.getVehicle().discard();
        } finally {
            owner.discard();
            cow.discard();
        }
        h.succeed();
    }

    /** Fireflies are no projectile, but their bites still count as the array's: the owner is safe from them. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void fireflyCarriesOwner(GameTestHelper h) {
        ServerLevel sl = h.getLevel();
        UUID owner = UUID.randomUUID();
        LivingEntity cow = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(6, 2, 4));
        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(sl);
        caster.setOwnerUuid(owner);
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 2, 4)));
        h.assertTrue(caster.castAt(sl, from, cow.getBoundingBox().getCenter().subtract(from), spell("firefly_swarm"), 1, cow), "Fireflies must cast");
        var type = io.redspace.ironsspellbooks.registries.EntityRegistry.FIREFLY_SWARM.get();
        h.runAfterDelay(20, () -> {
            var swarms = sl.getEntities((Entity) null, new AABB(h.absolutePos(new BlockPos(6, 2, 4))).inflate(5), e -> e.getType() == type);
            h.assertTrue(swarms.size() == 1, "One swarm expected, got " + swarms.size());
            Entity swarm = swarms.get(0);
            h.assertTrue(swarm.getPersistentData().hasUUID(ArrayCasterEntity.TAG_ARRAY_OWNER)
                    && owner.equals(swarm.getPersistentData().getUUID(ArrayCasterEntity.TAG_ARRAY_OWNER)), "The swarm must know the array's owner");
            h.assertTrue(!caster.isRemoved(), "The caster must stay while its swarm lives");
            swarm.discard();
            cow.discard();
        });
        h.runAfterDelay(30, () -> {
            h.assertTrue(caster.isRemoved(), "The caster must go once its last shot is gone");
            h.succeed();
        });
    }

    /** With PvP off Iron's own friend checks count every player as a friend of the array, so no spell chills or pulls them. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pvpOffMakesPlayersFriends(GameTestHelper h) {
        ServerLevel sl = h.getLevel();
        ServerPlayer other = new FakePlayer(sl, new GameProfile(UUID.randomUUID(), "RaPvpEffect"));
        ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(sl);
        caster.setOwnerUuid(UUID.randomUUID());
        boolean was = sl.getServer().isPvpAllowed();
        try {
            sl.getServer().setPvpAllowed(false);
            h.assertTrue(caster.isAlliedTo(other), "With PvP off a player must be left alone");
            sl.getServer().setPvpAllowed(true);
            h.assertTrue(!caster.isAlliedTo(other), "With PvP on a player can be hit");
        } finally {
            sl.getServer().setPvpAllowed(was);
        }
        h.succeed();
    }

    /** A chain pulse with nobody to hit fires nothing and costs nothing; with a target it fires. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void chainPulseHoldsWithoutTarget(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        ArcaneWellBlockEntity well = well(h);
        SpellPylonBlockEntity pylon = pylon(h, UUID.randomUUID(), "firebolt");
        pylon.cycleTargetMode(h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
        h.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.BOSS, "Boss mode ignores the mobs of tests nearby");
        h.assertTrue(!pylon.triggerFromChain(3, null), "A pulse with no target must be held");
        h.assertTrue(well.getStoredMana() == 1000, "A held shot must be free, well " + well.getStoredMana());
        Mob boss = h.spawnWithNoFreeWill(EntityType.RAVAGER, new BlockPos(7, 2, 4));
        h.assertTrue(pylon.triggerFromChain(3, null) && well.getStoredMana() < 1000, "A pulse with a target must fire");
        boss.discard();
        h.succeed();
    }

    private static void wand(GameTestHelper h, ServerPlayer p, BlockPos at, boolean sneak) {
        p.setShiftKeyDown(sneak);
        BlockPos abs = h.absolutePos(at);
        p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
    }

    /** Clicking a linked pair again with the wand takes the link away, for well links and chain links. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void wandRemovesLinks(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.SPELL_CIRCLES, RAFeatures.CHAIN_RELAYS, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        ServerPlayer p = player(h, new BlockPos(6, 2, 6));
        try {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RAItems.ATTUNING_WAND.get()));
            ArcaneWellBlockEntity well = well(h);
            BlockPos circleAt = new BlockPos(5, 2, 8);
            BlockPos relayAt = new BlockPos(5, 2, 4);
            BlockPos mirrorAt = new BlockPos(8, 2, 5);
            h.setBlock(PYLON, RABlocks.SPELL_PYLON.get());
            h.setBlock(circleAt, RABlocks.SPELL_CIRCLE_NODE.get());
            h.setBlock(relayAt, RABlocks.CHAIN_RELAY.get());
            h.setBlock(mirrorAt, RABlocks.WARD_MIRROR.get());
            SpellPylonBlockEntity pylon = h.getBlockEntity(PYLON);
            SpellCircleNodeBlockEntity circle = h.getBlockEntity(circleAt);
            ChainRelayBlockEntity relay = h.getBlockEntity(relayAt);
            WardMirrorBlockEntity mirror = h.getBlockEntity(mirrorAt);

            wand(h, p, WELL, true);
            for (BlockPos at : new BlockPos[] {PYLON, circleAt, relayAt, mirrorAt}) wand(h, p, at, false);
            BlockPos wellAt = h.absolutePos(WELL);
            h.assertTrue(wellAt.equals(pylon.getLinkedWellPos()) && wellAt.equals(circle.getLinkedWellPos()) && wellAt.equals(relay.getLinkedWellPos())
                    && wellAt.equals(mirror.getLinkedWellPos()) && well.getLinkedNodes().size() == 4, "The first click must link all four");
            for (BlockPos at : new BlockPos[] {PYLON, circleAt, relayAt, mirrorAt}) wand(h, p, at, false);
            h.assertTrue(pylon.getLinkedWellPos() == null && circle.getLinkedWellPos() == null && relay.getLinkedWellPos() == null
                    && mirror.getLinkedWellPos() == null && well.getLinkedNodes().isEmpty(), "The second click must remove all four");

            wand(h, p, PYLON, true);
            wand(h, p, relayAt, false);
            h.assertTrue(h.absolutePos(relayAt).equals(pylon.getChainTargetPos()), "Pylon to relay must link");
            wand(h, p, relayAt, false);
            h.assertTrue(pylon.getChainTargetPos() == null, "Pylon to relay must unlink");
            wand(h, p, circleAt, true);
            wand(h, p, relayAt, false);
            h.assertTrue(h.absolutePos(relayAt).equals(circle.getChainTargetPos()), "Circle to relay must link");
            wand(h, p, relayAt, false);
            h.assertTrue(circle.getChainTargetPos() == null, "Circle to relay must unlink");
            wand(h, p, relayAt, true);
            wand(h, p, PYLON, false);
            wand(h, p, circleAt, false);
            wand(h, p, PYLON, false);
            h.assertTrue(relay.getTargets().size() == 1 && relay.getTargets().contains(h.absolutePos(circleAt)), "Only the clicked relay target must go");
        } finally {
            p.discard();
        }
        h.succeed();
    }

    /** With PvP off another player doesn't set off a circle; with PvP on they do. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void circleIgnoresPlayersWithPvpOff(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        ServerLevel sl = h.getLevel();
        ArcaneWellBlockEntity well = well(h);
        BlockPos at = new BlockPos(3, 2, 3);
        ServerPlayer other = player(h, at);
        h.runAfterDelay(2, () -> {
            h.setBlock(at.below(), Blocks.STONE);
            h.setBlock(at, RABlocks.SPELL_CIRCLE_NODE.get());
            SpellCircleNodeBlockEntity circle = h.getBlockEntity(at);
            circle.setOwnerUuid(UUID.randomUUID());
            circle.setLinkedWellPos(h.absolutePos(WELL));
            circle.setSpellDirect(spell("firebolt").getSpellResource(), 1);
            // All in one tick, so the switch never reaches the other tests
            boolean was = sl.getServer().isPvpAllowed();
            float off;
            float on;
            try {
                sl.getServer().setPvpAllowed(false);
                for (int i = 0; i < 12; i++) SpellCircleNodeBlockEntity.serverTick(sl, h.absolutePos(at), h.getBlockState(at), circle);
                off = well.getStoredMana();
                sl.getServer().setPvpAllowed(true);
                for (int i = 0; i < 12; i++) SpellCircleNodeBlockEntity.serverTick(sl, h.absolutePos(at), h.getBlockState(at), circle);
                on = well.getStoredMana();
            } finally {
                sl.getServer().setPvpAllowed(was);
                other.discard();
            }
            h.assertTrue(off == 1000, "With PvP off the circle must wait, well " + off);
            h.assertTrue(on < 1000, "With PvP on another player must set off the circle");
            h.succeed();
        });
    }

    /** Boss mode is for mobs: a player with 100 max health is left alone, a ravager is still shot. */
    @GameTest(template = "empty", batch = "bosspylon", timeoutTicks = 100)
    public static void bossPylonIgnoresBigPlayers(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        ArcaneWellBlockEntity well = well(h);
        // Its own name, since another test puts "TargetPlayer" on a team
        ServerPlayer big = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "BigPlayer"));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 2, 4)));
        big.moveTo(c.x, c.y, c.z);
        h.getLevel().addNewPlayer(big);
        big.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
        big.setHealth(100);
        SpellPylonBlockEntity pylon = pylon(h, UUID.randomUUID(), "firebolt");
        for (int i = 0; i < 4 && pylon.getTargetMode() != SpellPylonBlockEntity.TargetMode.BOSS; i++) pylon.cycleTargetMode(big);
        h.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.BOSS, "Expected Boss mode, got " + pylon.getTargetMode());
        h.runAfterDelay(30, () -> {
            float left = well.getStoredMana();
            big.discard();
            h.assertTrue(left == 1000, "A Boss pylon must not fire at a player, well " + left);
            Mob ravager = h.spawnWithNoFreeWill(EntityType.RAVAGER, new BlockPos(7, 2, 4));
            h.runAfterDelay(30, () -> {
                float after = well.getStoredMana();
                ravager.discard();
                h.assertTrue(after < 1000, "A Boss pylon must still fire at a ravager, well " + after);
                h.succeed();
            });
        });
    }
}
