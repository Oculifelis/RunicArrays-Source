package dev.oculifelis.runicarrays.data;

import io.redspace.ironsspellbooks.api.config.SpellConfigParameter;
import io.redspace.ironsspellbooks.api.config.SpellConfigManager;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import dev.oculifelis.runicarrays.network.VisualSettings;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.oculifelis.runicarrays.RunicArraysMod;
import io.redspace.ironsspellbooks.api.spells.SchoolType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.packs.PackResources;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.ICondition;

public final class RADataReload {
    /**
     * Ring texture is painted in the school's colours and multiplied by ringColor (white leaves it as painted); the
     * greyscale core texture is tinted by coreColor, the cast halo by secondaryColor.
     */
    public record SchoolStyle(ResourceLocation texture, ResourceLocation coreTexture, int primaryColor, int secondaryColor,
                              float spinSpeed, float ringScale, int ringColor, int coreColor) {
        public SchoolStyle(ResourceLocation texture, ResourceLocation coreTexture, int primaryColor, int secondaryColor, float spinSpeed, float ringScale) {
            this(texture, coreTexture, primaryColor, secondaryColor, spinSpeed, ringScale, 0xFFFFFF, primaryColor);
        }

        public float pr() { return ((primaryColor >> 16) & 0xFF) / 255.0f; }
        public float pg() { return ((primaryColor >> 8) & 0xFF) / 255.0f; }
        public float pb() { return (primaryColor & 0xFF) / 255.0f; }
    }

    public record SpellBehavior(
            float manaMultiplier,
            float cooldownMultiplier,
            float range,
            boolean allowMirrorBounce,
            boolean allowMirrorSplit,
            boolean allowPocketArray,
            boolean disabled
    ) {
        public static final SpellBehavior DEFAULT = new SpellBehavior(1.0f, 1.0f, 20.0f, true, true, true, false);
    }

    /** Colours and sizes for tethers, beads, rings and particles; one merged table from runicarrays/vfx_palette. */
    public record VfxPalette(int manaTether, int chainTether, int beadCore, int chainPulse, int wellRing, int wellParticle,
                             float tetherWidth, float beadSize) {
        public static final VfxPalette DEFAULT = new VfxPalette(0x3FD8C6, 0x9D65D4, 0xE6FFFB, 0xC9A2FF, 0x52D1C4, 0x52D1C4,
                0.016f, 0.05f);

        public static float r(int c) { return ((c >> 16) & 0xFF) / 255.0f; }
        public static float g(int c) { return ((c >> 8) & 0xFF) / 255.0f; }
        public static float b(int c) { return (c & 0xFF) / 255.0f; }
    }

    public static final ResourceLocation DEFAULT_CORE = RunicArraysMod.id("textures/vfx/circle_core.png");
    private static VfxPalette palette = VfxPalette.DEFAULT;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<ResourceLocation, SchoolStyle> SCHOOL_STYLE_MAP = new LinkedHashMap<>();
    private static final Map<ResourceLocation, SpellBehavior> SPELL_BEHAVIOR_MAP = new LinkedHashMap<>();
    /** Well fuels by item id, or by "item|potion" for one potion of a potion item. */
    private static final Map<String, WellFuel> WELL_FUEL_MAP = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Float> WELL_TRICKLE_MAP = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Float> MIRROR_BEAM_MAP = new LinkedHashMap<>();

    private static final Map<ResourceLocation, HeldSpell> HELD_SPELL_MAP = new LinkedHashMap<>();

    /** What a held spell costs while it burns, and how far away a pylon looks for a target to burn. */
    public record HeldSpell(float manaPerSecond, float manaPerLevel, float range) {
        public float perSecond(int level) { return Math.max(0f, manaPerSecond + manaPerLevel * (Math.max(1, level) - 1)); }
    }

    /** Mana one item gives a well; remainder is handed back (a glass bottle for potions), or null. */
    public record WellFuel(int mana, @org.jetbrains.annotations.Nullable ResourceLocation remainder) {}

