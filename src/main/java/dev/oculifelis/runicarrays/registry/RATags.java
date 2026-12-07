package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

public final class RATags {
    public static final TagKey<EntityType<?>> PYLON_IGNORED = TagKey.create(
            Registries.ENTITY_TYPE, RunicArraysMod.id("pylon_ignored"));
    public static final TagKey<EntityType<?>> PYLON_PRIORITY = TagKey.create(
            Registries.ENTITY_TYPE, RunicArraysMod.id("pylon_priority"));
    public static final TagKey<EntityType<?>> PRISM_INTERCEPTABLE = TagKey.create(
            Registries.ENTITY_TYPE, RunicArraysMod.id("prism_interceptable"));

    private RATags() {}
}
