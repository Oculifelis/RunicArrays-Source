package dev.oculifelis.runicarrays.network;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.client.ClientAccess;
import dev.oculifelis.runicarrays.data.RADataReload;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Server to client only: login and reload visuals, cast blooms and relay pulses. */
public final class RANetwork {
    private static final String VERSION = "3";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(RunicArraysMod.id("main"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public record CastBloomPulse(BlockPos pos, int color) {
        private void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);
            buf.writeInt(color);
        }

        private static CastBloomPulse read(FriendlyByteBuf buf) {
            return new CastBloomPulse(buf.readBlockPos(), buf.readInt());
        }
    }

    public record FilamentPulse(BlockPos relayPos, BlockPos targetPos, int durationTicks, int color) {
        private void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(relayPos);
            buf.writeBlockPos(targetPos);
            buf.writeInt(durationTicks);
            buf.writeInt(color);
        }

        private static FilamentPulse read(FriendlyByteBuf buf) {
            return new FilamentPulse(buf.readBlockPos(), buf.readBlockPos(), buf.readInt(), buf.readInt());
        }
    }

    public static void register() {
        toClient(0, VisualSettings.class, VisualSettings::write, VisualSettings::read, RADataReload::setClientVisuals);
        toClient(1, CastBloomPulse.class, CastBloomPulse::write, CastBloomPulse::read, RANetwork::handleCastBloom);
        toClient(2, FilamentPulse.class, FilamentPulse::write, FilamentPulse::read, RANetwork::handleFilamentPulse);
    }

    private static <T> void toClient(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> write, Function<FriendlyByteBuf, T> read,
                                     Consumer<T> handle) {
        CHANNEL.registerMessage(id, type, write, read, (packet, ctx) -> {
            ctx.get().enqueueWork(() -> handle.accept(packet));
            ctx.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToTracking(ServerLevel level, BlockPos pos, Object packet) {
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)), packet);
    }

    private static void handleCastBloom(CastBloomPulse packet) {
        Level level = clientLevel();
        if (level == null) return;
        var be = level.getBlockEntity(packet.pos());
        if (be instanceof SpellPylonBlockEntity pylon) pylon.triggerClientBloom();
        else if (be instanceof SpellCircleNodeBlockEntity circle) circle.triggerClientBloom();
        else if (be instanceof WardMirrorBlockEntity mirror) mirror.triggerClientFlash(packet.color());
    }

    private static void handleFilamentPulse(FilamentPulse packet) {
        Level level = clientLevel();
        if (level != null && level.getBlockEntity(packet.relayPos()) instanceof ChainRelayBlockEntity relay) {
            relay.spawnClientPulse(packet.targetPos(), packet.durationTicks(), packet.color());
        }
    }

    private static Level clientLevel() {
        return DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> ClientAccess::level);
    }

    private RANetwork() {}
}
