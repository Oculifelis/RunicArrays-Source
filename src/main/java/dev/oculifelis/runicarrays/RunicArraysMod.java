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
import com.mojang.serialization.MapCodec;
import dev.oculifelis.runicarrays.config.FeatureCondition;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.item.PocketArrayItem;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;

@Mod(RunicArraysMod.MOD_ID)
public class RunicArraysMod {
    public static final String MOD_ID = "runicarrays";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, MOD_ID);

    static {
        CONDITIONS.register("feature", () -> FeatureCondition.CODEC);
    }

    public RunicArraysMod(IEventBus modEventBus, ModContainer modContainer) {
        // The feature switches are a startup config: read right here, before any registry class loads.
        modContainer.registerConfig(ModConfig.Type.STARTUP, RAConfig.FEATURES_SPEC, RAConfig.FEATURES_FILE);
        modContainer.registerConfig(ModConfig.Type.SERVER, RAConfig.SERVER_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, RAConfig.CLIENT_SPEC);
        for (RAFeatures f : RAFeatures.values()) if (!f.on()) LOGGER.info("Runic Arrays feature group off: {}", f.key());

        CONDITIONS.register(modEventBus);
        RADataComponents.DATA_COMPONENTS.register(modEventBus);
        RABlocks.BLOCKS.register(modEventBus);
        RAItems.ITEMS.register(modEventBus);
        RABlockEntities.BLOCK_ENTITIES.register(modEventBus);
        RAEntities.ENTITY_TYPES.register(modEventBus);
        RACreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(this::registerEntityAttributes);
        modEventBus.addListener(this::registerThemes);
        modEventBus.addListener(RANetwork::registerPayloads);
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListeners);
        if (RAFeatures.WARD_MIRRORS.on()) NeoForge.EVENT_BUS.addListener(this::onProjectileImpact);
        NeoForge.EVENT_BUS.addListener(this::recordProjectileSpell);
        NeoForge.EVENT_BUS.addListener(this::syncVisuals);
        NeoForge.EVENT_BUS.addListener(ArrayCasterEntity::spareOwnerAndAllies);
        NeoForge.EVENT_BUS.addListener(ArrayCasterEntity::spareFromEffects);
        if (RAFeatures.POCKET_ARRAYS.on()) {
            NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, PocketArrayItem::restoreCooldown);
            NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, PocketArrayItem::restoreCooldown);
            NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, PocketArrayItem::restoreCooldown);
        }
        if (RAFeatures.SPELL_CIRCLES.on()) {
            NeoForge.EVENT_BUS.addListener(dev.oculifelis.runicarrays.block.entity.StrideCast::guardTeleport);
        }
        if (RAFeatures.WARD_MIRRORS.on()) {
            NeoForge.EVENT_BUS.addListener(dev.oculifelis.runicarrays.entity.MirrorBeams::onPlayerCast);
        }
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
        event.addListener(RADataReload.HELD_SPELLS);
        if (RAFeatures.GRAND_ARRAYS.on()) event.addListener(RADataReload.GRAND_ARRAYS);
        event.addListener(RADataReload.VFX_PALETTE);
    }

    private void registerThemes(AddPackFindersEvent event) {
        if (RAFeatures.MATERIAL_PACKS.on()) {
            for (String key : List.of("wizards_tower", "arcane_anvil", "gilded_basalt", "inscribers_workshop",
                    "ember_forge", "druids_grove", "stormspire")) {
                event.addPackFinders(id("resourcepacks/" + key), PackType.CLIENT_RESOURCES,
                        Component.translatable("pack.runicarrays." + key), PackSource.BUILT_IN, false, Pack.Position.TOP);
            }
        }
        // A switched-off group gets a fixed pack that hides its guide pages (they name items that are not registered).
        // Relays also hide without wells (they run on well mana), and Pocket Arrays without both pylons and circles
        // (nothing can teach them a spell), and the Array Keystone without circles; their recipes carry the same conditions.
        for (RAFeatures f : List.of(RAFeatures.SPELL_PYLONS, RAFeatures.SPELL_CIRCLES, RAFeatures.WARD_MIRRORS,
                RAFeatures.ARCANE_WELLS, RAFeatures.CHAIN_RELAYS, RAFeatures.POCKET_ARRAYS, RAFeatures.GRAND_ARRAYS)) {
            boolean usable = f.on() && switch (f) {
                case CHAIN_RELAYS -> RAFeatures.ARCANE_WELLS.on();
                case GRAND_ARRAYS -> RAFeatures.SPELL_CIRCLES.on();
                case POCKET_ARRAYS -> RAFeatures.SPELL_PYLONS.on() || RAFeatures.SPELL_CIRCLES.on();
                default -> true;
            };
            if (usable) continue;
            event.addPackFinders(id("featurepacks/" + f.key()), PackType.CLIENT_RESOURCES,
                    Component.translatable("pack.runicarrays.feature_off." + f.key()), PackSource.BUILT_IN, true, Pack.Position.TOP);
        }
    }

    private void syncVisuals(OnDatapackSyncEvent event) {
        var settings = RADataReload.serverVisuals();
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, settings));
    }

    private void recordProjectileSpell(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk()) return;
        ArrayCasterEntity.adopt(event.getEntity());
        if (!(event.getEntity() instanceof Projectile shot)
                || shot.getPersistentData().contains("runicarrays_spell")) return;
        ResourceLocation id = null;
        if (shot.getOwner() instanceof ArrayCasterEntity caster) {
            id = caster.castingSpell();
            shot.getPersistentData().putBoolean(WardMirrorBlockEntity.TAG_ARRAY_SHOT, true);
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
