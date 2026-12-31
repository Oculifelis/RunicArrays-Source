package dev.oculifelis.runicarrays.network;

import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class RANetwork {
    public record CastBloomPulse(BlockPos pos, int color) implements CustomPacketPayload {
        public static final Type<CastBloomPulse> TYPE = new Type<>(RunicArraysMod.id("cast_bloom_pulse"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CastBloomPulse> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, CastBloomPulse::pos,
                ByteBufCodecs.INT, CastBloomPulse::color,
                CastBloomPulse::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record FilamentPulse(BlockPos relayPos, BlockPos targetPos, int durationTicks, int color) implements CustomPacketPayload {
        public static final Type<FilamentPulse> TYPE = new Type<>(RunicArraysMod.id("filament_pulse"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FilamentPulse> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, FilamentPulse::relayPos,
                BlockPos.STREAM_CODEC, FilamentPulse::targetPos,
                ByteBufCodecs.INT, FilamentPulse::durationTicks,
                ByteBufCodecs.INT, FilamentPulse::color,
                FilamentPulse::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client to server: the player on a Keystone holds the use button, or has let go. */
    public record HoldArray(BlockPos pos, boolean down) implements CustomPacketPayload {
        public static final Type<HoldArray> TYPE = new Type<>(RunicArraysMod.id("hold_array"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HoldArray> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, HoldArray::pos,
                ByteBufCodecs.BOOL, HoldArray::down,
                HoldArray::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static void handleHold(HoldArray payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            // Near and loaded first: a made-up position must not load a chunk. The Keystone checks the rest.
            if (!(ctx.player() instanceof ServerPlayer player) || !payload.pos().closerToCenterThan(player.position(), 3)
                    || !player.level().isLoaded(payload.pos())
                    || !(player.level().getBlockEntity(payload.pos()) instanceof ArrayKeystoneBlockEntity keystone)) return;
            if (payload.down()) keystone.hold(player);
            else keystone.release(player);
        });
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("4");
        registrar.playToServer(HoldArray.TYPE, HoldArray.STREAM_CODEC, RANetwork::handleHold);
        registrar.playToClient(VisualSettings.TYPE, VisualSettings.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> RADataReload.setClientVisuals(packet)));
        registrar.playToClient(CastBloomPulse.TYPE, CastBloomPulse.STREAM_CODEC, RANetwork::handleCastBloom);
        registrar.playToClient(FilamentPulse.TYPE, FilamentPulse.STREAM_CODEC, RANetwork::handleFilamentPulse);
    }

    private static void handleCastBloom(CastBloomPulse payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() == null) return;
            var be = ctx.player().level().getBlockEntity(payload.pos());
            if (be instanceof SpellPylonBlockEntity pylon) pylon.triggerClientBloom();
            else if (be instanceof SpellCircleNodeBlockEntity circle) circle.triggerClientBloom();
            else if (be instanceof WardMirrorBlockEntity mirror) mirror.triggerClientFlash(payload.color());
        });
    }

    private static void handleFilamentPulse(FilamentPulse payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() != null && ctx.player().level().getBlockEntity(payload.relayPos()) instanceof ChainRelayBlockEntity relay) {
                relay.spawnClientPulse(payload.targetPos(), payload.durationTicks(), payload.color());
            }
        });
    }

    private RANetwork() {}
}
