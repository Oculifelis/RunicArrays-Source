package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.PocketArrayMarkerBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RABlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, RunicArraysMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpellPylonBlockEntity>> SPELL_PYLON =
            BLOCK_ENTITIES.register("spell_pylon", () ->
                    BlockEntityType.Builder.of(SpellPylonBlockEntity::new, RABlocks.SPELL_PYLON.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpellCircleNodeBlockEntity>> SPELL_CIRCLE_NODE =
            BLOCK_ENTITIES.register("spell_circle_node", () ->
                    BlockEntityType.Builder.of(SpellCircleNodeBlockEntity::new, RABlocks.SPELL_CIRCLE_NODE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WardMirrorBlockEntity>> WARD_MIRROR =
            BLOCK_ENTITIES.register("ward_mirror", () ->
                    BlockEntityType.Builder.of(WardMirrorBlockEntity::new, RABlocks.WARD_MIRROR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArcaneWellBlockEntity>> ARCANE_WELL =
            BLOCK_ENTITIES.register("arcane_well", () ->
                    BlockEntityType.Builder.of(ArcaneWellBlockEntity::new, RABlocks.ARCANE_WELL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChainRelayBlockEntity>> CHAIN_RELAY =
            BLOCK_ENTITIES.register("chain_relay", () ->
                    BlockEntityType.Builder.of(ChainRelayBlockEntity::new, RABlocks.CHAIN_RELAY.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PocketArrayMarkerBlockEntity>> POCKET_ARRAY_MARKER =
            BLOCK_ENTITIES.register("pocket_array_marker", () ->
                    BlockEntityType.Builder.of(PocketArrayMarkerBlockEntity::new, RABlocks.POCKET_ARRAY_MARKER.get()).build(null));

    private RABlockEntities() {}
}
