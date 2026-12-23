package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.data.PosTag;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** What the wand and the Pocket Array remember. Each value is one key in the item's NBT. */
public final class RADataComponents {
    /** One value in an item's NBT. A missing or broken entry reads as null. */
    public static final class Key<T> {
        private final String name;
        private final BiFunction<CompoundTag, String, T> reader;
        private final Function<T, Tag> writer;

        private Key(String name, BiFunction<CompoundTag, String, T> reader, Function<T, Tag> writer) {
            this.name = "runicarrays:" + name;
            this.reader = reader;
            this.writer = writer;
        }

        @Nullable
        public T get(ItemStack stack) {
            CompoundTag tag = stack.getTag();
            return tag != null && tag.contains(name) ? reader.apply(tag, name) : null;
        }

        public boolean has(ItemStack stack) {
            return get(stack) != null;
        }

        public void set(ItemStack stack, T value) {
            stack.addTagElement(name, writer.apply(value));
        }

        public void remove(ItemStack stack) {
            stack.removeTagKey(name);
        }
    }

    public static final Key<BlockPos> BOUND_POS = new Key<>("bound_pos", PosTag::read, PosTag::write);
    public static final Key<ResourceLocation> BOUND_DIMENSION = new Key<>("bound_dimension",
            (tag, k) -> ResourceLocation.tryParse(tag.getString(k)), id -> StringTag.valueOf(id.toString()));
    public static final Key<CompoundTag> POCKET_BLUEPRINT = new Key<>("pocket_blueprint",
            (tag, k) -> tag.contains(k, Tag.TAG_COMPOUND) ? tag.getCompound(k) : null, blueprint -> blueprint.copy());

    private RADataComponents() {}
}
