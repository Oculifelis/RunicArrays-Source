package dev.oculifelis.runicarrays.client;

import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.network.RANetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Standing on a Keystone with a spell in it and a shape around it, a held use button charges the array instead of
 * using the item in hand. Sneaking, or looking at the Keystone itself, gives the normal click back.
 */
public final class ArrayHoldInput {
    private static final int REPEAT = 5;
    @Nullable
    private static BlockPos holding;
    private static int ticks;

    private ArrayHoldInput() {}

    @Nullable
    private static BlockPos keystone(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.screen != null || p.isSpectator() || p.isShiftKeyDown() || !p.isAlive()) return null;
        BlockPos at = BlockPos.containing(p.getX(), p.getY() - 0.05, p.getZ());
        if (!(mc.level.getBlockEntity(at) instanceof ArrayKeystoneBlockEntity be) || !be.clientReady()
                || !p.getBoundingBox().intersects(ArrayKeystoneBlockEntity.standing(at))) return null;
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(at) ? null : at;
    }

    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || keystone(Minecraft.getInstance()) == null) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos at = mc.options.keyUse.isDown() ? keystone(mc) : null;
        if (at != null) {
            if (!at.equals(holding) || ++ticks % REPEAT == 0) PacketDistributor.sendToServer(new RANetwork.HoldArray(at, true));
            holding = at;
        } else if (holding != null) {
            if (mc.getConnection() != null) PacketDistributor.sendToServer(new RANetwork.HoldArray(holding, false));
            holding = null;
            ticks = 0;
        }
    }
}
