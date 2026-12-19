package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlocks;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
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
