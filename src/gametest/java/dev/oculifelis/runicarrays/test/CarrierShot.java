package dev.oculifelis.runicarrays.test;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/** A thrown weapon from some other mod: a plain projectile that holds its item in its own field and drops it when it lands. */
@EventBusSubscriber(modid = "runicarrays_test", bus = EventBusSubscriber.Bus.MOD)
public class CarrierShot extends Projectile {
    static EntityType<CarrierShot> type;

    ItemStack carried = ItemStack.EMPTY;

    public CarrierShot(EntityType<? extends CarrierShot> type, Level level) {
        super(type, level);
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("runicarrays_test", "carrier_shot"), () -> {
            type = EntityType.Builder.<CarrierShot>of(CarrierShot::new, MobCategory.MISC).sized(0.25F, 0.25F).build("carrier_shot");
            return type;
        });
    }

    /** How many of an item the shots and the dropped items in an area hold together. */
    static int count(Level level, AABB area, Item item) {
        int total = 0;
        for (CarrierShot shot : level.getEntitiesOfClass(CarrierShot.class, area, s -> s.carried.is(item))) total += shot.carried.getCount();
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, area, d -> d.getItem().is(item))) total += drop.getItem().getCount();
        return total;
    }

    /** Every shot in an area lands: it drops what it holds and is gone. */
    static void landAll(Level level, AABB area) {
        for (CarrierShot shot : level.getEntitiesOfClass(CarrierShot.class, area)) {
            if (!shot.carried.isEmpty()) shot.spawnAtLocation(shot.carried);
            shot.carried = ItemStack.EMPTY;
            shot.discard();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!carried.isEmpty()) tag.put("Carried", carried.save(registryAccess()));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        carried = ItemStack.parseOptional(registryAccess(), tag.getCompound("Carried"));
    }
}
