package dev.oculifelis.runicarrays.config;

import dev.oculifelis.runicarrays.block.entity.DeviceAccess;
import java.util.function.Predicate;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class RAConfig {
    /** NeoForge's own on/off entries also accept "true" in quotes, then crash when one is read. Here it counts as a wrong value. */
    public static final Predicate<Object> ON_OFF = value -> value instanceof Boolean;

    public static final ModConfigSpec SERVER_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    public static final ModConfigSpec.DoubleValue MANA_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue COOLDOWN_MULTIPLIER;
    public static final ModConfigSpec.IntValue MAX_PYLONS_PER_CHUNK;
    public static final ModConfigSpec.IntValue MAX_CHAIN_DEPTH;
    public static final ModConfigSpec.IntValue MAX_MIRROR_BOUNCES;
    public static final ModConfigSpec.IntValue WELL_MAX_MANA;
    public static final ModConfigSpec.IntValue WELL_LINK_RANGE;
    public static final ModConfigSpec.ConfigValue<Boolean> ALLOW_FRIENDLY_FIRE;
    public static final ModConfigSpec.ConfigValue<Boolean> FREE_UNLINKED_HAND_BOUNCE;
    public static final ModConfigSpec.IntValue POCKET_ARRAY_COOLDOWN_TICKS;
    public static final ModConfigSpec.ConfigValue<Boolean> OWNER_MANA_FALLBACK;
    public static final ModConfigSpec.IntValue OWNER_MANA_RANGE;
    public static final ModConfigSpec.ConfigValue<Boolean> MIRROR_BEAMS;
    public static final ModConfigSpec.EnumValue<DeviceAccess.Access> DEVICE_ACCESS;
    public static final ModConfigSpec.ConfigValue<Boolean> STRIDE_MODE;
    public static final ModConfigSpec.ConfigValue<Boolean> HELD_CASTS;
    public static final ModConfigSpec.IntValue HELD_CASTS_PER_AREA;
    public static final ModConfigSpec.IntValue GRAND_ARRAY_MAX_CASTS;
    public static final ModConfigSpec.IntValue GRAND_ARRAY_RANGE;

    public static final ModConfigSpec.DoubleValue CIRCLE_BLOOM_OPACITY;
    public static final ModConfigSpec.ConfigValue<Boolean> RENDER_IDLE_TETHERS;
    public static final ModConfigSpec.ConfigValue<Boolean> GLOWING_CRYSTALS;
    public static final ModConfigSpec.DoubleValue PARTICLE_DENSITY;

    /** Feature switches, read once at game start (file runicarrays-common.toml). */
    public static final ModConfigSpec FEATURES_SPEC;
    public static final String FEATURES_FILE = "runicarrays-common.toml";
    public static final ModConfigSpec.ConfigValue<Boolean> SPELL_PYLONS;
    public static final ModConfigSpec.ConfigValue<Boolean> SPELL_CIRCLES;
    public static final ModConfigSpec.ConfigValue<Boolean> WARD_MIRRORS;
    public static final ModConfigSpec.ConfigValue<Boolean> ARCANE_WELLS;
    public static final ModConfigSpec.ConfigValue<Boolean> CHAIN_RELAYS;
    public static final ModConfigSpec.ConfigValue<Boolean> POCKET_ARRAYS;
    public static final ModConfigSpec.ConfigValue<Boolean> GRAND_ARRAYS;
    public static final ModConfigSpec.ConfigValue<Boolean> MATERIAL_PACKS;
    public static final ModConfigSpec.ConfigValue<Boolean> JADE_COMPAT;

    static {
        ModConfigSpec.Builder features = new ModConfigSpec.Builder();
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
        GRAND_ARRAYS = features.comment("The Array Keystone, which joins Inscribed Spell Circles into one Grand Array. It needs spellCircles on too.")
                .define("grandArrays", true, ON_OFF);
        MATERIAL_PACKS = features.comment("The bundled material resource packs (Wizard's Tower, Arcane Anvil, Gilded Basalt, Inscriber's Workshop,",
                        "Ember Forge, Druid's Grove and Stormspire) in the resource pack list. Client side.")
                .define("materialPacks", true, ON_OFF);
        features.pop();
        features.comment("Support for other mods. Each one only loads when that mod is installed.").push("compat");
        JADE_COMPAT = features.comment("Jade: the Arcane Well mana bar in the Jade tooltip.")
                .define("jade", true, ON_OFF);
        features.pop();
        FEATURES_SPEC = features.build();

        ModConfigSpec.Builder server = new ModConfigSpec.Builder();
        server.push("casting");
        MANA_COST_MULTIPLIER = server.comment("Multiplies the mana a pylon or spell circle spends on each cast, and the mana an Array Keystone needs for a full charge.")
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
        DEVICE_ACCESS = server.comment("Who can change a Spell Pylon, Spell Circle, Array Keystone, Ward Mirror or Chain-Cast Relay (scroll, mode, angle, lens and links), or link an Arcane Well to a block. OWNER is the player who placed it. TEAM adds that player's scoreboard team. EVERYONE lets anyone. Operators always can, and a block with no saved owner is open to everyone.")
                .defineEnum("deviceAccess", DeviceAccess.Access.TEAM);
        STRIDE_MODE = server.comment("Spell Circles have a Stride mode: the player who steps on one casts its movement or self spell, paid by the linked well.",
                        "The spells are listed in the spell tag runicarrays:array_stride_spells. Sneaking players are skipped.",
                        "After a cast the circle works for the same player again when the spell's own cooldown is over.")
                .define("strideMode", true, ON_OFF);
        HELD_CASTS = server.comment("Spell Pylons and Spell Circles can keep a held spell such as Fire Breath burning. Their well drains the whole time.",
                        "The spells are listed in the spell tag runicarrays:array_held_spells, their mana and range in runicarrays/held_spells.")
                .define("heldCasts", true, ON_OFF);
        HELD_CASTS_PER_AREA = server.comment("Most held spells that can burn at once within 16 blocks of each other. Lower it if many flames cost too many frames.")
                .defineInRange("heldCastsPerArea", 6, 1, 64);
        GRAND_ARRAY_MAX_CASTS = server.comment("Most casts one Grand Array makes per firing, whatever its shape file says.")
                .defineInRange("grandArrayMaxCasts", 12, 1, 64);
        GRAND_ARRAY_RANGE = server.comment("How far from the Array Keystone a Grand Array can strike, in blocks. It never reaches into unloaded ground.")
                .defineInRange("grandArrayRange", 48, 8, 96);
        server.pop();
        SERVER_SPEC = server.build();

        ModConfigSpec.Builder client = new ModConfigSpec.Builder();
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

    /** Light for floating crystals: self-lit unless glowingCrystals is off. */
    public static int crystalLight(int packedLight) {
        return GLOWING_CRYSTALS.get() ? 0xF000F0 : packedLight; // LightTexture.FULL_BRIGHT, kept server-safe
    }
}
