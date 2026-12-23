package dev.oculifelis.runicarrays.network;

import dev.oculifelis.runicarrays.data.RADataReload.SchoolStyle;
import dev.oculifelis.runicarrays.data.RADataReload.VfxPalette;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Login and reload sync: school styles, the VFX palette and the server's well fuel keys (for claiming well clicks). */
public record VisualSettings(Map<ResourceLocation, SchoolStyle> styles, VfxPalette palette, Set<String> fuels) {

    public VisualSettings {
        styles = Map.copyOf(styles);
        fuels = Set.copyOf(fuels);
    }

    public static VisualSettings read(FriendlyByteBuf buf) {
        var styles = buf.readMap(b -> b.readResourceLocation(), b -> new SchoolStyle(b.readResourceLocation(),
                b.readResourceLocation(), b.readInt(), b.readInt(), b.readFloat(), b.readFloat(), b.readInt(), b.readInt()));
        var palette = new VfxPalette(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readFloat(), buf.readFloat());
        Set<String> fuels = new HashSet<>(buf.readList(b -> b.readUtf()));
        return new VisualSettings(styles, palette, fuels);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeMap(styles, (b, id) -> b.writeResourceLocation(id), (b, style) -> {
            b.writeResourceLocation(style.texture());
            b.writeResourceLocation(style.coreTexture());
            b.writeInt(style.primaryColor());
            b.writeInt(style.secondaryColor());
            b.writeFloat(style.spinSpeed());
            b.writeFloat(style.ringScale());
            b.writeInt(style.ringColor());
            b.writeInt(style.coreColor());
        });
        buf.writeInt(palette.manaTether());
        buf.writeInt(palette.chainTether());
        buf.writeInt(palette.beadCore());
        buf.writeInt(palette.chainPulse());
        buf.writeInt(palette.wellRing());
        buf.writeInt(palette.wellParticle());
        buf.writeFloat(palette.tetherWidth());
        buf.writeFloat(palette.beadSize());
        buf.writeCollection(fuels, (b, key) -> b.writeUtf(key));
    }
}
