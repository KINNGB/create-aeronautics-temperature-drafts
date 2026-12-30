package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.Untitled1;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class HeatBlocks {
    public static final TagKey<Block> LEAKING = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(Untitled1.MODID, "heat_leaking"));

    /** true = блок является стеной для тепла. */
    public static boolean holdsHeat(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(LEAKING)) return false;
        if (state.getBlock() instanceof DoorBlock) return !state.getValue(DoorBlock.OPEN);
        if (state.getBlock() instanceof TrapDoorBlock) return !state.getValue(TrapDoorBlock.OPEN);
        // стеклянные панели держат тепло (железные прутья уже в теге)
        if (state.getBlock() instanceof IronBarsBlock && !state.is(Blocks.IRON_BARS)) return true;
        return state.isCollisionShapeFullBlock(level, pos);
    }

    private HeatBlocks() {}
}
