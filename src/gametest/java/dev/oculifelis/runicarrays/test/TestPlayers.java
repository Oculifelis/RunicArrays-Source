package dev.oculifelis.runicarrays.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.UUID;

/** Real server players on a dead connection, for rules that treat a player and a fake player differently. */
final class TestPlayers {
    private TestPlayers() {}

    static ServerPlayer join(GameTestHelper h, GameType mode, Vec3 at) {
        UUID id = UUID.randomUUID();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "t" + id.toString().substring(0, 8)), false);
        var server = h.getLevel().getServer();
        ServerPlayer p = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // A real client agrees on every mod's packets before it joins. Without this, Iron's own login packet refuses the player
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(mode);
        p.tickCount = 200;
        put(h, p, at);
        return p;
    }

    static void put(GameTestHelper h, ServerPlayer p, Vec3 at) {
        Vec3 abs = h.absoluteVec(at);
        p.moveTo(abs.x, abs.y, abs.z, 0f, 0f);
    }

    static void leave(GameTestHelper h, ServerPlayer... players) {
        for (ServerPlayer p : players) h.getLevel().getServer().getPlayerList().remove(p);
    }
}
