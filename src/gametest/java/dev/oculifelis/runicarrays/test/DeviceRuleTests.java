package dev.oculifelis.runicarrays.test;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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

    /** With ownerOnlyDevices on, a stranger cannot clear someone else's pylon; with it off (the default) they can. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ownerOnlySwitchGuardsPylon(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS)) return;
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity pylon = h.getBlockEntity(pos);
        pylon.setOwnerUuid(UUID.randomUUID());
        pylon.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);
        Player stranger = h.makeMockPlayer(GameType.SURVIVAL);
        boolean was = RAConfig.OWNER_ONLY_DEVICES.get();
        try {
            h.assertTrue(!was, "ownerOnlyDevices must default to off");
            RAConfig.OWNER_ONLY_DEVICES.set(true);
            pylon.handleInteract(stranger, ItemStack.EMPTY, true);
            h.assertTrue(pylon.getImprintedSpellId() != null, "A stranger must not clear the pylon with the switch on");
            RAConfig.OWNER_ONLY_DEVICES.set(false);
            pylon.handleInteract(stranger, ItemStack.EMPTY, true);
            h.assertTrue(pylon.getImprintedSpellId() == null, "Anyone may clear the pylon with the switch off");
        } finally {
            RAConfig.OWNER_ONLY_DEVICES.set(was);
        }
        h.succeed();
    }

    /**
     * With ownerOnlyDevices on, a player cannot link someone else's Arcane Well to their own pylon
     * (that would spend the other player's mana). Their own or an ownerless well still links.
     */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ownerOnlySwitchGuardsWellLinks(GameTestHelper h) {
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
        boolean was = RAConfig.OWNER_ONLY_DEVICES.get();
        try {
            RAConfig.OWNER_ONLY_DEVICES.set(true);
            linkWell(h, player, wellPos, pylonPos);
            h.assertTrue(pylon.getLinkedWellPos() == null, "A stranger's well must not link with the switch on");
            well.setOwnerUuid(player.getUUID());
            linkWell(h, player, wellPos, pylonPos);
            h.assertTrue(abs.equals(pylon.getLinkedWellPos()), "The player's own well must link with the switch on");
            pylon.setLinkedWellPos(null);
            well.setOwnerUuid(UUID.randomUUID());
            RAConfig.OWNER_ONLY_DEVICES.set(false);
            linkWell(h, player, wellPos, pylonPos);
            h.assertTrue(abs.equals(pylon.getLinkedWellPos()), "Any well must link with the switch off");
        } finally {
            RAConfig.OWNER_ONLY_DEVICES.set(was);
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
        h.assertTrue(switches == 15, "Expected 15 on/off settings, checked " + switches);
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

    private static FakePlayer pocketPlayer(GameTestHelper h, UUID id) {
        FakePlayer p = new FakePlayer(h.getLevel(), new GameProfile(id, "PocketPlayer"));
        BlockPos at = h.absolutePos(new BlockPos(4, 2, 4));
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return p;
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
}
