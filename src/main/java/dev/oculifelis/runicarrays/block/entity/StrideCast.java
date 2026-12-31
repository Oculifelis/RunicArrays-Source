package dev.oculifelis.runicarrays.block.entity;

import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.events.SpellTeleportEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastResult;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.ImpulseCastData;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.network.casting.OnCastFinishedPacket;
import io.redspace.ironsspellbooks.spells.blood.BloodStepSpell;
import io.redspace.ironsspellbooks.spells.ender.TeleportSpell;
import io.redspace.ironsspellbooks.spells.ice.FrostStepSpell;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Stride mode: the player who steps on a Spell Circle casts its spell on themselves. Iron's own cast runs with a
 * source that takes no mana and starts no cooldown, so the player pays nothing and their client gets the same push
 * or teleport as from a hand cast. The circle pays first and takes the mana back when the cast is refused.
 */
public final class StrideCast {
    /** How far ahead the world has to be loaded at least before a pad may move someone. */
    private static final int LOADED_AHEAD = 32;

    /** The player a pad is casting on right now (server thread), and whether their teleport was refused. */
    @Nullable
    private static ServerPlayer moving;
    private static boolean refused;

    private StrideCast() {}

    /** Whether a pad may act on this player at all. */
    public static boolean canStep(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isShiftKeyDown() && !player.getAbilities().flying
                && !player.isFallFlying() && !player.isPassenger() && !player.isSleeping() && !(player instanceof FakePlayer)
                && !MagicData.getPlayerMagicData(player).isCasting();
    }

    /** The space a player has to touch: the top of a floor circle, or just past the face of any other. */
    public static AABB pad(BlockPos pos, boolean floor) {
        if (!floor) return new AABB(pos).inflate(0.1);
        return new AABB(pos.getX() + 0.2, pos.getY() + 0.5, pos.getZ() + 0.2,
                pos.getX() + 0.8, pos.getY() + 1.1, pos.getZ() + 0.8);
    }

    /** Casts the spell with the player as its caster. False when it did not happen, and the caller gives the mana back. */
    public static boolean cast(ServerLevel level, ServerPlayer player, AbstractSpell spell, int spellLevel) {
        if (!canStep(player)) return false;
        MagicData data = MagicData.getPlayerMagicData(player);
        CastResult allowed = spell.canBeCastedBy(spellLevel, CastSource.NONE, data, player);
        if (!allowed.isSuccess()) {
            if (allowed.message != null) player.displayClientMessage(allowed.message, true);
            return false;
        }
        double reach = teleportReach(player, spell, spellLevel);
        if (!hasRoom(level, player, spell, reach)) return blocked(player);
        // The landing spot is looked at before the cast: Blood Step's invisibility and Frost Step's decoy would stay when only the teleport is refused
        Vec3 landing = reach > 0 ? landing(level, player, reach) : null;
        if (landing != null && !safeLanding(level, player, landing)) return blocked(player);
        data.resetAdditionalCastData();   // left over from another spell, it would be read as this one's
        if (!spell.checkPreCastConditions(level, spellLevel, player, data)
                || NeoForge.EVENT_BUS.post(new SpellPreCastEvent(player, spell.getSpellId(), spellLevel, spell.getSchoolType(), CastSource.NONE)).isCanceled()) {
            clearAim(player, data, spell);
            data.resetAdditionalCastData();
            return false;
        }
        if (landing != null) data.setAdditionalCastData(new TeleportSpell.TeleportData(landing));
        // A buff that can go to a friend in view (Haste) stays with the player on the pad
        boolean aimed = clearAim(player, data, spell);
        if (aimed) data.setAdditionalCastData(new TargetEntityCastData(player));
        moving = player;
        refused = false;
        try {
            spell.castSpell(level, spellLevel, player, CastSource.NONE, false);
        } finally {
            moving = null;
            data.resetAdditionalCastData();
        }
        return !refused || blocked(player);
    }

