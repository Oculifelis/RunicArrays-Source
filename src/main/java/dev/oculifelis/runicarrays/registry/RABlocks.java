package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.ArcaneWellBlock;
import dev.oculifelis.runicarrays.block.ChainRelayBlock;
import dev.oculifelis.runicarrays.block.PocketArrayMarkerBlock;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.SpellPylonBlock;
import dev.oculifelis.runicarrays.block.WardMirrorBlock;
import dev.oculifelis.runicarrays.config.RAFeatures;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

public final class RABlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, RunicArraysMod.MOD_ID);

    private static BlockBehaviour.Properties stoneProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.DEEPSLATE)
                .strength(3.5f, 10.0f)
                .sound(SoundType.DEEPSLATE)
                .requiresCorrectToolForDrops()
                .noOcclusion();
    }

    /** Registers the block only while its feature group is on; otherwise an empty holder (isPresent() is false). */
    private static <B extends Block> RegistryObject<B> block(RAFeatures group, String name, Supplier<B> factory) {
        return group.on() ? BLOCKS.register(name, factory) : RegistryObject.create(RunicArraysMod.id(name), Registries.BLOCK, RunicArraysMod.MOD_ID);
    }

    public static final RegistryObject<SpellPylonBlock> SPELL_PYLON =
            block(RAFeatures.SPELL_PYLONS, "spell_pylon", () -> new SpellPylonBlock(stoneProps().lightLevel(s -> 6)));

    public static final RegistryObject<SpellCircleNodeBlock> SPELL_CIRCLE_NODE =
            block(RAFeatures.SPELL_CIRCLES, "spell_circle_node", () -> new SpellCircleNodeBlock(stoneProps().strength(2.0f, 8.0f).lightLevel(s -> 7)));

    public static final RegistryObject<WardMirrorBlock> WARD_MIRROR =
            block(RAFeatures.WARD_MIRRORS, "ward_mirror", () -> new WardMirrorBlock(stoneProps().sound(SoundType.AMETHYST).lightLevel(s -> 5)));

    public static final RegistryObject<ArcaneWellBlock> ARCANE_WELL =
            block(RAFeatures.ARCANE_WELLS, "arcane_well", () -> new ArcaneWellBlock(stoneProps().lightLevel(s -> 8)));

    public static final RegistryObject<ChainRelayBlock> CHAIN_RELAY =
            block(RAFeatures.CHAIN_RELAYS, "chain_relay", () -> new ChainRelayBlock(stoneProps().strength(2.0f, 8.0f).lightLevel(s -> 5)));

    public static final RegistryObject<PocketArrayMarkerBlock> POCKET_ARRAY_MARKER =
            block(RAFeatures.POCKET_ARRAYS, "pocket_array_marker", () -> new PocketArrayMarkerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .noCollission()
                    .noOcclusion()
                    .strength(-1.0f, 3600000.0f)
                    .lightLevel(s -> 10)
                    .noLootTable()));

    private RABlocks() {}
}
