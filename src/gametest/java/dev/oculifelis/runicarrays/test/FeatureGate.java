package dev.oculifelis.runicarrays.test;

import com.fundamentum.guide.Guides;
import com.fundamentum.port.FId;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.config.RAFeatures;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Lets the GameTests follow runicarrays-common.toml: a test that needs a switched-off group passes at once (the
 * switch tests check that the group is really gone), and the guide is built the way the client sees it, with the
 * switched-off groups' guide packs laid on top.
 */
final class FeatureGate {
    static final String GUIDE_DIR = "/assets/runicarrays/fundamentum/guide/";
    static final List<String> GUIDE_PAGES = List.of("overview", "arcane_well", "attuning_wand", "spell_pylon",
            "spell_circle_node", "chain_relay", "pocket_array", "ward_mirror", "lenses", "datapacks");

    /** Files each guide-off pack replaces, under fundamentum/guide/ (pages end in .md). */
    static final Map<RAFeatures, List<String>> PACK_FILES = new LinkedHashMap<>();
    static {
        PACK_FILES.put(RAFeatures.SPELL_PYLONS, List.of("spell_pylon.md", "overview.md", "chapters.json"));
        PACK_FILES.put(RAFeatures.SPELL_CIRCLES, List.of("spell_circle_node.md"));
        PACK_FILES.put(RAFeatures.WARD_MIRRORS, List.of("ward_mirror.md", "lenses.md"));
        PACK_FILES.put(RAFeatures.ARCANE_WELLS, List.of("arcane_well.md"));
        PACK_FILES.put(RAFeatures.CHAIN_RELAYS, List.of("chain_relay.md"));
        PACK_FILES.put(RAFeatures.POCKET_ARRAYS, List.of("pocket_array.md"));
    }

    /** The unlock the guide-off pages carry; nobody ever holds it. */
    static final FId FEATURE_OFF = FId.of("runicarrays", "feature_off");
    /** A player who has unlocked everything that can be unlocked. */
    static final Predicate<FId> EVERYTHING = id -> !FEATURE_OFF.equals(id);

    private FeatureGate() {}

    /** The block entity at a test position, as the type the caller expects. */
    @SuppressWarnings("unchecked")
    static <T extends BlockEntity> T blockEntity(GameTestHelper helper, BlockPos pos) {
        return (T) helper.getBlockEntity(pos);
    }

    /** True when every named group is on. Otherwise marks the test passed and returns false. */
    static boolean need(GameTestHelper helper, RAFeatures... groups) {
        for (RAFeatures f : groups) {
            if (!f.on()) {
                helper.succeed();
                return false;
            }
        }
        return true;
    }

    /** The group that owns a Runic Arrays item, block or recipe name, or null for the always-on Attuning Wand. */
    static RAFeatures groupOf(String name) {
        return switch (name) {
            case "spell_pylon" -> RAFeatures.SPELL_PYLONS;
            case "spell_circle_node" -> RAFeatures.SPELL_CIRCLES;
            case "ward_mirror", "redirect_lens", "split_lens", "overcharge_lens" -> RAFeatures.WARD_MIRRORS;
            case "arcane_well" -> RAFeatures.ARCANE_WELLS;
            case "chain_relay" -> RAFeatures.CHAIN_RELAYS;
            case "pocket_array" -> RAFeatures.POCKET_ARRAYS;
            default -> null;
        };
    }

    /**
     * True when the group is on and can work: relays need wells for mana, and Pocket Arrays need pylons or circles
     * to learn spells from. Recipes, recipe unlocks and guide pages follow this; registration follows on() alone.
     */
    static boolean usable(RAFeatures f) {
        if (!f.on()) return false;
        return switch (f) {
            case CHAIN_RELAYS -> RAFeatures.ARCANE_WELLS.on();
            case POCKET_ARRAYS -> RAFeatures.SPELL_PYLONS.on() || RAFeatures.SPELL_CIRCLES.on();
            default -> true;
        };
    }

    static boolean on(String name) {
        RAFeatures f = groupOf(name);
        return f == null || f.on();
    }

    /** The item's group is usable (see {@link #usable(RAFeatures)}), or it has no group. */
    static boolean usable(String name) {
        RAFeatures f = groupOf(name);
        return f == null || usable(f);
    }

    /** The guide as the client builds it when the groups matching {@code off} are switched off. */
    static Guides.Library guide(Predicate<RAFeatures> off) throws Exception {
        Map<FId, String> pages = new HashMap<>();
        for (String name : GUIDE_PAGES) pages.put(FId.of("runicarrays", name), required(GUIDE_DIR + name + ".md"));
        String chapters = required(GUIDE_DIR + "chapters.json");
        for (Map.Entry<RAFeatures, List<String>> e : PACK_FILES.entrySet()) {
            if (!off.test(e.getKey())) continue;
            for (String file : e.getValue()) {
                String text = required("/featurepacks/" + e.getKey().key() + "/assets/runicarrays/fundamentum/guide/" + file);
                if (file.equals("chapters.json")) chapters = text;
                else pages.put(FId.of("runicarrays", file.substring(0, file.length() - 3)), text);
            }
        }
        return Guides.build(pages, Map.of("runicarrays", chapters));
    }

    /** The guide for this run's switches. */
    static Guides.Library guideNow() throws Exception {
        return guide(f -> !usable(f));
    }

    static String resource(String path) throws Exception {
        try (InputStream in = RunicArraysMod.class.getResourceAsStream(path)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String required(String path) throws Exception {
        String text = resource(path);
        if (text == null) throw new IllegalStateException("Missing guide file " + path);
        return text;
    }
}
