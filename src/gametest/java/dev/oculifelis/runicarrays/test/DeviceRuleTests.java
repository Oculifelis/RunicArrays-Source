package dev.oculifelis.runicarrays.test;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.block.entity.DeviceAccess;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.item.PocketArrayItem;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RADataComponents;
import dev.oculifelis.runicarrays.registry.RAItems;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Checks for the December 19 device rules: spellbooks on circles, owner-only switch, mode names. */
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class DeviceRuleTests {

    /** A Spell Circle copies a spell from a spellbook and leaves the book in the hand, like the pylon. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void circleCopiesFromSpellbook(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.SPELL_CIRCLE_NODE.get());
        SpellCircleNodeBlockEntity circle = h.getBlockEntity(pos);
        ItemStack book = new ItemStack(ItemRegistry.IRON_SPELL_BOOK.get());
        var spells = ISpellContainer.create(5, true, true).mutableCopy();
        spells.addSpell(SpellRegistry.FIREBOLT_SPELL.get(), 3, false);
        ISpellContainer.set(book, spells.toImmutable());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, book);
        h.assertTrue(circle.handleInteract(player, book, false), "The circle must take the click");
        h.assertTrue(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource().equals(circle.getSpellId()),
                "The circle must copy Firebolt from the book, got " + circle.getSpellId());
        h.assertTrue(circle.getSpellLevel() == 3, "The copied level must be 3");
        h.assertTrue(circle.getStoredScroll().isEmpty(), "The book must not be stored in the circle");
        h.assertTrue(!player.getMainHandItem().isEmpty() && player.getMainHandItem().getItem() == ItemRegistry.IRON_SPELL_BOOK.get(),
                "The book must stay in the hand");
        h.succeed();
    }

    /** By default the owner and their team can change a pylon and a stranger cannot; the setting narrows or opens that. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void deviceAccessGuardsPylon(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
        FakePlayer owner = named(h, "RaOwner");
        FakePlayer mate = named(h, "RaMate");
        FakePlayer stranger = named(h, "RaStranger");
        pylon.setOwnerUuid(owner.getUUID());
        // With a name cache the owner stays offline and the team is found by the saved name. The test server has none,
        // so there the owner stands in the level and is found the way another mod's fake player is.
        var names = h.getLevel().getServer().getProfileCache();
        if (names != null) names.add(owner.getGameProfile());
        else h.getLevel().addNewPlayer(owner);
        Scoreboard board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam("ra_access_test");
        DeviceAccess.Access was = RAConfig.DEVICE_ACCESS.get();
        try {
            h.assertTrue(was == DeviceAccess.Access.TEAM, "deviceAccess must default to TEAM, got " + was);
            h.assertTrue(clears(pylon, owner), "The owner must be able to change the pylon");
            h.assertTrue(!clears(pylon, mate), "A player with no team is not a teammate");
            board.addPlayerToTeam(owner.getScoreboardName(), team);
            board.addPlayerToTeam(mate.getScoreboardName(), team);
            h.assertTrue(clears(pylon, mate), "A teammate must be able to change the pylon");
            h.assertTrue(!clears(pylon, stranger), "A stranger must not change the pylon");
            RAConfig.DEVICE_ACCESS.set(DeviceAccess.Access.OWNER);
            h.assertTrue(!clears(pylon, mate), "OWNER must keep a teammate out");
            h.assertTrue(clears(pylon, owner), "OWNER must still let the owner in");
            RAConfig.DEVICE_ACCESS.set(DeviceAccess.Access.EVERYONE);
            h.assertTrue(clears(pylon, stranger), "EVERYONE must let a stranger in");
        } finally {
            RAConfig.DEVICE_ACCESS.set(was);
            board.removePlayerTeam(team);
            if (names == null) h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }

    /** A pylon with no saved owner stays open, even after the first player to change it is remembered for mana. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pylonWithNoSavedOwnerStaysOpen(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
        FakePlayer first = named(h, "RaFirst");
        FakePlayer second = named(h, "RaSecond");
        h.assertTrue(pylon.getOwnerUuid() == null, "The test pylon starts with no owner");
        h.assertTrue(clears(pylon, first), "Anyone may change a pylon with no saved owner");
        h.assertTrue(first.getUUID().equals(pylon.getOwnerUuid()), "The first change is remembered for mana");
        h.assertTrue(clears(pylon, second), "Being remembered must not lock the next player out");
        var registries = h.getLevel().registryAccess();
        CompoundTag saved = pylon.saveWithoutMetadata(registries);
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity loaded = h.getBlockEntity(pos);
        loaded.loadWithComponents(saved, registries);
        h.assertTrue(loaded.getLockOwner() == null, "The open state must survive a save and load");
        h.succeed();
    }

    private static FakePlayer named(GameTestHelper h, String name) {
        return new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), name));
    }

    /** Loads a spell, then tells whether this player's sneak-click could take it out. */
    /** The same for an Array Keystone: the first player to change it does not lock the next one out. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void keystoneWithNoSavedOwnerStaysOpen(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.GRAND_ARRAYS)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.ARRAY_KEYSTONE.get());
        ArrayKeystoneBlockEntity key = h.getBlockEntity(pos);
        FakePlayer first = named(h, "RaKeyFirst");
        FakePlayer second = named(h, "RaKeySecond");
        h.assertTrue(key.getOwnerUuid() == null, "The test Keystone starts with no owner");
        h.assertTrue(clears(key, first), "Anyone may change a Keystone with no saved owner");
        h.assertTrue(first.getUUID().equals(key.getOwnerUuid()), "The first change is remembered for mana");
        h.assertTrue(clears(key, second), "Being remembered must not lock the next player out");
        var registries = h.getLevel().registryAccess();
        CompoundTag saved = key.saveWithoutMetadata(registries);
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, RABlocks.ARRAY_KEYSTONE.get());
        ArrayKeystoneBlockEntity loaded = h.getBlockEntity(pos);
        loaded.loadWithComponents(saved, registries);
        h.assertTrue(first.getUUID().equals(loaded.getOwnerUuid()) && loaded.getLockOwner() == null, "The open state must survive a save and load");
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, RABlocks.ARRAY_KEYSTONE.get());
        ArrayKeystoneBlockEntity owned = h.getBlockEntity(pos);
        owned.setOwnerUuid(first.getUUID());
        h.assertTrue(!clears(owned, second), "A Keystone its owner placed stays closed to a stranger");
        h.succeed();
    }

    private static boolean clears(ArrayKeystoneBlockEntity key, Player player) {
        key.setSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);
        key.handleInteract(player, ItemStack.EMPTY, true);
        return key.getSpellId() == null;
    }

    private static boolean clears(SpellPylonBlockEntity pylon, Player player) {
        pylon.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);
        pylon.handleInteract(player, ItemStack.EMPTY, true);
        return pylon.getImprintedSpellId() == null;
    }

    /**
     * By default a player cannot link someone else's Arcane Well to their own pylon
     * (that would spend the other player's mana). Their own or an ownerless well still links.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void deviceAccessGuardsWellLinks(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos wellPos = new BlockPos(2, 2, 2);
        BlockPos pylonPos = new BlockPos(4, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(pylonPos, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(wellPos);
        SpellPylonBlockEntity pylon = h.getBlockEntity(pylonPos);
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "WellLinkPlayer"));
        BlockPos abs = h.absolutePos(wellPos);
        player.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5);
        pylon.setOwnerUuid(player.getUUID());
        well.setOwnerUuid(UUID.randomUUID());
        DeviceAccess.Access was = RAConfig.DEVICE_ACCESS.get();
        try {
            RAConfig.DEVICE_ACCESS.set(DeviceAccess.Access.TEAM);
            linkWell(h, player, wellPos, pylonPos);
            h.assertTrue(pylon.getLinkedWellPos() == null, "A stranger's well must not link by default");
            well.setOwnerUuid(player.getUUID());
            linkWell(h, player, wellPos, pylonPos);
            h.assertTrue(abs.equals(pylon.getLinkedWellPos()), "The player's own well must link");
            pylon.setLinkedWellPos(null);
            well.setOwnerUuid(UUID.randomUUID());
            RAConfig.DEVICE_ACCESS.set(DeviceAccess.Access.EVERYONE);
            linkWell(h, player, wellPos, pylonPos);
            h.assertTrue(abs.equals(pylon.getLinkedWellPos()), "Any well must link for EVERYONE");
        } finally {
            RAConfig.DEVICE_ACCESS.set(was);
        }
        h.succeed();
    }

    private static void linkWell(GameTestHelper h, FakePlayer p, BlockPos well, BlockPos device) {
        ItemStack wand = new ItemStack(RAItems.ATTUNING_WAND.get());
        wand.set(RADataComponents.BOUND_POS, h.absolutePos(well));
        wand.set(RADataComponents.BOUND_DIMENSION, h.getLevel().dimension().location());
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        p.setShiftKeyDown(false);
        BlockPos abs = h.absolutePos(device);
        p.gameMode.useItemOn(p, h.getLevel(), wand, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
    }

    /** A click that changes nothing (a plain click, any other item) never claims a pylon or circle with no owner. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void idleClickDoesNotClaimDevice(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
        Player passer = h.makeMockPlayer(GameType.SURVIVAL);
        h.assertTrue(!pylon.handleInteract(passer, new ItemStack(Items.STICK), false), "A stick must pass through");
        h.assertTrue(!pylon.handleInteract(passer, ItemStack.EMPTY, false), "A plain click must pass through");
        h.assertTrue(pylon.getOwnerUuid() == null, "An idle click must not claim the pylon");
        pylon.handleInteract(passer, ItemStack.EMPTY, true);
        h.assertTrue(passer.getUUID().equals(pylon.getOwnerUuid()), "Sneak-clearing an unowned pylon claims it");
        h.succeed();
    }

    /** An Ally pylon never spends mana on a spectator; the same owner in survival gets the spell. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void allyPylonSkipsSpectators(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos wellPos = new BlockPos(2, 2, 2);
        BlockPos pylonPos = new BlockPos(4, 2, 2);
        h.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        h.setBlock(pylonPos, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(wellPos);
        SpellPylonBlockEntity pylon = h.getBlockEntity(pylonPos);
        FakePlayer owner = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "SpectatorOwner"));
        BlockPos abs = h.absolutePos(wellPos);
        owner.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5);
        h.getLevel().addNewPlayer(owner);
        try {
            well.addMana(1000);
            pylon.setLinkedWellPos(abs);
            pylon.setOwnerUuid(owner.getUUID());
            pylon.cycleTargetMode(owner);
            pylon.cycleTargetMode(owner);
            pylon.setImprintedSpellDirect(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "blessing_of_life"), 1);
            owner.setGameMode(GameType.SPECTATOR);
            h.assertTrue(!pylon.triggerFromChain(3, null) && well.getStoredMana() == 1000, "A spectator must not be a target");
            owner.setGameMode(GameType.SURVIVAL);
            owner.setHealth(5);
            h.assertTrue(pylon.triggerFromChain(3, null) && well.getStoredMana() < 1000, "The owner in survival must be a target");
        } finally {
            owner.discard();
        }
        h.succeed();
    }

    /** The well crystal turns on from where it was when its speed changes, however old the world is. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void wellCrystalSpinNeverJumps(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(pos);
        double t = 50_000_000.0;
        float a = well.clientSpin(t, 1.2f);
        float b = well.clientSpin(t + 0.25, 1.2f);
        float c = well.clientSpin(t + 0.5, 5.2f);
        h.assertTrue(Math.abs(b - a - 0.3f) < 0.01f, "A quarter tick at 1.2 must turn 0.3 degrees, got " + (b - a));
        h.assertTrue(Math.abs(c - b - 1.3f) < 0.01f, "A quarter tick at 5.2 must turn 1.3 degrees, got " + (c - b));
        h.succeed();
    }

    /** An on/off setting written in quotes is corrected to its default instead of crashing when it is read. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void quotedSwitchFallsBackToDefault(GameTestHelper h) throws Exception {
        int switches = 0;
        for (var field : RAConfig.class.getFields()) {
            if (!(field.get(null) instanceof ModConfigSpec.ConfigValue<?> value) || !(value.getDefault() instanceof Boolean usual)) continue;
            switches++;
            ModConfigSpec spec = RAConfig.SERVER_SPEC.getSpec().contains(value.getPath())
                    ? RAConfig.SERVER_SPEC : RAConfig.CLIENT_SPEC.getSpec().contains(value.getPath()) ? RAConfig.CLIENT_SPEC : RAConfig.FEATURES_SPEC;
            CommentedConfig file = CommentedConfig.inMemory();
            spec.correct(file);
            h.assertTrue(spec.isCorrect(file), "The defaults must be valid");
            file.set(value.getPath(), !usual);
            h.assertTrue(spec.isCorrect(file), "A plain " + !usual + " must be accepted for " + value.getPath());
            file.set(value.getPath(), String.valueOf(!usual));
            h.assertTrue(!spec.isCorrect(file), "A quoted value must be refused for " + value.getPath());
            spec.correct(file);
            Object now = file.get(value.getPath());
            h.assertTrue(usual.equals(now), "A quoted value must turn into the default for " + value.getPath() + ", got " + now);
        }
        int inFiles = onOff(RAConfig.SERVER_SPEC.getValues()) + onOff(RAConfig.CLIENT_SPEC.getValues()) + onOff(RAConfig.FEATURES_SPEC.getValues());
        h.assertTrue(switches > 0 && switches == inFiles, "The config files hold " + inFiles + " on/off settings, checked " + switches);
        h.succeed();
    }

    /**
     * The Pocket Folding Array's wait comes back after a relog, a death and a dimension change (through the real
     * events), never lasts longer than the config says, and does not come back once it is over.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pocketCooldownOutlivesRelog(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS, RAFeatures.SPELL_PYLONS)) return;
        Item pocket = RAItems.POCKET_ARRAY.get();
        int full = RAConfig.POCKET_ARRAY_COOLDOWN_TICKS.get();
        FakePlayer first = pocketPlayer(h, UUID.randomUUID());
        first.setGameMode(GameType.CREATIVE);
        CompoundTag entry = new CompoundTag();
        entry.putString("Spell", "irons_spellbooks:firebolt");
        entry.putInt("Level", 1);
        ListTag entries = new ListTag();
        entries.add(entry);
        CompoundTag plan = new CompoundTag();
        plan.put("Entries", entries);
        ItemStack stack = new ItemStack(pocket);
        stack.set(RADataComponents.POCKET_BLUEPRINT, plan);
        first.setItemInHand(InteractionHand.MAIN_HAND, stack);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        BlockPos ground = h.absolutePos(new BlockPos(2, 1, 2));
        first.gameMode.useItemOn(first, h.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false));
        h.assertTrue(first.getCooldowns().isOnCooldown(pocket) && PocketArrayItem.cooldownLeft(first) == full,
                "Setting the array down must start and save the full wait, left " + PocketArrayItem.cooldownLeft(first));

        CompoundTag file = first.saveWithoutId(new CompoundTag());
        FakePlayer relogged = pocketPlayer(h, first.getUUID());
        relogged.load(file);
        h.assertTrue(!relogged.getCooldowns().isOnCooldown(pocket), "The game itself forgets the wait");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(relogged));
        h.assertTrue(relogged.getCooldowns().isOnCooldown(pocket), "The wait must come back at login");

        FakePlayer respawned = pocketPlayer(h, first.getUUID());
        respawned.restoreFrom(relogged, false);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(respawned, false));
        h.assertTrue(respawned.getCooldowns().isOnCooldown(pocket), "The wait must outlive death");
        respawned.getCooldowns().removeCooldown(pocket);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(respawned, Level.OVERWORLD, Level.NETHER));
        h.assertTrue(respawned.getCooldowns().isOnCooldown(pocket), "The wait must be shown again after a dimension change");

        CompoundTag saved = respawned.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        String key = "runicarrays_pocket_ready_at";
        long now = h.getLevel().getServer().overworld().getGameTime();
        saved.putLong(key, now + 5_000_000_000L);
        h.assertTrue(PocketArrayItem.cooldownLeft(respawned) == full, "A saved wait must never be longer than the config's");
        saved.putLong(key, now + 60);
        h.assertTrue(PocketArrayItem.cooldownLeft(respawned) == 60, "The rest of the wait must be kept, not the whole");
        saved.putLong(key, now);
        respawned.getCooldowns().removeCooldown(pocket);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(respawned));
        h.assertTrue(!respawned.getCooldowns().isOnCooldown(pocket) && !saved.contains(key), "A wait that is over must not come back");
        h.succeed();
    }

    /** A claim that covers only the second marker stops the whole Pocket Folding Array, free of charge. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pocketAsksForEveryMarker(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        Item pocket = RAItems.POCKET_ARRAY.get();
        FakePlayer p = pocketPlayer(h, UUID.randomUUID());
        p.setGameMode(GameType.CREATIVE);
        ListTag entries = new ListTag();
        for (int x : new int[]{0, 3}) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Spell", "irons_spellbooks:firebolt");
            entry.putInt("Level", 1);
            entry.putInt("X", x);
            entries.add(entry);
        }
        CompoundTag plan = new CompoundTag();
        plan.put("Entries", entries);
        ItemStack stack = new ItemStack(pocket);
        stack.set(RADataComponents.POCKET_BLUEPRINT, plan);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        BlockPos ground = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos first = ground.above();
        BlockPos second = first.offset(3, 0, 0);
        h.assertTrue(h.getLevel().getBlockState(second).isAir(), "The second spot must be free");
        var hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false);
        // Like most claim mods: only the event's own position is looked at.
        java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> claim = e -> {
            if (e.getPos().equals(second)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(claim);
        try {
            p.gameMode.useItemOn(p, h.getLevel(), stack, InteractionHand.MAIN_HAND, hit);
        } finally {
            NeoForge.EVENT_BUS.unregister(claim);
        }
        var marker = RABlocks.POCKET_ARRAY_MARKER.get();
        h.assertTrue(!h.getLevel().getBlockState(second).is(marker), "No marker may stand in the claim");
        h.assertTrue(!h.getLevel().getBlockState(first).is(marker) && !p.getCooldowns().isOnCooldown(pocket),
                "A refused array must be taken back whole, without a wait");
        p.gameMode.useItemOn(p, h.getLevel(), stack, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(h.getLevel().getBlockState(first).is(marker) && h.getLevel().getBlockState(second).is(marker),
                "Without the claim both markers must stand");
        h.succeed();
    }

    /** Grass, a flower and thin snow where markers go are broken for good: they drop nothing and stay gone when the markers fade. */
    @GameTest(template = "empty", timeoutTicks = 340)
    public static void pocketBreaksPlants(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        FakePlayer p = pocketPlayer(h, UUID.randomUUID());
        ItemStack stack = pocketRow(p, 0, 2, 4);
        for (int x : new int[]{2, 4, 6}) h.setBlock(new BlockPos(x, 1, 2), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(2, 2, 2), Blocks.SHORT_GRASS);
        h.setBlock(new BlockPos(4, 2, 2), Blocks.POPPY);
        h.setBlock(new BlockPos(6, 2, 2), Blocks.SNOW);
        pocketUse(h, p, stack);
        for (int x : new int[]{2, 4, 6}) h.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), new BlockPos(x, 2, 2));
        h.assertTrue(p.getCooldowns().isOnCooldown(RAItems.POCKET_ARRAY.get()), "Setting the array down must start its wait");
        h.runAtTickTime(320, () -> {
            for (int x : new int[]{2, 4, 6}) h.assertBlockPresent(Blocks.AIR, new BlockPos(x, 2, 2));
            h.assertTrue(droppedNear(h) == 0, "Broken plants and snow must drop nothing");
            h.succeed();
        });
    }

    /** A tall flower goes whole, whichever half a marker stands in, and leaves no item. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void pocketBreaksWholeTallPlants(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        FakePlayer p = pocketPlayer(h, UUID.randomUUID());
        ItemStack stack = pocketRow(p, 0, 3);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(5, 0, 2), Blocks.GRASS_BLOCK);
        BlockPos low = new BlockPos(2, 2, 2);
        BlockPos high = new BlockPos(5, 2, 2);
        sunflower(h, low);
        sunflower(h, high.below());
        pocketUse(h, p, stack);
        h.runAtTickTime(5, () -> {
            h.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), low);
            h.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), high);
            h.assertBlockPresent(Blocks.AIR, low.above());
            h.assertBlockPresent(Blocks.AIR, high.below());
            h.assertTrue(droppedNear(h) == 0, "A tall flower must drop nothing");
            h.succeed();
        });
    }

    /** An array that cannot be set down breaks nothing: two layers of snow stop it, and a refused marker gives the plants back. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pocketKeepsPlantsWhenRefused(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS)) return;
        FakePlayer p = pocketPlayer(h, UUID.randomUUID());
        ItemStack stack = pocketRow(p, 0, 3);
        BlockPos first = new BlockPos(2, 2, 2);
        BlockPos second = new BlockPos(5, 2, 2);
        h.setBlock(first.below(), Blocks.GRASS_BLOCK);
        h.setBlock(second.below(), Blocks.GRASS_BLOCK);
        h.setBlock(first, Blocks.POPPY);
        h.setBlock(second, Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 2));
        pocketUse(h, p, stack);
        h.assertBlockPresent(Blocks.POPPY, first);
        h.assertBlockPresent(Blocks.SNOW, second);
        h.setBlock(second, Blocks.AIR);
        sunflower(h, second);
        BlockPos claimed = h.absolutePos(second);
        java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> claim = e -> {
            if (e.getPos().equals(claimed)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(claim);
        try {
            pocketUse(h, p, stack);
        } finally {
            NeoForge.EVENT_BUS.unregister(claim);
        }
        h.assertBlockPresent(Blocks.POPPY, first);
        h.assertBlockPresent(Blocks.SUNFLOWER, second);
        h.assertBlockPresent(Blocks.SUNFLOWER, second.above());
        h.assertTrue(!p.getCooldowns().isOnCooldown(RAItems.POCKET_ARRAY.get()), "A refused array must start no wait");
        pocketUse(h, p, stack);
        h.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), first);
        h.assertBlockPresent(RABlocks.POCKET_ARRAY_MARKER.get(), second);
        h.succeed();
    }

    private static void sunflower(GameTestHelper h, BlockPos lower) {
        net.minecraft.world.level.block.DoublePlantBlock.placeAt(h.getLevel(), Blocks.SUNFLOWER.defaultBlockState(), h.absolutePos(lower), 2);
        h.assertBlockPresent(Blocks.SUNFLOWER, lower);
        h.assertBlockPresent(Blocks.SUNFLOWER, lower.above());
    }

    private static int droppedNear(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(4, 2, 2))).inflate(4)).size();
    }

    /** A Pocket Folding Array in this player's hand with one Firebolt per given step to the east. */
    private static ItemStack pocketRow(FakePlayer p, int... steps) {
        p.setGameMode(GameType.CREATIVE);
        ListTag entries = new ListTag();
        for (int x : steps) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Spell", "irons_spellbooks:firebolt");
            entry.putInt("Level", 1);
            entry.putInt("X", x);
            entries.add(entry);
        }
        CompoundTag plan = new CompoundTag();
        plan.put("Entries", entries);
        ItemStack stack = new ItemStack(RAItems.POCKET_ARRAY.get());
        stack.set(RADataComponents.POCKET_BLUEPRINT, plan);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static void pocketUse(GameTestHelper h, FakePlayer p, ItemStack stack) {
        BlockPos ground = h.absolutePos(new BlockPos(2, 1, 2));
        p.gameMode.useItemOn(p, h.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false));
    }

    private static FakePlayer pocketPlayer(GameTestHelper h, UUID id) {
        FakePlayer p = new FakePlayer(h.getLevel(), new GameProfile(id, "PocketPlayer"));
        BlockPos at = h.absolutePos(new BlockPos(4, 2, 4));
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return p;
    }

    /** How many on/off settings a config file has, its sections included. */
    private static int onOff(com.electronwill.nightconfig.core.UnmodifiableConfig part) {
        int n = 0;
        for (Object each : part.valueMap().values()) {
            if (each instanceof com.electronwill.nightconfig.core.UnmodifiableConfig section) n += onOff(section);
            else if (each instanceof ModConfigSpec.ConfigValue<?> value && value.getDefault() instanceof Boolean) n++;
        }
        return n;
    }

    /** Every pylon, circle and mirror mode shows a proper name from the language file. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void modeNamesAreTranslated(GameTestHelper h) throws Exception {
        String lang = FeatureGate.resource("/assets/runicarrays/lang/en_us.json");
        h.assertTrue(lang != null, "Language file missing");
        for (var m : SpellPylonBlockEntity.TargetMode.values()) check(h, lang, m.displayName());
        for (var m : SpellCircleNodeBlockEntity.TriggerMode.values()) check(h, lang, m.displayName());
        for (var m : WardMirrorBlockEntity.LensMode.values()) check(h, lang, m.displayName());
        h.succeed();
    }

    private static void check(GameTestHelper h, String lang, Component name) {
        h.assertTrue(name.getContents() instanceof TranslatableContents, "Mode name must be translatable: " + name);
        String key = ((TranslatableContents) name.getContents()).getKey();
        h.assertTrue(lang.contains("\"" + key + "\""), "No language entry for " + key);
    }

    /** Breaking a loaded device gives the device once and what was inside it once, spell data included. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void brokenDevicesDropContentsOnce(GameTestHelper h) {
        BlockPos pos = new BlockPos(2, 2, 2);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        if (RAFeatures.SPELL_PYLONS.on()) {
            h.setBlock(pos, RABlocks.SPELL_PYLON.get());
            SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
            ItemStack scroll = fireboltScroll();
            h.assertTrue(pylon.handleInteract(player, scroll.copy(), false), "The pylon must take the scroll");
            breakAndCheck(h, pos, new ItemStack(RABlocks.SPELL_PYLON.get()), scroll);
        }
        if (RAFeatures.SPELL_CIRCLES.on()) {
            h.setBlock(pos, RABlocks.SPELL_CIRCLE_NODE.get());
            SpellCircleNodeBlockEntity circle = h.getBlockEntity(pos);
            ItemStack scroll = fireboltScroll();
            h.assertTrue(circle.handleInteract(player, scroll.copy(), false), "The circle must take the scroll");
            breakAndCheck(h, pos, new ItemStack(RABlocks.SPELL_CIRCLE_NODE.get()), scroll);
        }
        if (RAFeatures.WARD_MIRRORS.on()) {
            h.setBlock(pos, RABlocks.WARD_MIRROR.get());
            WardMirrorBlockEntity mirror = h.getBlockEntity(pos);
            mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
            breakAndCheck(h, pos, new ItemStack(RABlocks.WARD_MIRROR.get()), new ItemStack(RAItems.SPLIT_LENS.get()));
        }
        h.succeed();
    }

    private static ItemStack fireboltScroll() {
        ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.createScrollContainer(SpellRegistry.FIREBOLT_SPELL.get(), 2, scroll);
        return scroll;
    }

    private static void breakAndCheck(GameTestHelper h, BlockPos pos, ItemStack device, ItemStack inside) {
        BlockPos at = h.absolutePos(pos);
        h.getLevel().destroyBlock(at, true);
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1.5));
        int devices = 0, contents = 0, all = 0;
        for (ItemEntity drop : drops) {
            all += drop.getItem().getCount();
            if (ItemStack.isSameItemSameComponents(drop.getItem(), device)) devices += drop.getItem().getCount();
            if (ItemStack.isSameItemSameComponents(drop.getItem(), inside)) contents += drop.getItem().getCount();
            drop.discard();
        }
        h.assertTrue(devices == 1 && contents == 1 && all == 2,
                device + " dropped itself " + devices + " times, its contents " + contents + " times, " + all + " items in all");
    }

    /** A Spell Circle turns with a rotated or mirrored structure, on walls, floors and ceilings. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void circleTurnsWithStructure(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_CIRCLES)) return;
        var north = RABlocks.SPELL_CIRCLE_NODE.get().defaultBlockState()
                .setValue(SpellCircleNodeBlock.FACING, Direction.NORTH).setValue(SpellCircleNodeBlock.FLOATING, true);
        var turned = north.rotate(Rotation.CLOCKWISE_90);
        h.assertTrue(turned.getValue(SpellCircleNodeBlock.FACING) == Direction.EAST, "A north circle turned clockwise must face east");
        h.assertTrue(turned.getValue(SpellCircleNodeBlock.FLOATING), "A turned circle must keep hovering");
        h.assertTrue(north.mirror(Mirror.LEFT_RIGHT).getValue(SpellCircleNodeBlock.FACING) == Direction.SOUTH,
                "A north circle mirrored left to right must face south");
        h.assertTrue(north.mirror(Mirror.FRONT_BACK).getValue(SpellCircleNodeBlock.FACING) == Direction.NORTH,
                "A north circle mirrored front to back must still face north");
        for (Direction d : new Direction[] {Direction.UP, Direction.DOWN}) {
            var flat = north.setValue(SpellCircleNodeBlock.FACING, d);
            // The turn is still counted, because the block entity turns its saved links by it. Nothing else may change.
            h.assertTrue(flat.rotate(Rotation.CLOCKWISE_90) == flat.setValue(SpellCircleNodeBlock.TURN, 1),
                    "A circle facing " + d + " must only count a quarter turn");
            h.assertTrue(flat.mirror(Mirror.LEFT_RIGHT) == flat.setValue(SpellCircleNodeBlock.TURN, 2).setValue(SpellCircleNodeBlock.FLIPPED, true),
                    "A circle facing " + d + " must only count a mirror");
            h.assertTrue(flat.rotate(Rotation.CLOCKWISE_180).rotate(Rotation.CLOCKWISE_180) == flat
                    && flat.mirror(Mirror.LEFT_RIGHT).mirror(Mirror.LEFT_RIGHT) == flat, "A full turn or a second mirror must undo it");
        }
        h.succeed();
    }
}
