package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RAEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, RunicArraysMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ArrayCasterEntity>> ARRAY_CASTER =
            ENTITY_TYPES.register("array_caster", () -> EntityType.Builder.of(ArrayCasterEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(4)
                    .build("array_caster"));

    private RAEntities() {}
}