    /** Drops what the pre-cast check found. A slow spell also lit up the friend it aimed at on this player's screen, that ends here. */
    private static boolean clearAim(ServerPlayer player, MagicData data, AbstractSpell spell) {
        if (!(data.getAdditionalCastData() instanceof TargetEntityCastData)) return false;
        data.resetAdditionalCastData();
        PacketDistributor.sendToPlayer(player, new OnCastFinishedPacket(player.getUUID(), spell.getSpellId(), false));
        return true;
    }

    /** Iron's own landing spot. In front of a wall it is so close that the body touches the wall, so it moves back a little. */
    private static Vec3 landing(ServerLevel level, ServerPlayer player, double reach) {
        Vec3 to = TeleportSpell.findTeleportLocation(level, player, (float) reach);
        Vec3 look = player.getLookAngle(), back = new Vec3(-look.x, 0, -look.z);
        if (back.lengthSqr() < 1e-4) return to;
        back = back.normalize();
        for (int i = 0; i <= 5; i++) {
            Vec3 at = to.add(back.scale(i * 0.1));
            if (level.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(at).deflate(0.05))) return at;
        }
        return to;
    }

    /** How far Iron's own teleports carry this player, worked out as those spells do it. 0 for any other spell. */
    private static double teleportReach(ServerPlayer player, AbstractSpell spell, int spellLevel) {
        double power = spell.getEntityPowerMultiplier(player);
        if (spell instanceof TeleportSpell || spell instanceof BloodStepSpell) return Utils.softCapFormula(power) * spell.getSpellPower(spellLevel, null);
        if (spell instanceof FrostStepSpell) return (8 + (spellLevel - 1) * 0.5) * power;
        return 0;
    }

    private static boolean blocked(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("message.runicarrays.stride_blocked"), true);
        return false;
    }

    /**
     * Every stride spell needs loaded ground ahead. A spell that pushes its caster also needs space above the head
     * (Burning Dash lifts them 1.5 blocks first) and a clear step in the direction they look.
     */
    static boolean hasRoom(ServerLevel level, ServerPlayer player, AbstractSpell spell, double reach) {
        Vec3 look = player.getLookAngle();
        for (int d = 0; d <= Math.max(LOADED_AHEAD, reach + 8); d += 8) {
            if (!loaded(level, player.getX() + look.x * d, player.getZ() + look.z * d)) return false;
        }
        if (!(spell.getEmptyCastData() instanceof ImpulseCastData)) return true;
        AABB body = player.getBoundingBox().deflate(0.01);
        if (!level.noCollision(player, body.expandTowards(0, 1.5, 0))) return false;
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1e-4) return true;
        flat = flat.normalize().scale(1.5);
        return level.noCollision(player, body.move(0, 0.6, 0).expandTowards(flat.x, 0, flat.z));
    }

    private static boolean loaded(ServerLevel level, double x, double z) {
        return level.getChunkSource().hasChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    /** On loaded ground, inside the border, out of lava, in a place the player fits. */
    static boolean safeLanding(ServerLevel level, ServerPlayer player, Vec3 to) {
        AABB body = player.getDimensions(player.getPose()).makeBoundingBox(to).deflate(0.05);
        return loaded(level, to.x, to.z) && level.getWorldBorder().isWithinBounds(to.x, to.z) && to.y > level.getMinBuildHeight()
                && level.noCollision(player, body)
                && BlockPos.betweenClosedStream(body.expandTowards(0, -1, 0)).noneMatch(p -> level.getFluidState(p).is(FluidTags.LAVA));
    }

    /** The last word on any teleport a pad's spell tries, add-on spells included. */
    public static void guardTeleport(SpellTeleportEvent event) {
        if (moving == null || event.getEntity() != moving || !(moving.level() instanceof ServerLevel level)) return;
        if (safeLanding(level, moving, event.getTarget())) return;
        refused = true;
        event.setCanceled(true);
    }
}
