package dev.oculifelis.runicarrays.data;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/**
 * One Grand Array shape from {@code runicarrays/grand_arrays}: how many circles stand around the Keystone, how the
 * spell lands, and what it costs.
 */
public record GrandShape(ResourceLocation id, int circles, double minRadius, double maxRadius, double tolerance,
                         Pattern pattern, int casts, double spread, int fireTicks, double spellPower,
                         float manaMultiplier, int chargeTicks, int cooldownTicks) {
    public enum Pattern {
        /** Every cast on one spot. */
        FOCUS,
        /** Side by side across the line of fire. */
        ROW,
        /** Anywhere in a round patch. */
        RAIN;

        public static Pattern of(String name) { return valueOf(name.toUpperCase(Locale.ROOT)); }
    }

    /** The shape's name for messages: a lang key when there is one, else the file name. */
    public Component displayName() {
        return Component.translatableWithFallback("array." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.getPath());
    }
}
