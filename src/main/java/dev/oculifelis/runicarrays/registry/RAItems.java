package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.item.AttuningWandItem;
import dev.oculifelis.runicarrays.item.PocketArrayItem;
import dev.oculifelis.runicarrays.item.PrismFocusLensItem;
import dev.oculifelis.runicarrays.item.TooltipBlockItem;
import dev.oculifelis.runicarrays.config.RAFeatures;
import java.util.function.Supplier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RAItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RunicArraysMod.MOD_ID);

    /** Registers the item only while its feature group is on; otherwise an unbound holder (isBound() is false). */
    private static <I extends Item> DeferredItem<I> item(RAFeatures group, String name, Supplier<I> factory) {
        return group.on() ? ITEMS.register(name, factory) : DeferredItem.createItem(RunicArraysMod.id(name));
    }

    public static final DeferredItem<BlockItem> SPELL_PYLON = item(RAFeatures.SPELL_PYLONS, "spell_pylon",
            () -> new TooltipBlockItem(RABlocks.SPELL_PYLON.get(), new Item.Properties(), "tooltip.runicarrays.spell_pylon"));
    public static final DeferredItem<BlockItem> SPELL_CIRCLE_NODE = item(RAFeatures.SPELL_CIRCLES, "spell_circle_node",
            () -> new TooltipBlockItem(RABlocks.SPELL_CIRCLE_NODE.get(), new Item.Properties(), "tooltip.runicarrays.spell_circle_node"));
    public static final DeferredItem<BlockItem> WARD_MIRROR = item(RAFeatures.WARD_MIRRORS, "ward_mirror",
            () -> new TooltipBlockItem(RABlocks.WARD_MIRROR.get(), new Item.Properties(), "tooltip.runicarrays.ward_mirror"));
    public static final DeferredItem<BlockItem> ARCANE_WELL = item(RAFeatures.ARCANE_WELLS, "arcane_well",
            () -> new TooltipBlockItem(RABlocks.ARCANE_WELL.get(), new Item.Properties(), "tooltip.runicarrays.arcane_well"));
    public static final DeferredItem<BlockItem> CHAIN_RELAY = item(RAFeatures.CHAIN_RELAYS, "chain_relay",
            () -> new TooltipBlockItem(RABlocks.CHAIN_RELAY.get(), new Item.Properties(), "tooltip.runicarrays.chain_relay"));
    public static final DeferredItem<BlockItem> ARRAY_KEYSTONE = item(RAFeatures.GRAND_ARRAYS, "array_keystone",
            () -> new TooltipBlockItem(RABlocks.ARRAY_KEYSTONE.get(), new Item.Properties(), "tooltip.runicarrays.array_keystone"));

    public static final DeferredItem<AttuningWandItem> ATTUNING_WAND =
            ITEMS.register("attuning_wand", () -> new AttuningWandItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<PrismFocusLensItem> REDIRECT_LENS =
            item(RAFeatures.WARD_MIRRORS, "redirect_lens", () -> new PrismFocusLensItem("redirect", new Item.Properties().stacksTo(16)));
    public static final DeferredItem<PrismFocusLensItem> SPLIT_LENS =
            item(RAFeatures.WARD_MIRRORS, "split_lens", () -> new PrismFocusLensItem("split", new Item.Properties().stacksTo(16)));
    public static final DeferredItem<PrismFocusLensItem> OVERCHARGE_LENS =
            item(RAFeatures.WARD_MIRRORS, "overcharge_lens", () -> new PrismFocusLensItem("overcharge", new Item.Properties().stacksTo(16)));

    public static final DeferredItem<PocketArrayItem> POCKET_ARRAY =
            item(RAFeatures.POCKET_ARRAYS, "pocket_array", () -> new PocketArrayItem(new Item.Properties().stacksTo(1)));

    private RAItems() {}
}
