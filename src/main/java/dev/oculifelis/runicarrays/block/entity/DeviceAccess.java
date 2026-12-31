package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Who may change a Spell Pylon, Spell Circle, Ward Mirror or Chain-Cast Relay (scroll, mode, angle, lens, links),
 * and who may link an Arcane Well (that spends its mana).
 * The deviceAccess setting decides: the owner only, the owner and their team (the default) or everyone.
 * Operators always may. A device that was placed without a saved owner stays open to everyone.
 */
public final class DeviceAccess {
    public enum Access { OWNER, TEAM, EVERYONE }

    private DeviceAccess() {}

    /** Server side only. Tells the player when the answer is no. {@code owner} is the device's lock owner. */
    public static boolean mayChange(Level level, @Nullable UUID owner, Player player) {
        if (mayUse(level, owner, player)) return true;
        Access access = RAConfig.DEVICE_ACCESS.get();
        player.displayClientMessage(Component.translatable(access == Access.TEAM ? "message.runicarrays.not_owner" : "message.runicarrays.not_owner_only"), true);
        return false;
    }

    /** The same answer without a message: also decides who a Stride circle works for. */
    public static boolean mayUse(Level level, @Nullable UUID owner, Player player) {
        if (level.isClientSide || !RAConfig.SERVER_SPEC.isLoaded()) return true;
        Access access = RAConfig.DEVICE_ACCESS.get();
        if (access == Access.EVERYONE || owner == null || owner.equals(player.getUUID()) || player.hasPermissions(2)) return true;
        return access == Access.TEAM && level instanceof ServerLevel sl && ArrayCasterEntity.isFriendOf(sl, owner, player);
    }
}
