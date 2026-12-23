package dev.oculifelis.runicarrays.block.entity;

import dev.oculifelis.runicarrays.config.RAConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import io.redspace.ironsspellbooks.setup.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Pays for a pylon or spell circle cast: the linked well first, then the owner's own mana when the owner is
 * online, in the same world and within ownerManaRange of the array (ownerManaFallback). Ward Mirrors keep their
 * own rule and never use this.
 */
public final class ArrayMana {
    private ArrayMana() {}

    public static boolean canPay(ServerLevel sl, BlockPos at, @Nullable ArcaneWellBlockEntity well, @Nullable UUID owner, float cost) {
        cost = Math.max(0f, cost);
        if (well != null && well.getStoredMana() >= cost) return true;
        ServerPlayer player = ownerInReach(sl, at, owner);
        return player != null && MagicData.getPlayerMagicData(player).getMana() >= cost;
    }

    /** A paid cast price; refund() gives it back when the cast then fails. */
    public record Payment(@Nullable ArcaneWellBlockEntity well, @Nullable ServerPlayer player, float amount) {
        public void refund() {
            if (amount <= 0f) return;
            if (well != null && !well.isRemoved()) {
                well.refundMana(amount);
            } else if (player != null) {
                MagicData data = MagicData.getPlayerMagicData(player);
                data.setMana(data.getMana() + amount);
                PacketDistributor.sendToPlayer(player, new SyncManaPacket(data));
            }
        }
    }

    /**
     * Takes the price before the cast runs, so anything the cast itself spends (a mirror bounce on a shared well)
     * cannot leave the cast unpaid. Null when neither the well nor the owner can pay. A negative price counts as 0.
     */
    @Nullable
    public static Payment pay(ServerLevel sl, BlockPos at, @Nullable ArcaneWellBlockEntity well, @Nullable UUID owner, float cost) {
        cost = Math.max(0f, cost);
        if (well != null && well.consumeMana(cost)) return new Payment(well, null, cost);
        ServerPlayer player = ownerInReach(sl, at, owner);
        if (player == null) return null;
        MagicData data = MagicData.getPlayerMagicData(player);
        if (data.getMana() < cost) return null;
        data.setMana(data.getMana() - cost);
        PacketDistributor.sendToPlayer(player, new SyncManaPacket(data));
        return new Payment(null, player, cost);
    }

    @Nullable
    public static ServerPlayer ownerInReach(ServerLevel sl, BlockPos at, @Nullable UUID owner) {
        if (owner == null || !RAConfig.OWNER_MANA_FALLBACK.get()) return null;
        ServerPlayer player = sl.getPlayerByUUID(owner) instanceof ServerPlayer sp ? sp : null;
        if (player == null || player.level() != sl || !player.isAlive() || player.isSpectator()) return null;
        double range = RAConfig.OWNER_MANA_RANGE.get();
        return player.distanceToSqr(Vec3.atCenterOf(at)) <= range * range ? player : null;
    }
}
