package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RACreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RunicArraysMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN =
            CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.runicarrays"))
                    .icon(() -> RAItems.SPELL_PYLON.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(RAItems.SPELL_PYLON.get());
                        output.accept(RAItems.SPELL_CIRCLE_NODE.get());
                        output.accept(RAItems.WARD_MIRROR.get());
                        output.accept(RAItems.ARCANE_WELL.get());
                        output.accept(RAItems.CHAIN_RELAY.get());
                        output.accept(RAItems.ATTUNING_WAND.get());
                        output.accept(RAItems.REDIRECT_LENS.get());
                        output.accept(RAItems.SPLIT_LENS.get());
                        output.accept(RAItems.OVERCHARGE_LENS.get());
                        output.accept(RAItems.POCKET_ARRAY.get());
                    })
                    .build());

    private RACreativeTabs() {}
}
