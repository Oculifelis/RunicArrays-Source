package dev.oculifelis.runicarrays.config;

import dev.oculifelis.runicarrays.block.entity.DeviceAccess;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.core.io.WritingMode;
import dev.oculifelis.runicarrays.RunicArraysMod;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Predicate;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.common.ForgeConfigSpec;

public final class RAConfig {
    /** Forge's own on/off entries also accept "true" in quotes, then crash when one is read. Here it counts as a wrong value. */
    public static final Predicate<Object> ON_OFF = value -> value instanceof Boolean;

    public static final ForgeConfigSpec SERVER_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;

    public static final ForgeConfigSpec.DoubleValue MANA_COST_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue COOLDOWN_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue MAX_PYLONS_PER_CHUNK;
    public static final ForgeConfigSpec.IntValue MAX_CHAIN_DEPTH;
    public static final ForgeConfigSpec.IntValue MAX_MIRROR_BOUNCES;
    public static final ForgeConfigSpec.IntValue WELL_MAX_MANA;
    public static final ForgeConfigSpec.IntValue WELL_LINK_RANGE;
    public static final ForgeConfigSpec.ConfigValue<Boolean> ALLOW_FRIENDLY_FIRE;
    public static final ForgeConfigSpec.ConfigValue<Boolean> FREE_UNLINKED_HAND_BOUNCE;
    public static final ForgeConfigSpec.IntValue POCKET_ARRAY_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> OWNER_MANA_FALLBACK;
    public static final ForgeConfigSpec.IntValue OWNER_MANA_RANGE;
    public static final ForgeConfigSpec.ConfigValue<Boolean> MIRROR_BEAMS;
    public static final ForgeConfigSpec.EnumValue<DeviceAccess.Access> DEVICE_ACCESS;

    public static final ForgeConfigSpec.DoubleValue CIRCLE_BLOOM_OPACITY;
    public static final ForgeConfigSpec.ConfigValue<Boolean> RENDER_IDLE_TETHERS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> GLOWING_CRYSTALS;
    public static final ForgeConfigSpec.DoubleValue PARTICLE_DENSITY;

    /** Feature switches, read once at game start (file runicarrays-common.toml). */
    public static final ForgeConfigSpec FEATURES_SPEC;
    public static final String FEATURES_FILE = "runicarrays-common.toml";
    public static final ForgeConfigSpec.ConfigValue<Boolean> SPELL_PYLONS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> SPELL_CIRCLES;
    public static final ForgeConfigSpec.ConfigValue<Boolean> WARD_MIRRORS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> ARCANE_WELLS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> CHAIN_RELAYS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> POCKET_ARRAYS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> MATERIAL_PACKS;
    public static final ForgeConfigSpec.ConfigValue<Boolean> JADE_COMPAT;

