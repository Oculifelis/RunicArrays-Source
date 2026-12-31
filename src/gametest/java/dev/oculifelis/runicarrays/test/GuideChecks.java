package dev.oculifelis.runicarrays.test;

import com.fundamentum.guide.GuidePage;
import com.fundamentum.guide.Guides;
import com.fundamentum.port.FId;
import dev.oculifelis.runicarrays.config.RAFeatures;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;

/** The guide checks. The only test class that names Fundamentum's own classes, so the rest runs without it. */
final class GuideChecks {
    /** The unlock the guide-off pages carry; nobody ever holds it. */
    static final FId FEATURE_OFF = FId.of("runicarrays", "feature_off");
    /** A player who has unlocked everything that can be unlocked. */
    static final Predicate<FId> EVERYTHING = id -> !FEATURE_OFF.equals(id);

    private GuideChecks() {}

    /** The guide as the client builds it when the groups matching {@code off} are switched off. */
    static Guides.Library guide(Predicate<RAFeatures> off) throws Exception {
        Map<FId, String> pages = new HashMap<>();
        for (String name : FeatureGate.GUIDE_PAGES) pages.put(FId.of("runicarrays", name), required(FeatureGate.GUIDE_DIR + name + ".md"));
        String chapters = required(FeatureGate.GUIDE_DIR + "chapters.json");
        for (Map.Entry<RAFeatures, List<String>> e : FeatureGate.PACK_FILES.entrySet()) {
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
        return guide(f -> !FeatureGate.usable(f));
    }

    static void hidesSwitchedOffPages(GameTestHelper helper) throws Exception {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (List<String> files : FeatureGate.PACK_FILES.values()) {
            for (String f : files) {
                if (!seen.add(f)) {
                    helper.fail("Two guide-off packs replace " + f + "; only the top one would apply");
                    return;
                }
            }
        }
        String overview = FeatureGate.resource(FeatureGate.GUIDE_DIR + "overview.md");
        String overviewOff = FeatureGate.resource("/featurepacks/spell_pylons/assets/runicarrays/fundamentum/guide/overview.md");
        // The pylons-off overview is its own first-cast page (built around a Spell Circle): same page id and
        // chapter, the always-on wand as icon, and no word of the switched-off pylon.
        if (overview == null || overviewOff == null
                || !overviewOff.contains("icon: runicarrays:attuning_wand") || !overviewOff.contains("chapter: start")
                || overviewOff.contains("spell_pylon") || overviewOff.contains("Spell Pylon")) {
            helper.fail("The pylons-off overview must keep its place, use the wand icon and never name the pylon");
            return;
        }
        // 1) the all-off overlay hides every feature page and parses cleanly
        Guides.Library off = guide(f -> true);
        if (!off.problems().isEmpty()) {
            helper.fail("Guide-off pages have problems: " + off.problems());
            return;
        }
        for (FeatureSwitchTests.Group g : FeatureSwitchTests.GROUPS) {
            for (String p : g.guidePages()) {
                if (Guides.visible(off, off.pages().get(FId.of("runicarrays", p)), EVERYTHING)) {
                    helper.fail("Guide page " + p + " still shows with " + g.feature().key() + " off");
                    return;
                }
            }
        }
        if (Guides.books(off, EVERYTHING).isEmpty()) {
            helper.fail("The guide book vanished with every group off");
            return;
        }
        String bad = shownIcons(off, true);
        if (bad != null) {
            helper.fail("All off: " + bad);
            return;
        }
        // 2) the overlay that matches this run's switches leaves nothing shown that names a missing item
        Guides.Library lib = guideNow();
        bad = shownIcons(lib, false);
        if (bad != null) {
            helper.fail(bad);
            return;
        }
        for (GuidePage page : lib.pages().values()) {
            if (!Guides.visible(lib, page, EVERYTHING)) continue;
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

    static void pagesLoad(GameTestHelper helper) throws Exception {
        Guides.Library lib = guideNow();
        if (!lib.problems().isEmpty()) {
            helper.fail("Guide problems: " + lib.problems());
            return;
        }
        Guides.Book book = lib.books().get("runicarrays");
        if (book == null || book.chapters().size() != 4 || lib.pages().size() != FeatureGate.GUIDE_PAGES.size()) {
            helper.fail("Expected one Runic Arrays book with 4 chapters and " + FeatureGate.GUIDE_PAGES.size() + " pages");
            return;
        }
        if (book.icon() == null || !isItem(book.icon())) {
            helper.fail("Guide book icon is not an item: " + book.icon());
            return;
        }
        if (Guides.books(lib, EVERYTHING).isEmpty()) {
            helper.fail("The Runic Arrays guide shows no pages");
            return;
        }
        boolean allOn = java.util.Arrays.stream(RAFeatures.values()).allMatch(RAFeatures::on);
        if (allOn && Guides.chapters(lib, "runicarrays", EVERYTHING).size() != 4) {
            helper.fail("With every group on all 4 guide chapters should show");
            return;
        }
        for (Guides.Chapter c : Guides.chapters(lib, "runicarrays", EVERYTHING)) {
            if (c.icon() == null || !isItem(c.icon())) {
                helper.fail("Shown chapter " + c.id() + " icon is not an item: " + c.icon());
                return;
            }
        }
        for (GuidePage page : lib.pages().values()) {
            for (GuidePage.Block block : page.blocks()) {
                for (GuidePage.Span span : GuidePage.spans(block)) {
                    if (span.link() != null && !lib.pages().containsKey(span.link())) {
                        helper.fail(page.id() + " links to a missing page: " + span.link());
                        return;
                    }
                }
            }
            if (!Guides.visible(lib, page, EVERYTHING)) continue;
            if (page.icon() != null && !isItem(page.icon())) {
                helper.fail(page.id() + " icon is not an item: " + page.icon());
                return;
            }
            for (FId item : page.items()) {
                if (!isItem(item)) {
                    helper.fail(page.id() + " names an unknown item: " + item);
                    return;
                }
            }
            for (GuidePage.Block block : page.blocks()) {
                if (block instanceof GuidePage.ItemEmbed embed) {
                    for (FId item : embed.items()) {
                        if (!isItem(item)) {
                            helper.fail(page.id() + " shows an unknown item: " + item);
                            return;
                        }
                    }
                }
            }
        }
        String[] covered = {"spell_pylon", "spell_circle_node", "ward_mirror", "arcane_well", "chain_relay",
                "attuning_wand", "redirect_lens", "split_lens", "overcharge_lens", "pocket_array", "array_keystone"};
        for (String item : covered) {
            if (!FeatureGate.usable(item)) continue;
            if (Guides.pageFor(lib, FId.of("runicarrays", item), EVERYTHING) == null) {
                helper.fail("No guide page explains runicarrays:" + item);
                return;
            }
        }
        helper.succeed();
    }

    /**
     * The book icon, the shown chapters' icons and the shown pages' icons, checked against Runic Arrays' own items
     * (a switched-off item would show as a plain book). With {@code allOff} a Runic Arrays icon must be the Attuning
     * Wand, the one item that is never switched off, so this holds in any run.
     */
    private static String shownIcons(Guides.Library lib, boolean allOff) {
        Guides.Book book = lib.books().get("runicarrays");
        if (book == null) return "no Runic Arrays book";
        if (!iconOk(book.icon(), allOff)) return "guide book icon would be missing: " + book.icon();
        for (Guides.Chapter c : Guides.chapters(lib, "runicarrays", EVERYTHING)) {
            if (!iconOk(c.icon(), allOff)) return "chapter " + c.id() + " icon would be missing: " + c.icon();
        }
        for (GuidePage page : lib.pages().values()) {
            if (!Guides.visible(lib, page, EVERYTHING)) continue;
            if (page.icon() != null && !iconOk(page.icon(), allOff)) return page.id() + " icon would be missing: " + page.icon();
        }
        return null;
    }

    private static boolean iconOk(FId icon, boolean allOff) {
        if (icon == null) return false;
        if (allOff && icon.namespace().equals("runicarrays")) return icon.path().equals("attuning_wand");
        return isItem(icon);
    }

    private static boolean isItem(FId id) {
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()));
    }

    private static String required(String path) throws Exception {
        String text = FeatureGate.resource(path);
        if (text == null) throw new IllegalStateException("Missing guide file " + path);
        return text;
    }
}
