package dev.oculifelis.runicarrays.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

/** Client lookups for code both sides load; only ever called on a client. */
public final class ClientAccess {
    private ClientAccess() {}

    public static Level level() {
        return Minecraft.getInstance().level;
    }
}
