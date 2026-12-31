package dev.oculifelis.runicarrays.compat;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.ArcaneWellBlock;
import dev.oculifelis.runicarrays.block.ChainRelayBlock;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.SpellPylonBlock;
import dev.oculifelis.runicarrays.block.WardMirrorBlock;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.config.RAFeatures;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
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
        if (!RAFeatures.JADE.on()) return;
        if (RAFeatures.ARCANE_WELLS.on()) registration.registerBlockComponent(ManaProvider.INSTANCE, ArcaneWellBlock.class);
        if (RAFeatures.SPELL_PYLONS.on()) registration.registerBlockComponent(DeviceProvider.PYLON, SpellPylonBlock.class);
        if (RAFeatures.SPELL_CIRCLES.on()) registration.registerBlockComponent(DeviceProvider.CIRCLE, SpellCircleNodeBlock.class);
        if (RAFeatures.CHAIN_RELAYS.on()) registration.registerBlockComponent(DeviceProvider.RELAY, ChainRelayBlock.class);
        if (RAFeatures.WARD_MIRRORS.on()) registration.registerBlockComponent(DeviceProvider.MIRROR, WardMirrorBlock.class);
    }

    private enum DeviceProvider implements IBlockComponentProvider {
        PYLON("spell_pylon"), CIRCLE("spell_circle"), RELAY("chain_relay"), MIRROR("ward_mirror");

        private final ResourceLocation id;

        DeviceProvider(String name) { this.id = RunicArraysMod.id(name); }

        @Override
        public ResourceLocation getUid() { return id; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (accessor.getBlockEntity() instanceof SpellPylonBlockEntity pylon) {
                addSpell(tooltip, accessor, pylon.getActiveSpell(), pylon.getImprintedSpellLevel());
                tooltip.add(Component.translatable("runicarrays.jade.target", pylon.getTargetMode().displayName()));
                addWellLink(tooltip, pylon.getLinkedWellPos() != null);
            } else if (accessor.getBlockEntity() instanceof SpellCircleNodeBlockEntity circle) {
                addSpell(tooltip, accessor, circle.getActiveSpell(), circle.getSpellLevel());
                tooltip.add(Component.translatable("runicarrays.jade.trigger", circle.getTriggerMode().displayName()));
                addWellLink(tooltip, circle.getLinkedWellPos() != null);
            } else if (accessor.getBlockEntity() instanceof ChainRelayBlockEntity relay) {
                String seconds = NumberFormat.getNumberInstance().format(relay.getDelayTicks() / 20.0);
                tooltip.add(Component.translatable("runicarrays.jade.delay", seconds));
                tooltip.add(Component.translatable("runicarrays.jade.targets", relay.getTargets().size()));
            } else if (accessor.getBlockEntity() instanceof WardMirrorBlockEntity mirror) {
                tooltip.add(Component.translatable("runicarrays.jade.lens", mirror.getLensMode().displayName()));
                tooltip.add(Component.translatable("runicarrays.jade.angles", mirror.getAimYaw(), mirror.getAimPitch()));
            }
        }

        private static void addSpell(ITooltip tooltip, BlockAccessor accessor, AbstractSpell spell, int level) {
            tooltip.add(spell == null || spell == SpellRegistry.none()
                    ? Component.translatable("runicarrays.jade.no_spell")
                    : Component.translatable("runicarrays.jade.spell", spell.getDisplayName(accessor.getPlayer()), level));
        }

        private static void addWellLink(ITooltip tooltip, boolean linked) {
            tooltip.add(Component.translatable(linked ? "runicarrays.jade.well_linked" : "runicarrays.jade.well_unlinked"));
        }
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
