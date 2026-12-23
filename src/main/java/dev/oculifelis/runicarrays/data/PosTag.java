package dev.oculifelis.runicarrays.data;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/** Block positions in saved data, always as an int array of x, y and z. */
public final class PosTag {
    private PosTag() {}

    public static Tag write(BlockPos pos) {
        return new IntArrayTag(new int[]{pos.getX(), pos.getY(), pos.getZ()});
    }

    @Nullable
    public static BlockPos read(CompoundTag tag, String key) {
        int[] arr = tag.getIntArray(key);
        return arr.length == 3 ? new BlockPos(arr[0], arr[1], arr[2]) : null;
    }
}
