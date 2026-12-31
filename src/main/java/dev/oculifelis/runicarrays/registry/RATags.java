package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;

public final class RATags {
    public static final TagKey<EntityType<?>> PYLON_IGNORED = TagKey.create(
            Registries.ENTITY_TYPE, RunicArraysMod.id("pylon_ignored"));
    public static final TagKey<EntityType<?>> PYLON_PRIORITY = TagKey.create(
            Registries.ENTITY_TYPE, RunicArraysMod.id("pylon_priority"));
    public static final TagKey<EntityType<?>> PRISM_INTERCEPTABLE = TagKey.create(
            Registries.ENTITY_TYPE, RunicArraysMod.id("prism_interceptable"));

    /** Plants and snow a Pocket Array marker breaks to make room for itself. */
    public static final TagKey<Block> POCKET_ARRAY_BREAKS = TagKey.create(
            Registries.BLOCK, RunicArraysMod.id("pocket_array_breaks"));

    private RATags() {}
}
