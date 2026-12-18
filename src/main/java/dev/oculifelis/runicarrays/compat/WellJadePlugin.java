package dev.oculifelis.runicarrays.compat;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.ArcaneWellBlock;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.IElementHelper;

import java.text.NumberFormat;

@WailaPlugin
public final class WellJadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        if (!dev.oculifelis.runicarrays.config.RAFeatures.JADE.on()
                || !dev.oculifelis.runicarrays.config.RAFeatures.ARCANE_WELLS.on()) return;
        registration.registerBlockComponent(ManaProvider.INSTANCE, ArcaneWellBlock.class);
    }

    private enum ManaProvider implements IBlockComponentProvider {
        INSTANCE;

        private static final ResourceLocation ID = RunicArraysMod.id("well_mana");

        @Override
        public ResourceLocation getUid() {
            return ID;
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (accessor.getBlockEntity() instanceof ArcaneWellBlockEntity well) {
                var numbers = NumberFormat.getNumberInstance();
                var label = Component.translatable("runicarrays.well.mana",
                        numbers.format(Math.min(well.getStoredMana(), well.getMaxMana())), numbers.format(well.getMaxMana()));
                var elements = IElementHelper.get();
                var style = elements.progressStyle().color(0xFF003A4A, 0xFF008FB9)
                        .textColor(0xFF000000 | ChatFormatting.AQUA.getColor());
                tooltip.add(elements.progress(well.getFillRatio(), label, style, BoxStyle.getNestedBox(), true));
            }
        }
    }
}
