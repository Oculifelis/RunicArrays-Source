package dev.oculifelis.runicarrays.test;

import com.fundamentum.guide.GuidePage;
import com.fundamentum.guide.Guides;
import com.fundamentum.port.FId;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAItems;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Feature switches in runicarrays-common.toml. Runs in the normal GameTest server (all groups on) and alone in
 * runGameTestServerOff (every group off, -Drunicarrays.expectAllOff=true), so each check holds either way.
 */
@GameTestHolder("runicarrays_cfg")
@PrefixGameTestTemplate(false)
public class FeatureSwitchTests {
    private static final boolean EXPECT_ALL_OFF = Boolean.getBoolean("runicarrays.expectAllOff");

    private record Group(RAFeatures feature, List<DeferredHolder<?, ?>> holders, List<String> recipes,
                         List<String> advancements, List<String> guidePages) {}

    private static final List<Group> GROUPS = List.of(
            new Group(RAFeatures.SPELL_PYLONS, List.of(RABlocks.SPELL_PYLON, RAItems.SPELL_PYLON, RABlockEntities.SPELL_PYLON),
                    List.of("spell_pylon"), List.of("spell_pylon", "recipes/spell_pylon"), List.of("spell_pylon")),
            new Group(RAFeatures.SPELL_CIRCLES, List.of(RABlocks.SPELL_CIRCLE_NODE, RAItems.SPELL_CIRCLE_NODE, RABlockEntities.SPELL_CIRCLE_NODE),
                    List.of("spell_circle_node"), List.of("recipes/spell_circle_node"), List.of("spell_circle_node")),
            new Group(RAFeatures.WARD_MIRRORS, List.of(RABlocks.WARD_MIRROR, RAItems.WARD_MIRROR, RABlockEntities.WARD_MIRROR,
                    RAItems.REDIRECT_LENS, RAItems.SPLIT_LENS, RAItems.OVERCHARGE_LENS),
                    List.of("ward_mirror", "redirect_lens", "split_lens", "overcharge_lens"),
                    List.of("ward_mirror", "recipes/ward_mirror", "recipes/split_lens"), List.of("ward_mirror", "lenses")),
            new Group(RAFeatures.ARCANE_WELLS, List.of(RABlocks.ARCANE_WELL, RAItems.ARCANE_WELL, RABlockEntities.ARCANE_WELL),
                    List.of("arcane_well"), List.of("arcane_well", "recipes/arcane_well"), List.of("arcane_well")),
            new Group(RAFeatures.CHAIN_RELAYS, List.of(RABlocks.CHAIN_RELAY, RAItems.CHAIN_RELAY, RABlockEntities.CHAIN_RELAY),
                    List.of("chain_relay"), List.of("recipes/chain_relay"), List.of("chain_relay")),
            new Group(RAFeatures.POCKET_ARRAYS, List.of(RABlocks.POCKET_ARRAY_MARKER, RAItems.POCKET_ARRAY, RABlockEntities.POCKET_ARRAY_MARKER),
                    List.of("pocket_array"), List.of("recipes/pocket_array"), List.of("pocket_array")));

