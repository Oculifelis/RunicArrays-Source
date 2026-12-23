package dev.oculifelis.runicarrays.entity;

import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.util.RaycastBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Instant ray spells (runicarrays/mirror_beams) have no projectile to catch, so the mirror is found by tracing the
 * same ray the spell itself traces. A ray that ends on a Ward Mirror is cast again from the mirror along its aim.
 */
public final class MirrorBeams {
    private MirrorBeams() {}

    /** A player's own cast. Iron's posts this right before the spell runs, from the same eye and look. */
    public static void onPlayerCast(SpellOnCastEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        ResourceLocation id = ResourceLocation.tryParse(event.getSpellId());
        if (id == null) return;
        AbstractSpell spell = SpellRegistry.getSpell(id);
        if (spell == null || spell == SpellRegistry.none()) return;
        trace(sl, event.getEntity(), spell, event.getSpellLevel(), event.getEntity().getUUID(), true, 0, powerOf(event.getEntity(), spell));
    }

    /** What the player's gear and effects multiply this spell by. The mirror's own caster has none, so it is handed on. */
    private static double powerOf(LivingEntity player, AbstractSpell spell) {
        return player.getAttributeValue(AttributeRegistry.SPELL_POWER.get()) * spell.getSchoolType().getPowerFor(player);
    }

    /** A cast by a pylon, circle, pocket array or an earlier mirror. */
    static void afterArrayCast(ServerLevel sl, ArrayCasterEntity caster, AbstractSpell spell, int spellLevel) {
        trace(sl, caster, spell, spellLevel, caster.getOwnerUuid(), caster.beamFromHand(), caster.beamDepth(), caster.spellPowerScale());
    }

    private static void trace(ServerLevel sl, LivingEntity from, AbstractSpell spell, int spellLevel, @Nullable UUID owner,
                              boolean fromHand, int depth, double power) {
        if (!RAConfig.MIRROR_BEAMS.get()) return;
        float range = RADataReload.getMirrorBeamRange(spell.getSpellResource());
        if (range <= 0f) return;
        HitResult hit = RaycastBuilder.begin(sl, from).range(range).checkForBlocks(true).bbInflation(0.15F).build();
        if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK
                && sl.getBlockEntity(bhr.getBlockPos()) instanceof WardMirrorBlockEntity mirror) {
            mirror.interceptBeam(sl, spell, spellLevel, owner, fromHand, depth, power);
        }
    }
}
