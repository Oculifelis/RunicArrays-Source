package dev.oculifelis.runicarrays.config;

import java.util.Locale;
import java.util.Optional;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The feature groups from runicarrays-common.toml. The file is a startup config, so it is loaded before any
 * registration and every switch is fixed for the whole run.
 */
public enum RAFeatures {
    SPELL_PYLONS("spell_pylons", RAConfig.SPELL_PYLONS),
    SPELL_CIRCLES("spell_circles", RAConfig.SPELL_CIRCLES),
    WARD_MIRRORS("ward_mirrors", RAConfig.WARD_MIRRORS),
    ARCANE_WELLS("arcane_wells", RAConfig.ARCANE_WELLS),
    CHAIN_RELAYS("chain_relays", RAConfig.CHAIN_RELAYS),
    POCKET_ARRAYS("pocket_arrays", RAConfig.POCKET_ARRAYS),
    GRAND_ARRAYS("grand_arrays", RAConfig.GRAND_ARRAYS),
    MATERIAL_PACKS("material_packs", RAConfig.MATERIAL_PACKS),
    JADE("jade", RAConfig.JADE_COMPAT);

    private final String key;
    private final ModConfigSpec.ConfigValue<Boolean> value;

    RAFeatures(String key, ModConfigSpec.ConfigValue<Boolean> value) {
        this.key = key;
        this.value = value;
    }

    /** The name used by the {@code runicarrays:feature} data condition and the guide-off packs. */
    public String key() {
        return this.key;
    }

    /** Whether the group is on. Falls back to the default if the file has not been read (never off by accident). */
    public boolean on() {
        try {
            return this.value.get();
        } catch (IllegalStateException notLoaded) {
            return this.value.getDefault();
        }
    }

    public static Optional<RAFeatures> byKey(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        for (RAFeatures f : values()) if (f.key.equals(k)) return Optional.of(f);
        return Optional.empty();
    }
}
