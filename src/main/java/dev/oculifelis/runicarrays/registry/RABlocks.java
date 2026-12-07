package dev.oculifelis.runicarrays.registry;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.ArcaneWellBlock;
import dev.oculifelis.runicarrays.block.ChainRelayBlock;
import dev.oculifelis.runicarrays.block.PocketArrayMarkerBlock;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.SpellPylonBlock;
import dev.oculifelis.runicarrays.block.WardMirrorBlock;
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

    public static final DeferredBlock<SpellPylonBlock> SPELL_PYLON =
            BLOCKS.register("spell_pylon", () -> new SpellPylonBlock(stoneProps().lightLevel(s -> 6)));

    public static final DeferredBlock<SpellCircleNodeBlock> SPELL_CIRCLE_NODE =
            BLOCKS.register("spell_circle_node", () -> new SpellCircleNodeBlock(stoneProps().strength(2.0f, 8.0f).lightLevel(s -> 7)));

    public static final DeferredBlock<WardMirrorBlock> WARD_MIRROR =
            BLOCKS.register("ward_mirror", () -> new WardMirrorBlock(stoneProps().sound(SoundType.AMETHYST).lightLevel(s -> 5)));

    public static final DeferredBlock<ArcaneWellBlock> ARCANE_WELL =
            BLOCKS.register("arcane_well", () -> new ArcaneWellBlock(stoneProps().lightLevel(s -> 8)));

    public static final DeferredBlock<ChainRelayBlock> CHAIN_RELAY =
            BLOCKS.register("chain_relay", () -> new ChainRelayBlock(stoneProps().strength(2.0f, 8.0f).lightLevel(s -> 5)));

    public static final DeferredBlock<PocketArrayMarkerBlock> POCKET_ARRAY_MARKER =
            BLOCKS.register("pocket_array_marker", () -> new PocketArrayMarkerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .noCollission()
                    .noOcclusion()
                    .strength(-1.0f, 3600000.0f)
                    .lightLevel(s -> 10)
                    .noLootTable()));

    private RABlocks() {}
}