    static {
        ForgeConfigSpec.Builder features = new ForgeConfigSpec.Builder();
        features.comment("Feature groups. Read once when the game starts, so a change needs a restart.",
                "A switched-off group registers no blocks, items or block entities and runs none of its code.",
                "Its recipes, advancements, loot tables and guide pages are left out too.",
                "A server and every player joining it need the same switches.",
                "Spell lists, well fuels, mirror beams, school colours and other tables are datapack JSON and tags,",
                "so datapacks control those and they have no switch here.")
                .push("features");
        SPELL_PYLONS = features.comment("Runic Spell Pylons, the standing blocks that cast their scroll at targets in range.")
                .define("spellPylons", true, ON_OFF);
        SPELL_CIRCLES = features.comment("Spell Circle Nodes, the floor sigils that cast their scroll where they aim.")
                .define("spellCircles", true, ON_OFF);
        WARD_MIRRORS = features.comment("Ward Mirrors, the Redirect, Split and Overcharge lenses, projectile bouncing and mirror beams.")
                .define("wardMirrors", true, ON_OFF);
        ARCANE_WELLS = features.comment("Arcane Wells, the mana store linked casters draw from. With wells off, casters use their owner's mana",
                        "when ownerManaFallback in the server config is on.")
                .define("arcaneWells", true, ON_OFF);
        CHAIN_RELAYS = features.comment("Chain Relays, which pass a cast on to the next linked caster.")
                .define("chainRelays", true, ON_OFF);
        POCKET_ARRAYS = features.comment("The Pocket Folding Array, which saves spells from a built chain and sets them down anywhere.")
                .define("pocketArrays", true, ON_OFF);
        MATERIAL_PACKS = features.comment("The bundled material resource packs (Wizard's Tower, Arcane Anvil, Gilded Basalt, Inscriber's Workshop,",
                        "Ember Forge, Druid's Grove and Stormspire) in the resource pack list. Client side.")
                .define("materialPacks", true, ON_OFF);
        features.pop();
        features.comment("Support for other mods. Each one only loads when that mod is installed.").push("compat");
        JADE_COMPAT = features.comment("Jade: the Arcane Well mana bar in the Jade tooltip.")
                .define("jade", true, ON_OFF);
        features.pop();
        FEATURES_SPEC = features.build();

        ForgeConfigSpec.Builder server = new ForgeConfigSpec.Builder();
        server.push("casting");
        MANA_COST_MULTIPLIER = server.comment("Multiplies the mana a pylon or spell circle spends on each cast.")
                .defineInRange("manaCostMultiplier", 1.25, 0.1, 10.0);
        COOLDOWN_MULTIPLIER = server.comment("Multiplies the cooldown between casts of a pylon or circle.")
                .defineInRange("cooldownMultiplier", 1.25, 0.2, 10.0);
        MAX_PYLONS_PER_CHUNK = server.comment("Most Spell Pylons that can stand in one chunk.")
                .defineInRange("maxPylonsPerChunk", 12, 1, 1024);
        MAX_CHAIN_DEPTH = server.comment("Most links one cast can pass along a chain of casters and relays.")
                .defineInRange("maxChainDepth", 8, 1, 24);
        MAX_MIRROR_BOUNCES = server.comment("Most Ward Mirrors one projectile can bounce off.")
                .defineInRange("maxMirrorBounces", 4, 1, 12);
        WELL_MAX_MANA = server.comment("Mana an Arcane Well holds when full.")
                .defineInRange("wellMaxMana", 2000, 200, 100000);
        WELL_LINK_RANGE = server.comment("Farthest distance, in blocks, between an Arcane Well and a caster linked to it.")
                .defineInRange("wellLinkRange", 16, 4, 48);
        ALLOW_FRIENDLY_FIRE = server.comment("Array spells can hit their owner, the owner's team and tamed pets.")
                .define("allowFriendlyFire", false, ON_OFF);
        FREE_UNLINKED_HAND_BOUNCE = server.comment("A Ward Mirror with the Redirect lens and no linked well bounces spells cast by hand for free.")
                .define("freeUnlinkedHandBounce", true, ON_OFF);
        POCKET_ARRAY_COOLDOWN_TICKS = server.comment("Ticks before a Pocket Folding Array can be set down again (20 ticks = 1 second).")
                .defineInRange("pocketArrayCooldownTicks", 900, 40, 12000);
        OWNER_MANA_FALLBACK = server.comment("Pylons and spell circles draw on their owner's mana when the linked well runs dry or is missing.")
                .define("ownerManaFallback", true, ON_OFF);
        OWNER_MANA_RANGE = server.comment("How close the owner must be, in blocks, for a pylon or circle to draw on their mana.")
                .defineInRange("ownerManaRange", 24, 1, 256);
        MIRROR_BEAMS = server.comment("Ward Mirrors turn instant ray spells listed in runicarrays/mirror_beams.")
                .define("mirrorBeams", true, ON_OFF);
        DEVICE_ACCESS = server.comment("Who can change a Spell Pylon, Spell Circle, Ward Mirror or Chain-Cast Relay (scroll, mode, angle, lens and links), or link an Arcane Well to a block. OWNER is the player who placed it. TEAM adds that player's scoreboard team. EVERYONE lets anyone. Operators always can, and a block with no saved owner is open to everyone.")
                .defineEnum("deviceAccess", DeviceAccess.Access.TEAM);
        server.pop();
        SERVER_SPEC = server.build();

        ForgeConfigSpec.Builder client = new ForgeConfigSpec.Builder();
        client.push("visuals");
        CIRCLE_BLOOM_OPACITY = client.comment("How strong the glowing sigils of pylons, spell circles and pocket arrays are.")
                .defineInRange("circleBloomOpacity", 0.85, 0.1, 1.0);
        RENDER_IDLE_TETHERS = client.comment("Show the mana tethers between linked blocks while nothing is casting.")
                .define("renderIdleTethers", true, ON_OFF);
        GLOWING_CRYSTALS = client.comment("Floating crystals, mirror rings, relay pips and pocket array markers light themselves. Off: they take the light around the block.")
                .define("glowingCrystals", true, ON_OFF);
        PARTICLE_DENSITY = client.comment("Multiplies how many bright stretches run along mana and chain tethers. 0 hides them.",
                        "The game's own Particles setting also applies: half on Decreased, none on Minimal.")
                .defineInRange("particleDensity", 1.0, 0.0, 2.0);
        client.pop();
        CLIENT_SPEC = client.build();
    }

    private RAConfig() {}

    /** Reads runicarrays-common.toml, writing it with the defaults first when it is missing or incomplete. */
    public static void loadFeatures() {
        load(FMLPaths.CONFIGDIR.get().resolve(FEATURES_FILE), FEATURES_SPEC);
    }

    /**
     * Fills a spec from a file. A file that cannot be parsed is kept beside it with ".bak" on the end and a fresh one
     * is written, so a half-written file does not stay broken. The spec always ends up loaded, on defaults at worst.
     */
    public static void load(Path path, ForgeConfigSpec spec) {
        try {
            read(path, spec);
        } catch (ParsingException broken) {
            RunicArraysMod.LOGGER.error("{} is not valid TOML and was replaced with the defaults. The old file is now {}.bak",
                    path, path.getFileName(), broken);
            try {
                Files.move(path, path.resolveSibling(path.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
                read(path, spec);
            } catch (IOException | RuntimeException e) {
                RunicArraysMod.LOGGER.error("Could not replace {}", path, e);
            }
        } catch (RuntimeException e) {
            RunicArraysMod.LOGGER.error("Could not read or write {}", path, e);
        }
        if (!spec.isLoaded()) spec.setConfig(CommentedConfig.inMemory());
    }

    private static void read(Path path, ForgeConfigSpec spec) {
        try (CommentedFileConfig file = CommentedFileConfig.builder(path)
                .sync().preserveInsertionOrder().writingMode(WritingMode.REPLACE).build()) {
            file.load();
            spec.setConfig(file);
        }
    }

    /** Light for floating crystals: self-lit unless glowingCrystals is off. */
    public static int crystalLight(int packedLight) {
        return GLOWING_CRYSTALS.get() ? 0xF000F0 : packedLight; // LightTexture.FULL_BRIGHT, kept server-safe
    }
}
