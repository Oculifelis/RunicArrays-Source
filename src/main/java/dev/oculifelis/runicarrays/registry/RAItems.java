package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.item.AttuningWandItem;
import dev.oculifelis.runicarrays.item.PocketArrayItem;
import dev.oculifelis.runicarrays.item.PrismFocusLensItem;
import dev.oculifelis.runicarrays.item.TooltipBlockItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RAItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RunicArraysMod.MOD_ID);

    public static final DeferredItem<BlockItem> SPELL_PYLON = ITEMS.register("spell_pylon",
            () -> new TooltipBlockItem(RABlocks.SPELL_PYLON.get(), new Item.Properties(), "tooltip.runicarrays.spell_pylon"));
    public static final DeferredItem<BlockItem> SPELL_CIRCLE_NODE = ITEMS.register("spell_circle_node",
            () -> new TooltipBlockItem(RABlocks.SPELL_CIRCLE_NODE.get(), new Item.Properties(), "tooltip.runicarrays.spell_circle_node"));
    public static final DeferredItem<BlockItem> WARD_MIRROR = ITEMS.register("ward_mirror",
            () -> new TooltipBlockItem(RABlocks.WARD_MIRROR.get(), new Item.Properties(), "tooltip.runicarrays.ward_mirror"));
    public static final DeferredItem<BlockItem> ARCANE_WELL = ITEMS.register("arcane_well",
            () -> new TooltipBlockItem(RABlocks.ARCANE_WELL.get(), new Item.Properties(), "tooltip.runicarrays.arcane_well"));
    public static final DeferredItem<BlockItem> CHAIN_RELAY = ITEMS.register("chain_relay",
            () -> new TooltipBlockItem(RABlocks.CHAIN_RELAY.get(), new Item.Properties(), "tooltip.runicarrays.chain_relay"));

    public static final DeferredItem<AttuningWandItem> ATTUNING_WAND =
            ITEMS.register("attuning_wand", () -> new AttuningWandItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<PrismFocusLensItem> REDIRECT_LENS =
            ITEMS.register("redirect_lens", () -> new PrismFocusLensItem("redirect", new Item.Properties().stacksTo(16)));
    public static final DeferredItem<PrismFocusLensItem> SPLIT_LENS =
            ITEMS.register("split_lens", () -> new PrismFocusLensItem("split", new Item.Properties().stacksTo(16)));
    public static final DeferredItem<PrismFocusLensItem> OVERCHARGE_LENS =
            ITEMS.register("overcharge_lens", () -> new PrismFocusLensItem("overcharge", new Item.Properties().stacksTo(16)));

    public static final DeferredItem<PocketArrayItem> POCKET_ARRAY =
            ITEMS.register("pocket_array", () -> new PocketArrayItem(new Item.Properties().stacksTo(1)));

    private RAItems() {}
}