    static {
        seedSchoolStyles();
        seedSpellBehaviors();
        seedWellFuels();
        seedWellTrickle();
        seedMirrorBeams();
    }

    private static void school(String id, int primary, int secondary, int core, float spin, float scale) {
        SCHOOL_STYLE_MAP.put(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", id),
                new SchoolStyle(RunicArraysMod.id("textures/vfx/circle_" + id + ".png"), DEFAULT_CORE, primary, secondary, spin, scale, 0xFFFFFF, core));
    }

    private static void seedSchoolStyles() {
        school("fire", 0xFF6A1A, 0xFFD166, 0xFFE680, 1.15f, 1.35f);
        school("ice", 0x6CE5FF, 0xE0FAFF, 0xEEFFFF, 0.90f, 1.35f);
        school("lightning", 0x7B8CFF, 0xE8EEFF, 0xFFF07A, 1.45f, 1.35f);
        school("ender", 0xC74BFF, 0xF3C4FF, 0x7CFFD0, 1.10f, 1.35f);
        school("blood", 0xD61C38, 0xFF758F, 0xFFC8CE, 1.05f, 1.35f);
        school("holy", 0xFFE066, 0xFFF9DB, 0xEAF6FF, 0.85f, 1.40f);
        school("nature", 0x4ADE80, 0xBBF7D0, 0xFFE8A0, 0.95f, 1.35f);
        school("evocation", 0xD8B4FE, 0xF5D0FE, 0xC77DFF, 1.00f, 1.35f);
        school("eldritch", 0x1FC4AE, 0x7AF7E4, 0xB4FFEE, 0.80f, 1.45f);
    }

