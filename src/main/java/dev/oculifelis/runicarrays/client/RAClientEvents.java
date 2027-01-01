package dev.oculifelis.runicarrays.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.oculifelis.runicarrays.data.RADataReload;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.client.renderer.ArcaneWellBER;
import dev.oculifelis.runicarrays.client.renderer.ArrayKeystoneBER;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.client.renderer.ChainRelayBER;
import dev.oculifelis.runicarrays.client.renderer.PocketArrayMarkerBER;
import dev.oculifelis.runicarrays.client.renderer.SpellCircleNodeBER;
import dev.oculifelis.runicarrays.client.renderer.SpellPylonBER;
import dev.oculifelis.runicarrays.client.renderer.WardMirrorBER;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RADataComponents;
import dev.oculifelis.runicarrays.registry.RAEntities;
import dev.oculifelis.runicarrays.registry.RAItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = RunicArraysMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RAClientEvents {
    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // switched-off feature groups have no block entity type, so their renderers are skipped
        if (RABlockEntities.SPELL_PYLON.isBound()) event.registerBlockEntityRenderer(RABlockEntities.SPELL_PYLON.get(), SpellPylonBER::new);
        if (RABlockEntities.SPELL_CIRCLE_NODE.isBound()) event.registerBlockEntityRenderer(RABlockEntities.SPELL_CIRCLE_NODE.get(), SpellCircleNodeBER::new);
        if (RABlockEntities.WARD_MIRROR.isBound()) event.registerBlockEntityRenderer(RABlockEntities.WARD_MIRROR.get(), WardMirrorBER::new);
        if (RABlockEntities.ARCANE_WELL.isBound()) event.registerBlockEntityRenderer(RABlockEntities.ARCANE_WELL.get(), ArcaneWellBER::new);
        if (RABlockEntities.CHAIN_RELAY.isBound()) event.registerBlockEntityRenderer(RABlockEntities.CHAIN_RELAY.get(), ChainRelayBER::new);
        if (RABlockEntities.POCKET_ARRAY_MARKER.isBound()) event.registerBlockEntityRenderer(RABlockEntities.POCKET_ARRAY_MARKER.get(), PocketArrayMarkerBER::new);
        if (RABlockEntities.ARRAY_KEYSTONE.isBound()) {
            event.registerBlockEntityRenderer(RABlockEntities.ARRAY_KEYSTONE.get(), ArrayKeystoneBER::new);
            NeoForge.EVENT_BUS.addListener(ArrayHoldInput::onUse);
            NeoForge.EVENT_BUS.addListener(ArrayHoldInput::onTick);
        }
        event.registerEntityRenderer(RAEntities.ARRAY_CASTER.get(), NoopRenderer::new);
        NeoForge.EVENT_BUS.addListener(RAClientEvents::onRenderWorldLast);
    }

    @SubscribeEvent
    public static void onRegisterReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) ArrayRings::reload);
    }

    @SubscribeEvent
    public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
        RAPartModels.ALL.forEach(event::register);
    }

    private static void onRenderWorldLast(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) return;
        ItemStack held = player.getMainHandItem();
        if (!held.is(RAItems.ATTUNING_WAND.get())) {
            held = player.getOffhandItem();
            if (!held.is(RAItems.ATTUNING_WAND.get())) return;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buf.getBuffer(RenderType.lines());

        BlockPos bound = held.get(RADataComponents.BOUND_POS);
        if (bound != null && mc.level.dimension().location().equals(held.get(RADataComponents.BOUND_DIMENSION))) {
            Vec3 from = Vec3.atCenterOf(bound).subtract(cam);
            Vec3 to = (mc.hitResult instanceof BlockHitResult bhr)
                    ? Vec3.atCenterOf(bhr.getBlockPos()).subtract(cam)
                    : player.getEyePosition(event.getPartialTick().getGameTimeDeltaPartialTick(true))
                    .add(player.getLookAngle().scale(8.0)).subtract(cam);
            int c = RADataReload.clientPalette().manaTether();
            RunicVfx.drawLine(pose, lines, from, to, RADataReload.VfxPalette.r(c), RADataReload.VfxPalette.g(c), RADataReload.VfxPalette.b(c), 0.92f);
        }

        // Ward Mirror sightline: one segment per bounce the server allows (maxMirrorBounces), each ending at the next
        // mirror or at the first solid block in the way.
        if (mc.hitResult instanceof BlockHitResult bhr
                && mc.level.getBlockEntity(bhr.getBlockPos()) instanceof WardMirrorBlockEntity startMirror) {
            int hops;
            try {
                hops = RAConfig.MAX_MIRROR_BOUNCES.get();
            } catch (IllegalStateException notLoaded) {
                hops = 4;
            }
            BlockPos currPos = bhr.getBlockPos();
            WardMirrorBlockEntity curr = startMirror;
            for (int hop = 0; hop < hops && curr != null; hop++) {
                Vec3 originWorld = Vec3.atCenterOf(currPos);
                Vec3 aim = curr.getAimVector();
                WardMirrorBlockEntity nextMirror = null;
                BlockPos nextPos = null;
                double hitDist = 14.0;
                for (int step = 2; step <= 28; step++) {
                    Vec3 at = originWorld.add(aim.scale(step * 0.5));
                    BlockPos probe = BlockPos.containing(at);
                    if (probe.equals(currPos)) continue;
                    if (mc.level.getBlockEntity(probe) instanceof WardMirrorBlockEntity wm) {
                        nextMirror = wm;
                        nextPos = probe;
                        hitDist = originWorld.distanceTo(Vec3.atCenterOf(probe));
                        break;
                    }
                    if (!mc.level.getBlockState(probe).getCollisionShape(mc.level, probe).isEmpty()) {
                        hitDist = originWorld.distanceTo(at);   // a wall stops the shot here
                        break;
                    }
                }
                Vec3 p0 = originWorld.subtract(cam);
                Vec3 p1 = originWorld.add(aim.scale(hitDist)).subtract(cam);
                int c = curr.getLensMode().color;
                RunicVfx.drawLine(pose, lines, p0, p1,
                        ((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, 0.96f);
                curr = nextMirror;
                currPos = nextPos;
            }
        }

        buf.endBatch(RenderType.lines());
    }

    private RAClientEvents() {}
}
