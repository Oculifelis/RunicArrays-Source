package dev.oculifelis.runicarrays.item;

import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class PrismFocusLensItem extends Item {
    private final String modeKey;

    public PrismFocusLensItem(String modeKey, Properties props) {
        super(props);
        this.modeKey = modeKey;
    }

    public String getModeKey() {
        return modeKey;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level ctx, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.runicarrays.lens_" + modeKey));
    }
}