    private static void seedSpellBehaviors() {
        // Default blacklisted teleport/UI spells
        SPELL_BEHAVIOR_MAP.put(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "recall"),
                new SpellBehavior(1f, 1f, 0f, false, false, false, true));
        SPELL_BEHAVIOR_MAP.put(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "portal"),
                new SpellBehavior(1f, 1f, 0f, false, false, false, true));
    }

    // Built-in copies of the shipped well_fuels, well_trickle and mirror_beams files: the client has no server data,
    // and a right-click must be claimed on both sides or a potion would also start drinking.
    private static void seedWellFuels() {
        fuel("irons_spellbooks:arcane_essence", null, 150);
        fuel("irons_spellbooks:common_ink", null, 250);
        fuel("irons_spellbooks:uncommon_ink", null, 450);
        fuel("irons_spellbooks:rare_ink", null, 750);
        fuel("irons_spellbooks:epic_ink", null, 1200);
        fuel("irons_spellbooks:legendary_ink", null, 2000);
        fuel("minecraft:potion", "irons_spellbooks:instant_mana_one", 200);
        fuel("minecraft:potion", "irons_spellbooks:instant_mana_two", 350);
        fuel("minecraft:potion", "irons_spellbooks:instant_mana_three", 500);
        fuel("minecraft:potion", "irons_spellbooks:instant_mana_four", 700);
    }

    private static void fuel(String item, @org.jetbrains.annotations.Nullable String potion, int mana) {
        WELL_FUEL_MAP.put(potion == null ? item : item + "|" + potion,
                new WellFuel(mana, potion == null ? null : ResourceLocation.withDefaultNamespace("glass_bottle")));
    }

    private static void seedWellTrickle() {
        WELL_TRICKLE_MAP.put(ResourceLocation.withDefaultNamespace("crying_obsidian"), 2.0f);
    }

    private static void seedMirrorBeams() {
        MIRROR_BEAM_MAP.put(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "ray_of_frost"), 30.0f);
        MIRROR_BEAM_MAP.put(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "eldritch_blast"), 30.0f);
        MIRROR_BEAM_MAP.put(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "soulfire_ray"), 30.0f);
    }

    public static final SimpleJsonResourceReloadListener SCHOOL_STYLES = new SimpleJsonResourceReloadListener(GSON, "runicarrays/school_styles") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            SCHOOL_STYLE_MAP.clear();
            seedSchoolStyles();
            for (var entry : packOrder(objects, manager, "runicarrays/school_styles", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "school_style");
                    if (!modConditionsMet(obj)) continue;   // style for an optional mod's school that is not installed
                    ResourceLocation school = ResourceLocation.parse(GsonHelper.getAsString(obj, "school"));
                    ResourceLocation tex = ResourceLocation.parse(GsonHelper.getAsString(obj, "texture", "runicarrays:textures/vfx/circle_universal.png"));
                    ResourceLocation core = ResourceLocation.parse(GsonHelper.getAsString(obj, "core_texture", DEFAULT_CORE.toString()));
                    int c1 = parseHex(GsonHelper.getAsString(obj, "primary_color", "#FFFFFF"), 0xFFFFFF);
                    int c2 = parseHex(GsonHelper.getAsString(obj, "secondary_color", "#E6F4FF"), c1);
                    float spin = GsonHelper.getAsFloat(obj, "spin_speed", 1.0f);
                    float scale = GsonHelper.getAsFloat(obj, "ring_scale", 1.35f);
                    int ring = color(obj, "ring_color", 0xFFFFFF);
                    int coreTint = color(obj, "core_color", c1);
                    SCHOOL_STYLE_MAP.put(school, new SchoolStyle(tex, core, c1, c2, spin, scale, ring, coreTint));
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid school style {}: {}", entry.getKey(), e.getMessage());
                }
            }
        }
    };

    public static final SimpleJsonResourceReloadListener SPELL_BEHAVIORS = new SimpleJsonResourceReloadListener(GSON, "runicarrays/spell_behavior") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            SPELL_BEHAVIOR_MAP.clear();
            seedSpellBehaviors();
            for (var entry : packOrder(objects, manager, "runicarrays/spell_behavior", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "spell_behavior");
                    ResourceLocation spell = ResourceLocation.parse(GsonHelper.getAsString(obj, "spell"));
                    SPELL_BEHAVIOR_MAP.put(spell, new SpellBehavior(
                            Math.max(0f, GsonHelper.getAsFloat(obj, "mana_multiplier", 1.0f)),
                            Math.max(0f, GsonHelper.getAsFloat(obj, "cooldown_multiplier", 1.0f)),
                            Math.max(0f, GsonHelper.getAsFloat(obj, "range", 20.0f)),
                            GsonHelper.getAsBoolean(obj, "allow_mirror_bounce", true),
                            GsonHelper.getAsBoolean(obj, "allow_mirror_split", true),
                            GsonHelper.getAsBoolean(obj, "allow_pocket_array", true),
                            GsonHelper.getAsBoolean(obj, "disabled", false)
                    ));
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid spell behavior {}: {}", entry.getKey(), e.getMessage());
                }
            }
        }
    };

    public static final SimpleJsonResourceReloadListener WELL_FUELS = new SimpleJsonResourceReloadListener(GSON, "runicarrays/well_fuels") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            WELL_FUEL_MAP.clear();
            seedWellFuels();
            for (var entry : packOrder(objects, manager, "runicarrays/well_fuels", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "well_fuel");
                    if (!modConditionsMet(obj)) continue;
                    ResourceLocation item = ResourceLocation.parse(GsonHelper.getAsString(obj, "item"));
                    String potion = obj.has("potion") ? ResourceLocation.parse(GsonHelper.getAsString(obj, "potion")).toString() : null;
                    int mana = GsonHelper.getAsInt(obj, "mana", 100);
                    ResourceLocation remainder = obj.has("remainder") ? ResourceLocation.parse(GsonHelper.getAsString(obj, "remainder")) : null;
                    String key = potion == null ? item.toString() : item + "|" + potion;
                    if (mana <= 0) WELL_FUEL_MAP.remove(key);
                    else WELL_FUEL_MAP.put(key, new WellFuel(mana, remainder));
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid well fuel {}: {}", entry.getKey(), e.getMessage());
                }
            }
        }
    };

    /** Blocks under a well that trickle mana into it each second. A value of 0 removes a block. */
    public static final SimpleJsonResourceReloadListener WELL_TRICKLE = new SimpleJsonResourceReloadListener(GSON, "runicarrays/well_trickle") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            WELL_TRICKLE_MAP.clear();
            seedWellTrickle();
            for (var entry : packOrder(objects, manager, "runicarrays/well_trickle", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "well_trickle");
                    if (!modConditionsMet(obj)) continue;
                    ResourceLocation block = ResourceLocation.parse(GsonHelper.getAsString(obj, "block"));
                    float mana = GsonHelper.getAsFloat(obj, "mana_per_second", 2.0f);
                    if (mana <= 0f) WELL_TRICKLE_MAP.remove(block);
                    else WELL_TRICKLE_MAP.put(block, mana);
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid well trickle {}: {}", entry.getKey(), e.getMessage());
                }
            }
        }
    };

    /** Held spells: mana per second at level 1, extra per level, and a pylon's range. A listed spell without a file pays Iron's own price. */
    public static final SimpleJsonResourceReloadListener HELD_SPELLS = new SimpleJsonResourceReloadListener(GSON, "runicarrays/held_spells") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            HELD_SPELL_MAP.clear();
            for (var entry : packOrder(objects, manager, "runicarrays/held_spells", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "held_spell");
                    if (!modConditionsMet(obj)) continue;
                    HELD_SPELL_MAP.put(ResourceLocation.parse(GsonHelper.getAsString(obj, "spell")), new HeldSpell(
                            Math.max(0f, GsonHelper.getAsFloat(obj, "mana_per_second")),
                            Math.max(0f, GsonHelper.getAsFloat(obj, "mana_per_second_per_level", 0f)),
                            Math.min(48f, Math.max(1f, GsonHelper.getAsFloat(obj, "range", 8f)))));
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid held spell {}: {}", entry.getKey(), e.getMessage());
                }
            }
        }
    };

    private static final Map<ResourceLocation, GrandShape> GRAND_SHAPE_MAP = new LinkedHashMap<>();
    private static List<GrandShape> grandShapes = List.of();

    /** Grand Array shapes by file name. A file with "disabled": true takes a shipped shape out. */
    public static final SimpleJsonResourceReloadListener GRAND_ARRAYS = new SimpleJsonResourceReloadListener(GSON, "runicarrays/grand_arrays") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            GRAND_SHAPE_MAP.clear();
            for (var entry : packOrder(objects, manager, "runicarrays/grand_arrays", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "grand_array");
                    if (!modConditionsMet(obj) || GsonHelper.getAsBoolean(obj, "disabled", false)) continue;
                    double min = clamp(GsonHelper.getAsDouble(obj, "min_radius", 3), 2, 12);
                    GRAND_SHAPE_MAP.put(entry.getKey(), new GrandShape(entry.getKey(),
                            (int) clamp(GsonHelper.getAsInt(obj, "circles"), 3, 12),
                            min, clamp(GsonHelper.getAsDouble(obj, "max_radius", 8), min, 12),
                            clamp(GsonHelper.getAsDouble(obj, "tolerance", 0.8), 0.1, 2),
                            GrandShape.Pattern.of(GsonHelper.getAsString(obj, "pattern")),
                            (int) clamp(GsonHelper.getAsInt(obj, "casts"), 1, 64),
                            clamp(GsonHelper.getAsDouble(obj, "spread", 0), 0, 32),
                            (int) clamp(GsonHelper.getAsInt(obj, "fire_ticks", 20), 1, 1200),
                            clamp(GsonHelper.getAsDouble(obj, "spell_power", 1), 0.05, 20),
                            (float) clamp(GsonHelper.getAsDouble(obj, "mana_multiplier", 3), 0, 1000),
                            (int) clamp(GsonHelper.getAsInt(obj, "charge_ticks", 100), 10, 12000),
                            (int) clamp(GsonHelper.getAsInt(obj, "cooldown_ticks", 1200), 20, 1728000)));
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid grand array {}: {}", entry.getKey(), e.getMessage());
                }
            }
            // Most circles first, so six circles are a hexagon and not one of the triangles inside it
            grandShapes = GRAND_SHAPE_MAP.values().stream().sorted(Comparator.comparingInt(GrandShape::circles).reversed()).toList();
        }
    };

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    public static List<GrandShape> grandShapes() { return grandShapes; }

    @org.jetbrains.annotations.Nullable
    public static GrandShape grandShape(@org.jetbrains.annotations.Nullable ResourceLocation id) { return id == null ? null : GRAND_SHAPE_MAP.get(id); }

    /** The held spell's row, or Iron's own price (it charges a held spell twice a second) with a reach of 8 blocks. */
    public static HeldSpell heldSpell(AbstractSpell spell) {
        HeldSpell row = HELD_SPELL_MAP.get(spell.getSpellResource());
        return row != null ? row : new HeldSpell(spell.getManaCost(1) * 2f, Math.max(0, spell.getManaCost(2) - spell.getManaCost(1)) * 2f, 8f);
    }

    /** Instant ray spells a Ward Mirror turns, with the ray's reach in blocks. A range of 0 removes a spell. */
    public static final SimpleJsonResourceReloadListener MIRROR_BEAMS = new SimpleJsonResourceReloadListener(GSON, "runicarrays/mirror_beams") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            MIRROR_BEAM_MAP.clear();
            seedMirrorBeams();
            for (var entry : packOrder(objects, manager, "runicarrays/mirror_beams", makeConditionalOps())) {
                try {
                    JsonObject obj = GsonHelper.convertToJsonObject(entry.getValue(), "mirror_beam");
                    if (!modConditionsMet(obj)) continue;
                    ResourceLocation spell = ResourceLocation.parse(GsonHelper.getAsString(obj, "spell"));
                    float range = GsonHelper.getAsFloat(obj, "range", 30.0f);
                    if (range <= 0f) MIRROR_BEAM_MAP.remove(spell);
                    else MIRROR_BEAM_MAP.put(spell, range);
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid mirror beam {}: {}", entry.getKey(), e.getMessage());
                }
            }
        }
    };

    public static final SimpleJsonResourceReloadListener VFX_PALETTE = new SimpleJsonResourceReloadListener(GSON, "runicarrays/vfx_palette") {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
            VfxPalette p = VfxPalette.DEFAULT;
            for (var entry : packOrder(objects, manager, "runicarrays/vfx_palette", makeConditionalOps())) {   // later files override only the fields they set
                try {
                    JsonObject o = GsonHelper.convertToJsonObject(entry.getValue(), "vfx_palette");
                    p = new VfxPalette(
                            color(o, "mana_tether", p.manaTether()),
                            color(o, "chain_tether", p.chainTether()),
                            color(o, "bead_core", p.beadCore()),
                            color(o, "chain_pulse", p.chainPulse()),
                            color(o, "well_ring", p.wellRing()),
                            color(o, "well_particle", p.wellParticle()),
                            Math.max(0.002f, GsonHelper.getAsFloat(o, "tether_width", p.tetherWidth())),
                            Math.max(0.0f, GsonHelper.getAsFloat(o, "bead_size", p.beadSize())));
                } catch (Exception e) {
                    RunicArraysMod.LOGGER.warn("Skipping invalid vfx palette {}: {}", entry.getKey(), e.getMessage());
                }
            }
            palette = p;
        }
    };

    /**
     * The entries of one reload in pack order (lowest priority first), so a later datapack's file wins over the
     * shipped one even under its own file name. Files whose "neoforge:conditions" are false are left out; every
     * NeoForge condition type works, nested and inverted ones included.
     */
    static List<Map.Entry<ResourceLocation, JsonElement>> packOrder(Map<ResourceLocation, JsonElement> objects,
                                                                    ResourceManager manager, String directory,
                                                                    ConditionalOps<JsonElement> ops) {
        List<String> packs = manager.listPacks().map(PackResources::packId).toList();
        Map<ResourceLocation, Integer> rank = new HashMap<>();
        for (ResourceLocation id : objects.keySet()) {
            ResourceLocation file = id.withPath(directory + "/" + id.getPath() + ".json");
            rank.put(id, manager.getResource(file).map(r -> packs.indexOf(r.sourcePackId())).orElse(-1));
        }
        List<Map.Entry<ResourceLocation, JsonElement>> out = new ArrayList<>();
        for (var entry : objects.entrySet()) {
            if (conditionsMet(ops, entry.getValue())) out.add(entry);
        }
        out.sort(Comparator.comparingInt((Map.Entry<ResourceLocation, JsonElement> e) -> rank.getOrDefault(e.getKey(), -1))
                .thenComparing(e -> e.getKey().toString()));
        return out;
    }

    private static boolean conditionsMet(ConditionalOps<JsonElement> ops, JsonElement element) {
        try {
            return ICondition.conditionsMatched(ops, element);
        } catch (RuntimeException e) {
            // A condition type this side does not know: fall back to the plain mod-loaded check.
            return !element.isJsonObject() || modConditionsMet(element.getAsJsonObject());
        }
    }

    private static int color(JsonObject o, String key, int fallback) {
        return o.has(key) ? parseHex(GsonHelper.getAsString(o, key), fallback) : fallback;
    }

    public static VfxPalette palette() {
        return palette;
    }

    private static int parseHex(String hex, int fallback) {
        try {
            String clean = hex.startsWith("#") ? hex.substring(1) : hex;
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** True when a data-driven or built-in style exists for this school id (compat styles only load with their mod). */
    public static boolean hasSchoolStyle(ResourceLocation school) {
        return SCHOOL_STYLE_MAP.containsKey(school);
    }

    /**
     * Honours "neoforge:mod_loaded" entries in a "neoforge:conditions" array. NeoForge normally strips such files before
     * apply(); this keeps an optional school's style out of the map even if one slips through.
     */
    static boolean modConditionsMet(JsonObject obj) {
        if (!obj.has("neoforge:conditions") || !obj.get("neoforge:conditions").isJsonArray()) return true;
        for (JsonElement el : obj.getAsJsonArray("neoforge:conditions")) {
            if (!el.isJsonObject()) continue;
            JsonObject c = el.getAsJsonObject();
            if ("neoforge:mod_loaded".equals(GsonHelper.getAsString(c, "type", ""))
                    && !ModList.get().isLoaded(GsonHelper.getAsString(c, "modid", ""))) return false;
        }
        return true;
    }

    private static volatile VisualSettings clientVisuals = new VisualSettings(Map.copyOf(SCHOOL_STYLE_MAP), VfxPalette.DEFAULT,
            Set.copyOf(WELL_FUEL_MAP.keySet()));

    public static VisualSettings serverVisuals() {
        return new VisualSettings(Collections.unmodifiableMap(new LinkedHashMap<>(SCHOOL_STYLE_MAP)), palette,
                Collections.unmodifiableSet(new LinkedHashSet<>(WELL_FUEL_MAP.keySet())));
    }

    /** Client: whether the server counts this item as well fuel (from the fuel list it sent at login and reload). */
    public static boolean clientIsWellFuel(ItemStack stack) {
        String key = fuelKey(stack);
        if (key == null) return false;
        Set<String> fuels = clientVisuals.fuels();
        return fuels.contains(key) || fuels.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    /** "item|potion" for a potion item that has a potion, else the item id; null for an empty stack. */
    @org.jetbrains.annotations.Nullable
    private static String fuelKey(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents != null && contents.potion().isPresent()) {
            var key = contents.potion().get().unwrapKey();
            if (key.isPresent()) return item + "|" + key.get().location();
        }
        return item;
    }
    public static void setClientVisuals(VisualSettings packet) { clientVisuals = packet; }
    public static VfxPalette clientPalette() { return clientVisuals.palette(); }
    public static SchoolStyle clientStyle(SchoolType school) { return lookup(school, clientVisuals.styles()); }
    public static SchoolStyle getSchoolStyle(SchoolType school) { return lookup(school, SCHOOL_STYLE_MAP); }

    /** ISS returns its global fallback before it has built per-spell config (including on GameTest servers). */
    public static SchoolType schoolOf(AbstractSpell spell) {
        var school = spell.getSchoolType();
        var declared = spell.getDefaultConfig().schoolResource;
        if (school != SpellConfigParameter.SCHOOL.defaultValue().get() || declared == null || declared.equals(school.getId())) return school;
        var original = SpellConfigManager.getSpellDefaultConfigValue(spell, SpellConfigParameter.SCHOOL);
        if (original == school && SchoolRegistry.REGISTRY.containsKey(declared)) return SchoolRegistry.getSchool(declared);
        return school;
    }

    private static SchoolStyle lookup(SchoolType school, Map<ResourceLocation, SchoolStyle> styles) {
        if (school == null) {
            return new SchoolStyle(RunicArraysMod.id("textures/vfx/circle_universal.png"), DEFAULT_CORE, 0x8CE8FF, 0xFFFFFF, 1.0f, 1.35f, 0xFFFFFF, 0x8CE8FF);
        }
        SchoolStyle found = styles.get(school.getId());
        if (found != null) return found;
        Vector3f tc = school.getTargetingColor();
        int r = Math.min(255, Math.max(0, (int) (tc.x() * 255)));
        int g = Math.min(255, Math.max(0, (int) (tc.y() * 255)));
        int b = Math.min(255, Math.max(0, (int) (tc.z() * 255)));
        int rgb = (r << 16) | (g << 8) | b;
        // Schools from other mods: the silver universal ring takes the school's colour, the core stays near white so it reads on top
        return new SchoolStyle(RunicArraysMod.id("textures/vfx/circle_universal.png"), DEFAULT_CORE, rgb, 0xFFFFFF, 1.0f, 1.35f, rgb, 0xF4FBFF);
    }

    public static SpellBehavior getSpellBehavior(ResourceLocation spellId) {
        return SPELL_BEHAVIOR_MAP.getOrDefault(spellId, SpellBehavior.DEFAULT);
    }

    @org.jetbrains.annotations.Nullable
    public static WellFuel getWellFuel(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents != null && contents.potion().isPresent()) {
            var key = contents.potion().get().unwrapKey();
            if (key.isPresent()) {
                WellFuel byPotion = WELL_FUEL_MAP.get(item + "|" + key.get().location());
                if (byPotion != null) return byPotion;
            }
        }
        return WELL_FUEL_MAP.get(item);
    }

    public static int getWellFuelMana(ItemStack stack) {
        WellFuel fuel = getWellFuel(stack);
        return fuel == null ? 0 : fuel.mana();
    }

    /** Mana per second a well gains from the block under it. */
    public static float getWellTrickle(BlockState below) {
        return WELL_TRICKLE_MAP.getOrDefault(BuiltInRegistries.BLOCK.getKey(below.getBlock()), 0f);
    }

    /** Reach of an instant ray spell a mirror can turn, or 0 when the spell is not a mirror beam. */
    public static float getMirrorBeamRange(ResourceLocation spellId) {
        return MIRROR_BEAM_MAP.getOrDefault(spellId, 0f);
    }

    private RADataReload() {}
}
