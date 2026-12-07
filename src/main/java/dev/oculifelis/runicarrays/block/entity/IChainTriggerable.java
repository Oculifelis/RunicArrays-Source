package dev.oculifelis.runicarrays.block.entity;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

public interface IChainTriggerable {
    boolean triggerFromChain(int remainingDepth, @Nullable BlockPos sourcePos);
}
