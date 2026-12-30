package com.atmosphere.untitled1.heat;

import net.minecraft.core.BlockPos;

public record HeatSource(BlockPos pos, double power, double range, boolean smoky) {
}
