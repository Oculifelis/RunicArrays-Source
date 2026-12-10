package dev.oculifelis.runicarrays;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.PackType;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import com.mojang.logging.LogUtils;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.network.RANetwork;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RACreativeTabs;
import dev.oculifelis.runicarrays.registry.RADataComponents;
import dev.oculifelis.runicarrays.registry.RAEntities;
import dev.oculifelis.runicarrays.registry.RAItems;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import org.slf4j.Logger;

@Mod(RunicArraysMod.MOD_ID)
public class RunicArraysMod {
    public static final String MOD_ID = "runicarrays";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RunicArraysMod(IEventBus modEventBus, ModContainer modContainer) {
        RADataComponents.DATA_COMPONENTS.register(modEventBus);
        RABlocks.BLOCKS.register(modEventBus);
        RAItems.ITEMS.register(modEventBus);
        RABlockEntities.BLOCK_ENTITIES.register(modEventBus);
        RAEntities.ENTITY_TYPES.register(modEventBus);
        RACreativeTabs.CREATIVE_TABS.register(modEventBus);

        modContainer.registerConfig(ModConfig.Type.SERVER, RAConfig.SERVER_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, RAConfig.CLIENT_SPEC);

        modEventBus.addListener(this::registerEntityAttributes);
        modEventBus.addListener(this::registerThemes);
        modEventBus.addListener(RANetwork::registerPayloads);
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListeners);
        NeoForge.EVENT_BUS.addListener(this::onProjectileImpact);
        NeoForge.EVENT_BUS.addListener(this::recordProjectileSpell);
        NeoForge.EVENT_BUS.addListener(this::syncVisuals);
        NeoForge.EVENT_BUS.addListener(ArrayCasterEntity::spareOwnerAndAllies);
        NeoForge.EVENT_BUS.addListener(dev.oculifelis.runicarrays.entity.MirrorBeams::onPlayerCast);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private void registerEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(RAEntities.ARRAY_CASTER.get(), ArrayCasterEntity.createCasterAttributes().build());
    }

    private void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(RADataReload.SCHOOL_STYLES);
        event.addListener(RADataReload.SPELL_BEHAVIORS);
        event.addListener(RADataReload.WELL_FUELS);
        event.addListener(RADataReload.WELL_TRICKLE);
        event.addListener(RADataReload.MIRROR_BEAMS);
        event.addListener(RADataReload.VFX_PALETTE);
    }

    private void registerThemes(AddPackFindersEvent event) {
        for (String key : List.of("wizards_tower", "arcane_anvil", "gilded_basalt", "inscribers_workshop",
                "ember_forge", "druids_grove", "stormspire")) {
            event.addPackFinders(id("resourcepacks/" + key), PackType.CLIENT_RESOURCES,
                    Component.translatable("pack.runicarrays." + key), PackSource.BUILT_IN, false, Pack.Position.TOP);
        }
    }

    private void syncVisuals(OnDatapackSyncEvent event) {
        var settings = RADataReload.serverVisuals();
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, settings));
    }

    private void recordProjectileSpell(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile shot)
                || shot.getPersistentData().contains("runicarrays_spell")) return;
        ResourceLocation id = null;
        if (shot.getOwner() instanceof ArrayCasterEntity caster) {
            id = caster.castingSpell();
            shot.getPersistentData().putBoolean(WardMirrorBlockEntity.TAG_ARRAY_SHOT, true);
            if (caster.getOwnerUuid() != null) shot.getPersistentData().putUUID(ArrayCasterEntity.TAG_ARRAY_OWNER, caster.getOwnerUuid());
            if (caster.isAllyCast() && caster.getOwnerUuid() != null) {
                var owner = event.getLevel().getPlayerByUUID(caster.getOwnerUuid());
                if (owner != null) shot.setOwner(owner);
            }
        } else if ((shot instanceof io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile
                || shot.getType().is(dev.oculifelis.runicarrays.registry.RATags.PRISM_INTERCEPTABLE))
                && shot.getOwner() instanceof LivingEntity owner) {
            var magic = MagicData.getPlayerMagicData(owner);
            if (magic != null && magic.isCasting()) {
                var active = magic.getCastingSpell();
                if (active != null && active.getSpell() != SpellRegistry.none()) id = active.getSpell().getSpellResource();
            }
        }
        if (id != null) shot.getPersistentData().putString("runicarrays_spell", id.toString());
    }

    private void onProjectileImpact(ProjectileImpactEvent event) {
        WardMirrorBlockEntity.handleProjectileImpact(event);
    }
}