    /** Each group's blocks, items and block entities exist exactly when it is on, with its recipes and advancements. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void registryFollowsSwitches(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        for (Group g : GROUPS) {
            boolean on = g.feature().on();
            if (EXPECT_ALL_OFF && on) {
                helper.fail("Expected every group off but " + g.feature().key() + " is on");
                return;
            }
            for (DeferredHolder<?, ?> h : g.holders()) {
                if (h.isBound() != on) {
                    helper.fail(h.getId() + " registered=" + h.isBound() + " but " + g.feature().key() + "=" + on);
                    return;
                }
            }
            for (String r : g.recipes()) {
                if (server.getRecipeManager().byKey(RunicArraysMod.id(r)).isPresent() != on) {
                    helper.fail("Recipe runicarrays:" + r + " present != " + g.feature().key() + "=" + on);
                    return;
                }
            }
            for (String a : g.advancements()) {
                if ((server.getAdvancements().get(RunicArraysMod.id(a)) != null) != on) {
                    helper.fail("Advancement runicarrays:" + a + " present != " + g.feature().key() + "=" + on);
                    return;
                }
            }
        }
        // the attuning wand and recipe stay in every setup
        if (!RAItems.ATTUNING_WAND.isBound() || server.getRecipeManager().byKey(RunicArraysMod.id("attuning_wand")).isEmpty()) {
            helper.fail("Attuning Wand or its recipe is missing");
            return;
        }
        // the shared pickaxe tag still loads when it names blocks that are switched off
        if (!Blocks.STONE.defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            helper.fail("minecraft:mineable/pickaxe failed to load");
            return;
        }
        if (RAFeatures.SPELL_PYLONS.on() && !RABlocks.SPELL_PYLON.get().defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            helper.fail("Spell Pylon left out of mineable/pickaxe");
            return;
        }
        helper.succeed();
    }

    /**
     * With the switched-off groups' guide packs laid over the guide, every visible page only names registered items,
     * the hidden ones are hidden, and the book still opens. Also checks the all-off overlay on its own.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void guideHidesSwitchedOffPages(GameTestHelper helper) throws Exception {
        String chapters = resource("/assets/runicarrays/fundamentum/guide/chapters.json");
        Map<FId, String> base = new HashMap<>();
        for (String name : List.of("overview", "arcane_well", "attuning_wand", "spell_pylon", "spell_circle_node",
                "chain_relay", "pocket_array", "ward_mirror", "lenses", "datapacks")) {
            base.put(FId.of("runicarrays", name), resource("/assets/runicarrays/fundamentum/guide/" + name + ".md"));
        }
        // 1) the all-off overlay hides every feature page and parses cleanly
        Map<FId, String> allOff = new HashMap<>(base);
        for (Group g : GROUPS) overlay(allOff, g);
        Guides.Library off = Guides.build(allOff, Map.of("runicarrays", chapters));
        if (!off.problems().isEmpty()) {
            helper.fail("Guide-off pages have problems: " + off.problems());
            return;
        }
        for (Group g : GROUPS) {
            for (String p : g.guidePages()) {
                if (Guides.visible(off, off.pages().get(FId.of("runicarrays", p)), id -> false)) {
                    helper.fail("Guide page " + p + " still shows with " + g.feature().key() + " off");
                    return;
                }
            }
        }
        if (Guides.books(off, id -> false).isEmpty()) {
            helper.fail("The guide book vanished with every group off");
            return;
        }
        // 2) the overlay that matches this run's switches leaves no visible page naming a missing item
        Map<FId, String> now = new HashMap<>(base);
        for (Group g : GROUPS) if (!g.feature().on()) overlay(now, g);
        Guides.Library lib = Guides.build(now, Map.of("runicarrays", chapters));
        for (GuidePage page : lib.pages().values()) {
            if (!Guides.visible(lib, page, id -> false)) continue;
            for (FId item : page.items()) {
                if (!isItem(item)) {
                    helper.fail(page.id() + " is visible and names a switched-off item " + item);
                    return;
                }
            }
            for (GuidePage.Block block : page.blocks()) {
                if (block instanceof GuidePage.ItemEmbed e) {
                    for (FId item : e.items()) {
                        if (!isItem(item)) {
                            helper.fail(page.id() + " is visible and shows a switched-off item " + item);
                            return;
                        }
                    }
                }
            }
        }
        helper.succeed();
    }

    private static void overlay(Map<FId, String> pages, Group g) throws Exception {
        for (String p : g.guidePages()) {
            String text = resource("/featurepacks/" + g.feature().key() + "/assets/runicarrays/fundamentum/guide/" + p + ".md");
            if (text == null) throw new IllegalStateException("Missing guide-off page " + g.feature().key() + "/" + p);
            pages.put(FId.of("runicarrays", p), text);
        }
    }

    private static String resource(String path) throws Exception {
        try (InputStream in = RunicArraysMod.class.getResourceAsStream(path)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static boolean isItem(FId id) {
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()));
    }
}
