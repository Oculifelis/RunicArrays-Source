package dev.oculifelis.runicarrays.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class RAConfig {
    public static final ModConfigSpec SERVER_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    public static final ModConfigSpec.DoubleValue MANA_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue COOLDOWN_MULTIPLIER;
    public static final ModConfigSpec.IntValue MAX_PYLONS_PER_CHUNK;
    public static final ModConfigSpec.IntValue MAX_CHAIN_DEPTH;
    public static final ModConfigSpec.IntValue MAX_MIRROR_BOUNCES;
    public static final ModConfigSpec.IntValue WELL_MAX_MANA;
    public static final ModConfigSpec.IntValue WELL_LINK_RANGE;
    public static final ModConfigSpec.BooleanValue ALLOW_FRIENDLY_FIRE;
    public static final ModConfigSpec.BooleanValue FREE_UNLINKED_HAND_BOUNCE;
    public static final ModConfigSpec.IntValue POCKET_ARRAY_COOLDOWN_TICKS;
    public static final ModConfigSpec.BooleanValue OWNER_MANA_FALLBACK;
    public static final ModConfigSpec.IntValue OWNER_MANA_RANGE;
    public static final ModConfigSpec.BooleanValue MIRROR_BEAMS;

    public static final ModConfigSpec.DoubleValue CIRCLE_BLOOM_OPACITY;
    public static final ModConfigSpec.BooleanValue RENDER_IDLE_TETHERS;
    public static final ModConfigSpec.BooleanValue GLOWING_CRYSTALS;
    public static final ModConfigSpec.DoubleValue PARTICLE_DENSITY;

    static {
        ModConfigSpec.Builder server = new ModConfigSpec.Builder();
        server.push("casting");
        MANA_COST_MULTIPLIER = server.defineInRange("manaCostMultiplier", 1.25, 0.1, 10.0);
        COOLDOWN_MULTIPLIER = server.defineInRange("cooldownMultiplier", 1.25, 0.2, 10.0);
        MAX_PYLONS_PER_CHUNK = server.defineInRange("maxPylonsPerChunk", 12, 1, 1024);
        MAX_CHAIN_DEPTH = server.defineInRange("maxChainDepth", 8, 1, 24);
        MAX_MIRROR_BOUNCES = server.defineInRange("maxMirrorBounces", 4, 1, 12);
        WELL_MAX_MANA = server.defineInRange("wellMaxMana", 2000, 200, 100000);
        WELL_LINK_RANGE = server.defineInRange("wellLinkRange", 16, 4, 48);
        ALLOW_FRIENDLY_FIRE = server.define("allowFriendlyFire", false);
        FREE_UNLINKED_HAND_BOUNCE = server.define("freeUnlinkedHandBounce", true);
        POCKET_ARRAY_COOLDOWN_TICKS = server.defineInRange("pocketArrayCooldownTicks", 900, 40, 12000);
        OWNER_MANA_FALLBACK = server.comment("Pylons and spell circles draw on their owner's mana when the linked well runs dry or is missing.")
                .define("ownerManaFallback", true);
        OWNER_MANA_RANGE = server.comment("How close the owner must be, in blocks, for a pylon or circle to draw on their mana.")
                .defineInRange("ownerManaRange", 24, 1, 256);
        MIRROR_BEAMS = server.comment("Ward Mirrors turn instant ray spells listed in runicarrays/mirror_beams.")
                .define("mirrorBeams", true);
        server.pop();
        SERVER_SPEC = server.build();

        ModConfigSpec.Builder client = new ModConfigSpec.Builder();
        client.push("visuals");
        CIRCLE_BLOOM_OPACITY = client.defineInRange("circleBloomOpacity", 0.85, 0.1, 1.0);
        RENDER_IDLE_TETHERS = client.define("renderIdleTethers", true);
        GLOWING_CRYSTALS = client.comment("Floating crystals, mirror rings, relay pips and pocket array markers light themselves. Off: they take the light around the block.")
                .define("glowingCrystals", true);
        PARTICLE_DENSITY = client.defineInRange("particleDensity", 1.0, 0.0, 2.0);
        client.pop();
        CLIENT_SPEC = client.build();
    }

    private RAConfig() {}

    /** Light for floating crystals: self-lit unless glowingCrystals is off. */
    public static int crystalLight(int packedLight) {
        return GLOWING_CRYSTALS.get() ? 0xF000F0 : packedLight; // LightTexture.FULL_BRIGHT, kept server-safe
    }
}
