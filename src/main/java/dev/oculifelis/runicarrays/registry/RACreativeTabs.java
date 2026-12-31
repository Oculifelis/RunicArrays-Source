package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import java.util.List;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RACreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RunicArraysMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN =
            CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.runicarrays"))
                    .icon(() -> (RAItems.SPELL_PYLON.isBound() ? RAItems.SPELL_PYLON.get() : RAItems.ATTUNING_WAND.get()).getDefaultInstance())
                    .displayItems((params, output) -> {
                        // switched-off feature groups leave their items unregistered, so only bound ones are listed
                        for (DeferredItem<? extends Item> item : List.of(RAItems.SPELL_PYLON, RAItems.SPELL_CIRCLE_NODE,
                                RAItems.WARD_MIRROR, RAItems.ARCANE_WELL, RAItems.CHAIN_RELAY, RAItems.ARRAY_KEYSTONE, RAItems.ATTUNING_WAND,
                                RAItems.REDIRECT_LENS, RAItems.SPLIT_LENS, RAItems.OVERCHARGE_LENS, RAItems.POCKET_ARRAY)) {
                            if (item.isBound()) output.accept(item.get());
                        }
                    })
                    .build());

    private RACreativeTabs() {}
}
