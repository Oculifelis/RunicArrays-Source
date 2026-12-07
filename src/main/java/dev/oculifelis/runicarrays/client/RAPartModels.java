package dev.oculifelis.runicarrays.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.oculifelis.runicarrays.RunicArraysMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Moving block parts: standalone block models drawn by the block entity renderers. */
public final class RAPartModels {
    public static final ModelResourceLocation PYLON_CAPSTONE = part("spell_pylon_capstone");
    /** The capstone with a grey value ramp of its crystal, tinted by the loaded school's colour. */
    public static final ModelResourceLocation PYLON_CAPSTONE_TINT = part("spell_pylon_capstone_tint");
    public static final ModelResourceLocation WELL_CORE = part("arcane_well_core");
    public static final ModelResourceLocation MIRROR_FRAME = part("ward_mirror_frame");
    public static final ModelResourceLocation MIRROR_RING = part("ward_mirror_ring");
    public static final ModelResourceLocation NODE_FLOATING = part("spell_circle_node_floating");
    public static final ModelResourceLocation RELAY_CRYSTAL = part("chain_relay_crystal");
    public static final ModelResourceLocation RELAY_PIPS = part("chain_relay_pips");
    public static final ModelResourceLocation MARKER_ANCHOR = part("pocket_array_marker_anchor");

    public static final List<ModelResourceLocation> ALL = List.of(PYLON_CAPSTONE, PYLON_CAPSTONE_TINT, WELL_CORE, MIRROR_FRAME, MIRROR_RING,
            NODE_FLOATING, RELAY_CRYSTAL, RELAY_PIPS, MARKER_ANCHOR);

    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST};
    private static final RandomSource RANDOM = RandomSource.create();

    private static ModelResourceLocation part(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(RunicArraysMod.MOD_ID, "block/" + name));
    }

    public static BakedModel get(ModelResourceLocation loc) {
        return Minecraft.getInstance().getModelManager().getModel(loc);
    }

    /** All quads of a part model, in block space (0..1, with parts above the block reaching past 1). */
    public static List<BakedQuad> quads(ModelResourceLocation loc) {
        BakedModel model = get(loc);
        List<BakedQuad> out = new ArrayList<>();
        for (Direction side : SIDES) {
            RANDOM.setSeed(42L);
            out.addAll(model.getQuads(null, side, RANDOM));
        }
        return out;
    }

    public static void render(ModelResourceLocation loc, PoseStack pose, VertexConsumer vc,
                              float r, float g, float b, float a, int light, int overlay) {
        render(loc, pose, vc, r, g, b, a, light, overlay, q -> true);
    }

    public static void render(ModelResourceLocation loc, PoseStack pose, VertexConsumer vc, float r, float g, float b,
                              float a, int light, int overlay, Predicate<BakedQuad> filter) {
        PoseStack.Pose last = pose.last();
        for (BakedQuad quad : quads(loc)) {
            if (filter.test(quad)) vc.putBulkData(last, quad, r, g, b, a, light, overlay);
        }
    }

    /** Centre of a quad in block space. */
    public static float[] centroid(BakedQuad quad) {
        int[] v = quad.getVertices();
        int stride = v.length / 4;
        float x = 0, y = 0, z = 0;
        for (int i = 0; i < 4; i++) {
            x += Float.intBitsToFloat(v[i * stride]);
            y += Float.intBitsToFloat(v[i * stride + 1]);
            z += Float.intBitsToFloat(v[i * stride + 2]);
        }
        return new float[]{x / 4f, y / 4f, z / 4f};
    }

    private RAPartModels() {}
}
