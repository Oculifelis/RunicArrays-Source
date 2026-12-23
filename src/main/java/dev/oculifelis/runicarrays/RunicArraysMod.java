package dev.oculifelis.runicarrays;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.resource.PathPackResources;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import com.mojang.logging.LogUtils;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.FeatureCondition;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.config.RAFeatures;
import net.minecraftforge.common.crafting.CraftingHelper;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.item.PocketArrayItem;
import dev.oculifelis.runicarrays.network.RANetwork;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RABlocks;
import dev.oculifelis.runicarrays.registry.RACreativeTabs;
import dev.oculifelis.runicarrays.registry.RAEntities;
import dev.oculifelis.runicarrays.registry.RAItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.slf4j.Logger;

@Mod(RunicArraysMod.MOD_ID)
public class RunicArraysMod {
    public static final String MOD_ID = "runicarrays";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RunicArraysMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        // The feature switches decide registration and Forge reads common configs too late for that, so the file is
        // read right here, before any registry class loads.
        RAConfig.loadFeatures();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, RAConfig.SERVER_SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, RAConfig.CLIENT_SPEC);
        for (RAFeatures f : RAFeatures.values()) if (!f.on()) LOGGER.info("Runic Arrays feature group off: {}", f.key());

        RANetwork.register();
        RABlocks.BLOCKS.register(modEventBus);
        RAItems.ITEMS.register(modEventBus);
        RABlockEntities.BLOCK_ENTITIES.register(modEventBus);
        RAEntities.ENTITY_TYPES.register(modEventBus);
        RACreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(this::registerEntityAttributes);
        modEventBus.addListener(this::registerThemes);
        modEventBus.addListener(this::commonSetup);
        MinecraftForge.EVENT_BUS.addListener(this::onAddReloadListeners);
        if (RAFeatures.WARD_MIRRORS.on()) MinecraftForge.EVENT_BUS.addListener(this::onProjectileImpact);
        MinecraftForge.EVENT_BUS.addListener(this::recordProjectileSpell);
        MinecraftForge.EVENT_BUS.addListener(this::syncVisuals);
        MinecraftForge.EVENT_BUS.addListener(ArrayCasterEntity::spareOwnerAndAllies);
        MinecraftForge.EVENT_BUS.addListener(ArrayCasterEntity::spareFromEffects);
        MinecraftForge.EVENT_BUS.addListener(ArrayCasterEntity::evenDamage);
        if (RAFeatures.POCKET_ARRAYS.on()) {
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, PocketArrayItem::restoreCooldown);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerRespawnEvent.class, PocketArrayItem::restoreCooldown);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerChangedDimensionEvent.class, PocketArrayItem::restoreCooldown);
        }
        if (RAFeatures.WARD_MIRRORS.on()) {
            MinecraftForge.EVENT_BUS.addListener(dev.oculifelis.runicarrays.entity.MirrorBeams::onPlayerCast);
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }

    /** Mods load in parallel and Forge keeps condition types in a plain map, so this waits for the main thread. */
    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> CraftingHelper.register(FeatureCondition.Serializer.INSTANCE));
    }

    private void registerEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(RAEntities.ARRAY_CASTER.get(), ArrayCasterEntity.createCasterAttributes().build());
    }

    private void onAddReloadListeners(AddReloadListenerEvent event) {
        RADataReload.setConditionContext(event.getConditionContext());
        event.addListener(RADataReload.SCHOOL_STYLES);
        event.addListener(RADataReload.SPELL_BEHAVIORS);
        event.addListener(RADataReload.WELL_FUELS);
        event.addListener(RADataReload.WELL_TRICKLE);
        event.addListener(RADataReload.MIRROR_BEAMS);
        event.addListener(RADataReload.VFX_PALETTE);
    }

    private void registerThemes(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        if (RAFeatures.MATERIAL_PACKS.on()) {
            for (String key : List.of("wizards_tower", "arcane_anvil", "gilded_basalt", "inscribers_workshop",
                    "ember_forge", "druids_grove", "stormspire")) {
                addPack(event, "resourcepacks/" + key,
                        Component.translatable("pack.runicarrays." + key), false);
            }
        }
        // A switched-off group gets a fixed pack that hides its guide pages (they name items that are not registered).
        // Relays also hide without wells (they run on well mana), and Pocket Arrays without both pylons and circles
        // (nothing can teach them a spell); their recipes carry the same conditions.
        for (RAFeatures f : List.of(RAFeatures.SPELL_PYLONS, RAFeatures.SPELL_CIRCLES, RAFeatures.WARD_MIRRORS,
                RAFeatures.ARCANE_WELLS, RAFeatures.CHAIN_RELAYS, RAFeatures.POCKET_ARRAYS)) {
            boolean usable = f.on() && switch (f) {
                case CHAIN_RELAYS -> RAFeatures.ARCANE_WELLS.on();
                case POCKET_ARRAYS -> RAFeatures.SPELL_PYLONS.on() || RAFeatures.SPELL_CIRCLES.on();
                default -> true;
            };
            if (usable) continue;
            addPack(event, "featurepacks/" + f.key(),
                    Component.translatable("pack.runicarrays.feature_off." + f.key()), true);
        }
    }

    /** Adds a pack folder from this jar to the client's resource packs. */
    private static void addPack(AddPackFindersEvent event, String folder, Component title, boolean always) {
        String packId = "mod/" + id(folder);
        var root = ModList.get().getModFileById(MOD_ID).getFile().findResource(folder);
        Pack pack = Pack.readMetaAndCreate(packId, title, always, name -> new PathPackResources(name, true, root),
                PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) event.addRepositorySource(packs -> packs.accept(pack));
    }

    private void syncVisuals(OnDatapackSyncEvent event) {
        var settings = RADataReload.serverVisuals();
        var players = event.getPlayer() != null ? List.of(event.getPlayer()) : event.getPlayerList().getPlayers();
        players.forEach(player -> RANetwork.sendToPlayer(player, settings));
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
