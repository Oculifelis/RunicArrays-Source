package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ArrayKeystoneBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAFeatures;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RABlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, RunicArraysMod.MOD_ID);

    /** Registers the type only while its feature group is on; otherwise an unbound holder (isBound() is false). */
    private static <T extends BlockEntityType<?>> DeferredHolder<BlockEntityType<?>, T> type(RAFeatures group, String name, Supplier<T> factory) {
        return group.on() ? BLOCK_ENTITIES.register(name, factory)
                : DeferredHolder.create(Registries.BLOCK_ENTITY_TYPE, RunicArraysMod.id(name));
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpellPylonBlockEntity>> SPELL_PYLON =
            type(RAFeatures.SPELL_PYLONS, "spell_pylon", () ->
                    BlockEntityType.Builder.of(SpellPylonBlockEntity::new, RABlocks.SPELL_PYLON.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpellCircleNodeBlockEntity>> SPELL_CIRCLE_NODE =
            type(RAFeatures.SPELL_CIRCLES, "spell_circle_node", () ->
                    BlockEntityType.Builder.of(SpellCircleNodeBlockEntity::new, RABlocks.SPELL_CIRCLE_NODE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WardMirrorBlockEntity>> WARD_MIRROR =
            type(RAFeatures.WARD_MIRRORS, "ward_mirror", () ->
                    BlockEntityType.Builder.of(WardMirrorBlockEntity::new, RABlocks.WARD_MIRROR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArcaneWellBlockEntity>> ARCANE_WELL =
            type(RAFeatures.ARCANE_WELLS, "arcane_well", () ->
                    BlockEntityType.Builder.of(ArcaneWellBlockEntity::new, RABlocks.ARCANE_WELL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChainRelayBlockEntity>> CHAIN_RELAY =
            type(RAFeatures.CHAIN_RELAYS, "chain_relay", () ->
                    BlockEntityType.Builder.of(ChainRelayBlockEntity::new, RABlocks.CHAIN_RELAY.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PocketArrayMarkerBlockEntity>> POCKET_ARRAY_MARKER =
            type(RAFeatures.POCKET_ARRAYS, "pocket_array_marker", () ->
                    BlockEntityType.Builder.of(PocketArrayMarkerBlockEntity::new, RABlocks.POCKET_ARRAY_MARKER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArrayKeystoneBlockEntity>> ARRAY_KEYSTONE =
            type(RAFeatures.GRAND_ARRAYS, "array_keystone", () ->
                    BlockEntityType.Builder.of(ArrayKeystoneBlockEntity::new, RABlocks.ARRAY_KEYSTONE.get()).build(null));

    private RABlockEntities() {}
}
