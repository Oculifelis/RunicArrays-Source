package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.ArcaneWellBlock;
import dev.oculifelis.runicarrays.block.ArrayKeystoneBlock;
import dev.oculifelis.runicarrays.block.ChainRelayBlock;
import dev.oculifelis.runicarrays.block.PocketArrayMarkerBlock;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.SpellPylonBlock;
import dev.oculifelis.runicarrays.block.WardMirrorBlock;
import dev.oculifelis.runicarrays.config.RAFeatures;
import java.util.function.Supplier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RABlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(RunicArraysMod.MOD_ID);

    private static BlockBehaviour.Properties stoneProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.DEEPSLATE)
                .strength(3.5f, 10.0f)
                .sound(SoundType.DEEPSLATE)
                .requiresCorrectToolForDrops()
                .noOcclusion();
    }

    /** Registers the block only while its feature group is on; otherwise an unbound holder (isBound() is false). */
    private static <B extends Block> DeferredBlock<B> block(RAFeatures group, String name, Supplier<B> factory) {
        return group.on() ? BLOCKS.register(name, factory) : DeferredBlock.createBlock(RunicArraysMod.id(name));
    }

    public static final DeferredBlock<SpellPylonBlock> SPELL_PYLON =
            block(RAFeatures.SPELL_PYLONS, "spell_pylon", () -> new SpellPylonBlock(stoneProps().lightLevel(s -> 6)));

    public static final DeferredBlock<SpellCircleNodeBlock> SPELL_CIRCLE_NODE =
            block(RAFeatures.SPELL_CIRCLES, "spell_circle_node", () -> new SpellCircleNodeBlock(stoneProps().strength(2.0f, 8.0f).lightLevel(s -> 7)));

    public static final DeferredBlock<WardMirrorBlock> WARD_MIRROR =
            block(RAFeatures.WARD_MIRRORS, "ward_mirror", () -> new WardMirrorBlock(stoneProps().sound(SoundType.AMETHYST).lightLevel(s -> 5)));

    public static final DeferredBlock<ArcaneWellBlock> ARCANE_WELL =
            block(RAFeatures.ARCANE_WELLS, "arcane_well", () -> new ArcaneWellBlock(stoneProps().lightLevel(s -> 8)));

    public static final DeferredBlock<ChainRelayBlock> CHAIN_RELAY =
            block(RAFeatures.CHAIN_RELAYS, "chain_relay", () -> new ChainRelayBlock(stoneProps().strength(2.0f, 8.0f).lightLevel(s -> 5)));

    public static final DeferredBlock<PocketArrayMarkerBlock> POCKET_ARRAY_MARKER =
            block(RAFeatures.POCKET_ARRAYS, "pocket_array_marker", () -> new PocketArrayMarkerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .noCollission()
                    .noOcclusion()
                    .strength(-1.0f, 3600000.0f)
                    .lightLevel(s -> 10)
                    .noLootTable()));

    public static final DeferredBlock<ArrayKeystoneBlock> ARRAY_KEYSTONE =
            block(RAFeatures.GRAND_ARRAYS, "array_keystone", () -> new ArrayKeystoneBlock(stoneProps().lightLevel(s -> 7)));

    private RABlocks() {}
}
