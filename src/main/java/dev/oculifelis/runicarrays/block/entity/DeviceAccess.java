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
 * With ownerOnlyDevices off (the default) anyone may. With it on, only the owner, the owner's teammates and
 * operators may; a device with no owner (placed before owners were saved) stays open.
 */
public final class DeviceAccess {
    private DeviceAccess() {}

    /** Server side only. Tells the player when the answer is no. */
    public static boolean mayChange(Level level, @Nullable UUID owner, Player player) {
        if (level.isClientSide || !RAConfig.SERVER_SPEC.isLoaded() || !RAConfig.OWNER_ONLY_DEVICES.get()) return true;
        if (owner == null || owner.equals(player.getUUID()) || player.hasPermissions(2)) return true;
        if (level instanceof ServerLevel sl && ArrayCasterEntity.isFriendOf(sl, owner, player)) return true;
        player.displayClientMessage(Component.translatable("message.runicarrays.not_owner"), true);
        return false;
    }
}
