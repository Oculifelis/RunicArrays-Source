package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.config.RAFeatures;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.data.ArraySpells;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.registry.RABlocks;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class SpellCatalogueProbe {
    @GameTest(template = "empty", batch = "spell_catalogue")
    public static void registeredSpells(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        var wellPos = new BlockPos(2, 2, 2);
        var pylonPos = new BlockPos(4, 2, 2);
        helper.setBlock(wellPos, RABlocks.ARCANE_WELL.get());
        helper.setBlock(pylonPos, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = FeatureGate.blockEntity(helper, wellPos);
        SpellPylonBlockEntity pylon = FeatureGate.blockEntity(helper, pylonPos);
        pylon.setLinkedWellPos(helper.absolutePos(wellPos));
        var level = helper.getLevel();
        Vec3 aim = Vec3.atCenterOf(helper.absolutePos(pylonPos.south(4)));
        for (var spell : SpellRegistry.REGISTRY.get()) {
            if (spell == SpellRegistry.none()) continue;
            var id = spell.getSpellResource();
            var school = RADataReload.schoolOf(spell).getId();
            if (!ArraySpells.accepts(spell, false)) {
                String status = ArraySpells.accepts(spell, true) ? "ally" : "excluded";
                RunicArraysMod.LOGGER.info("CATALOG {} {} school={} cast={}", id, status, school, spell.getCastType());
                continue;
            }
            well.addMana(well.getMaxMana());
            float before = well.getStoredMana();
            var target = EntityType.ZOMBIE.create(level);
            target.setNoAi(true);
            target.setPos(aim);
            level.addFreshEntity(target);
            Set<UUID> beforeCast = new HashSet<>();
            level.getAllEntities().forEach(entity -> beforeCast.add(entity.getUUID()));
            try {
                pylon.setImprintedSpellDirect(id, 1);
                float startingHealth = target.getHealth();
                boolean cast = pylon.castSpellAt(level, target.getEyePosition(), target, 0);
                float spent = before - well.getStoredMana();
                helper.assertTrue(cast || spent == 0, "Rejected spell charged the well: " + id);
                int spawned = 0;
                for (Entity entity : level.getAllEntities()) {
                    if (!(entity instanceof ArrayCasterEntity) && !beforeCast.contains(entity.getUUID())) spawned++;
                }
                boolean changed = target.getHealth() < startingHealth || !target.getActiveEffects().isEmpty()
                        || target.isOnFire() || target.getDeltaMovement().lengthSqr() > 0.0001;
                RunicArraysMod.LOGGER.info("WORLD_RESULT {} targetChanged={} spawned={}", id, changed, spawned);
                RunicArraysMod.LOGGER.info("CATALOG {} {} school={} cast={} spent={}",
                        id, cast ? "cast" : "rejected", school, spell.getCastType(), spent);
            } finally {
                // One spell's projectiles or proxy must not intercept the next spell's target ray.
                var spawnedHere = new ArrayList<Entity>();
                level.getAllEntities().forEach(entity -> {
                    if (!beforeCast.contains(entity.getUUID())) spawnedHere.add(entity);
                });
                for (Entity entity : spawnedHere) {
                    try {
                        entity.discard();
                    } catch (RuntimeException | LinkageError ex) {
                        RunicArraysMod.LOGGER.warn("GameTest cleanup failed for {} from {}", entity.getType(), id, ex);
                    }
                }
                target.discard();
            }
        }
        helper.runAfterDelay(2, helper::succeed);
    }
}
