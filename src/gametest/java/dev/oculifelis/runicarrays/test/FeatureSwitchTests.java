package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RAItems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.RegistryObject;

/**
 * Feature switches in runicarrays-common.toml. Runs in the normal GameTest server (all groups on) and alone in
 * runGameTestServerOff (every group off, -Drunicarrays.expectAllOff=true), so each check holds either way.
 */
@GameTestHolder("runicarrays_cfg")
@PrefixGameTestTemplate(false)
public class FeatureSwitchTests {
    private static final boolean EXPECT_ALL_OFF = Boolean.getBoolean("runicarrays.expectAllOff");

    record Group(RAFeatures feature, List<RegistryObject<?>> holders, List<String> recipes,
                         List<String> advancements, List<String> guidePages) {}

    static final List<Group> GROUPS = List.of(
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
            for (RegistryObject<?> h : g.holders()) {
                if (h.isPresent() != on) {
                    helper.fail(h.getId() + " registered=" + h.isPresent() + " but " + g.feature().key() + "=" + on);
                    return;
                }
            }
            for (String r : g.recipes()) {
                boolean usable = FeatureGate.usable(g.feature());
                if (server.getRecipeManager().byKey(RunicArraysMod.id(r)).isPresent() != usable) {
                    helper.fail("Recipe runicarrays:" + r + " present != usable " + g.feature().key() + "=" + usable);
                    return;
                }
            }
            for (String a : g.advancements()) {
                // a child advancement also carries its parents' conditions, so it needs every group it names
                boolean want = FeatureGate.usable(g.feature()) && advancementGroupsOn(a);
                if ((server.getAdvancements().getAdvancement(RunicArraysMod.id(a)) != null) != want) {
                    helper.fail("Advancement runicarrays:" + a + " present != expected " + want);
                    return;
                }
            }
        }
        // the attuning wand and recipe stay in every setup
        if (!RAItems.ATTUNING_WAND.isPresent() || server.getRecipeManager().byKey(RunicArraysMod.id("attuning_wand")).isEmpty()) {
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

    /** Every device of a group that is on drops itself when mined; loot goes through runicarrays:drops item tags. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void devicesDropThemselves(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        for (RegistryObject<? extends Block> block : List.of(RABlocks.SPELL_PYLON, RABlocks.SPELL_CIRCLE_NODE, RABlocks.WARD_MIRROR,
                RABlocks.ARCANE_WELL, RABlocks.CHAIN_RELAY)) {
            if (!block.isPresent()) continue;
            List<ItemStack> drops = Block.getDrops(block.get().defaultBlockState(), helper.getLevel(), at, null);
            if (drops.size() != 1 || !drops.get(0).is(block.get().asItem()) || drops.get(0).getCount() != 1) {
                helper.fail(block.getId() + " must drop itself once, dropped " + drops);
                return;
            }
        }
        helper.succeed();
    }

    /** Every shipped recipe of a usable group loads and makes the item it is named after, in the shipped amount. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void recipesMakeTheirItems(GameTestHelper helper) {
        var level = helper.getLevel();
        for (String name : List.of("attuning_wand", "spell_pylon", "spell_circle_node", "ward_mirror", "redirect_lens", "split_lens",
                "overcharge_lens", "arcane_well", "chain_relay", "pocket_array")) {
            if (!FeatureGate.usable(name)) continue;
            var recipe = level.getServer().getRecipeManager().byKey(RunicArraysMod.id(name)).orElse(null);
            if (recipe == null) {
                helper.fail("Recipe runicarrays:" + name + " did not load");
                return;
            }
            ItemStack made = recipe.getResultItem(level.registryAccess());
            int count = name.equals("spell_circle_node") || name.equals("chain_relay") ? 2 : 1;
            if (!RunicArraysMod.id(name).equals(BuiltInRegistries.ITEM.getKey(made.getItem())) || made.getCount() != count) {
                helper.fail("Recipe runicarrays:" + name + " makes " + made);
                return;
            }
        }
        helper.succeed();
    }

    /** Missing, half-written, wrong-typed and good feature files all leave the switches readable. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void featureFileSurvivesDamage(GameTestHelper helper) throws Exception {
        var builder = new ForgeConfigSpec.Builder();
        builder.push("features");
        var pylons = builder.define("spellPylons", true, RAConfig.ON_OFF);
        var circles = builder.define("spellCircles", true, RAConfig.ON_OFF);
        builder.pop();
        ForgeConfigSpec spec = builder.build();
        Path dir = Files.createTempDirectory("runicarrays-config");
        Path file = dir.resolve("features.toml");
        Path backup = dir.resolve("features.toml.bak");
        try {
            RAConfig.load(file, spec);
            helper.assertTrue(pylons.get() && circles.get() && Files.readString(file).contains("spellCircles"), "A missing file must be written with the defaults");
            Files.writeString(file, "[features]\nspellPylons = false\n");
            RAConfig.load(file, spec);
            helper.assertTrue(!pylons.get() && circles.get() && Files.readString(file).contains("spellCircles"), "An incomplete file must keep its values and gain the rest");
            helper.assertTrue(!Files.exists(backup), "A readable file must not be backed up");
            String broken = "[features]\nspellPylons = fals";
            Files.writeString(file, broken);
            RAConfig.load(file, spec);
            helper.assertTrue(pylons.get() && circles.get(), "A half-written file must fall back to the defaults");
            helper.assertTrue(Files.readString(backup).equals(broken), "The half-written file must be kept as a backup");
            helper.assertTrue(Files.readString(file).contains("spellCircles"), "A fresh file must replace the half-written one");
            Files.writeString(file, "[features]\nspellPylons = \"off\"\nspellCircles = false\n");
            RAConfig.load(file, spec);
            helper.assertTrue(pylons.get() && !circles.get(), "Only the wrong-typed value may go back to its default");
            Files.writeString(file, "[features]\nspellPylons = \"false\"\nspellCircles = false\n");
            RAConfig.load(file, spec);
            helper.assertTrue(pylons.get() && !circles.get(), "A quoted value must go back to its default, not crash");
            helper.assertTrue(RAConfig.SERVER_SPEC.isLoaded() && RAConfig.DEVICE_ACCESS.get() != null, "The server config must be readable");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(backup);
            Files.deleteIfExists(dir);
        }
        helper.succeed();
    }

    /** True when every runicarrays:feature condition in the advancement's file names a group that is on. */
    private static boolean advancementGroupsOn(String name) {
        String json;
        try {
            json = FeatureGate.resource("/data/runicarrays/advancements/" + name + ".json");
        } catch (Exception e) {
            return true;
        }
        if (json == null) return true;
        // an "or" block passes when any group in it is on; usable() covers the one in use (pylons or circles)
        json = json.replaceAll("(?s)\\{\\s*\"type\"\\s*:\\s*\"forge:or\".*?\\]\\s*\\}", "");
        var m = java.util.regex.Pattern.compile("\"feature\"\\s*:\\s*\"([a-z_]+)\"").matcher(json);
        while (m.find()) {
            if (!RAFeatures.byKey(m.group(1)).map(RAFeatures::on).orElse(true)) return false;
        }
        return true;
    }

    /**
     * With the switched-off groups' guide packs laid over the guide (as the client stacks them), every shown page,
     * chapter and the book icon only name registered items, the hidden pages are hidden, and the book still opens.
     * Also checks the all-off overlay on its own, that no two packs replace the same file, and that the pylons-off
     * copy of the overview only differs from the real one in its icon.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void guideHidesSwitchedOffPages(GameTestHelper helper) throws Exception {
        if (FeatureGate.guideInstalled(helper)) GuideChecks.hidesSwitchedOffPages(helper);
    }
}
