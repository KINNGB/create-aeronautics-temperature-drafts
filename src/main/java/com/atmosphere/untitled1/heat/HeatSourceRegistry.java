package com.atmosphere.untitled1.heat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.HashMap;
import java.util.Map;

public class HeatSourceRegistry {
    public record Type(double power, double range, boolean smoky) {}

    private static final Map<Block, Type> TYPES = new HashMap<>();

    static {
        //        блок                  сила  дальность  дым
        register(Blocks.CAMPFIRE,        15,   8,        true);
        register(Blocks.SOUL_CAMPFIRE,   10,   6,        true);
        register(Blocks.FURNACE,         10,   7,        true);
        register(Blocks.SMOKER,          10,   6,        true);
        register(Blocks.BLAST_FURNACE,   14,   8,        true);
        register(Blocks.LAVA,            20,  10,        false);
        register(Blocks.MAGMA_BLOCK,      6,   5,        false);
        // будущий очаг: register(МОЙ_ОЧАГ, 60, 12, true); дальность не больше HeatField.RADIUS
    }

    public static void register(Block block, double power, double range, boolean smoky) {
        TYPES.put(block, new Type(power, range, smoky));
    }

    private static Type typeOf(BlockState state) {
        Type type = TYPES.get(state.getBlock());
        if (type == null) return null;
        // всё, что умеет гаснуть, греет только зажжённым
        if (state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)) return null;
        return type;
    }

    public static double powerOf(BlockState state) {
        Type type = typeOf(state);
        return type == null ? 0.0 : type.power();
    }

    /** Вызывать только для блоков, у которых powerOf > 0. */
    public static HeatSource create(BlockPos pos, BlockState state) {
        Type type = typeOf(state);
        return new HeatSource(pos.immutable(), type.power(), type.range(), type.smoky());
    }
}
