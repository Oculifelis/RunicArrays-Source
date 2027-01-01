package dev.oculifelis.runicarrays.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.oculifelis.runicarrays.RunicArraysMod;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** The painted ring and line textures of Grand Arrays, made when first seen and kept until they go unused. */
public final class ArrayRings {
    private static final ResourceLocation SIGNS = RunicArraysMod.id("textures/vfx/array_runes.png");
    private static final int KEEP = 48;
    private static final long UNUSED_MS = 30_000;

    private static final Map<ResourceLocation, Sheet> SHEETS = new HashMap<>();
    private static final Map<ResourceLocation, ArrayRingPainter.Palette> PALETTES = new HashMap<>();
    private static ArrayRingPainter.Image signs;

    private ArrayRings() {}

    /** One painted texture: how it is drawn plainly, and how it is drawn again as added light. */
    public static final class Sheet {
        public final RenderType plain, light;
        public final int size;
        private long used;

        private Sheet(ResourceLocation id, int size) {
            this.plain = Types.plain(id);
            this.light = Types.light(id);
            this.size = size;
        }
    }

    public static Sheet ring(ResourceLocation circle, ArrayRingPainter.Ring ring, int radius) {
        return sheet(circle, ring.name().toLowerCase(java.util.Locale.ROOT) + "_" + radius, 2, () -> ArrayRingPainter.ring(ring, radius, palette(circle), signs()));
    }

    public static Sheet strip(ResourceLocation circle) { return sheet(circle, "strip", 0, () -> ArrayRingPainter.strip(palette(circle))); }

    public static Sheet line(ResourceLocation circle) { return sheet(circle, "line", 0, () -> ArrayRingPainter.line(palette(circle))); }

    private static Sheet sheet(ResourceLocation circle, String part, int halvings, java.util.function.Supplier<ArrayRingPainter.Image> paint) {
        ResourceLocation id = RunicArraysMod.id("painted/" + circle.getNamespace() + "/" + circle.getPath().replace('.', '_') + "/" + part);
        Sheet sheet = SHEETS.get(id);
        if (sheet == null) {
            if (SHEETS.size() >= KEEP) dropUnused();
            ArrayRingPainter.Image image = paint.get();
            Minecraft.getInstance().getTextureManager().register(id, new Painted(image, halvings));
            sheet = new Sheet(id, image.w());
            SHEETS.put(id, sheet);
        }
        sheet.used = Util.getMillis();
        return sheet;
    }

    private static void dropUnused() {
        long old = Util.getMillis() - UNUSED_MS;
        SHEETS.entrySet().removeIf(e -> {
            if (e.getValue().used > old) return false;
            Minecraft.getInstance().getTextureManager().release(e.getKey());
            return true;
        });
    }

    /** Resource packs may have changed the circles or the rune sheet, so everything is painted again. */
    public static void reload(ResourceManager manager) {
        SHEETS.keySet().forEach(Minecraft.getInstance().getTextureManager()::release);
        SHEETS.clear();
        PALETTES.clear();
        signs = null;
    }

    private static ArrayRingPainter.Palette palette(ResourceLocation circle) {
        return PALETTES.computeIfAbsent(circle, c -> ArrayRingPainter.Palette.of(read(c, 64, 64)));
    }

    private static ArrayRingPainter.Image signs() {
        if (signs == null) signs = read(SIGNS, 96, 20);
        return signs;
    }

    /** A missing or broken picture gives a clear one, as the game shows its own stand-in for the circle already. */
    private static ArrayRingPainter.Image read(ResourceLocation id, int w, int h) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(id); NativeImage image = NativeImage.read(in)) {
            return new ArrayRingPainter.Image(image.getWidth(), image.getHeight(), image.getPixelsRGBA());
        } catch (IOException e) {
            RunicArraysMod.LOGGER.warn("Could not read {} for the Grand Array's rings", id, e);
            return new ArrayRingPainter.Image(w, h);
        }
    }

    /** Smaller copies keep the thin lines steady from far away. */
    private static final class Painted extends AbstractTexture {
        Painted(ArrayRingPainter.Image image, int halvings) {
            TextureUtil.prepareImage(getId(), halvings, image.w(), image.h());
            for (int level = 0; level <= halvings; level++) {
                if (level > 0) image = image.half();
                try (NativeImage out = new NativeImage(image.w(), image.h(), false)) {
                    for (int y = 0; y < image.h(); y++) for (int x = 0; x < image.w(); x++) out.setPixelRGBA(x, y, image.at(x, y));
                    out.upload(level, 0, 0, 0, 0, image.w(), image.h(), false, false, false, false);
                }
            }
        }

        @Override
        public void load(ResourceManager manager) {}
    }

    /** Full-bright see-through quads that leave no depth, like the spell circles, but using the smaller copies. */
    private static final class Types extends RenderType {
        private Types() { super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }

        static RenderType plain(ResourceLocation id) {
            return create("runicarrays_array_ring", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER).setTextureState(new TextureStateShard(id, false, true))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).setOverlayState(OVERLAY)
                    .createCompositeState(false));
        }

        static RenderType light(ResourceLocation id) {
            return create("runicarrays_array_light", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_EYES_SHADER).setTextureState(new TextureStateShard(id, false, true))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
        }
    }

    /** Added light with one of the mod's own textures. */
    public static final RenderType GLOW = Types.light(RunicArraysMod.id("textures/vfx/tether_glow.png"));
}
