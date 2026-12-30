package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.space.RoomScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class HeatField {
    public static final int RADIUS = 12; // максимальная дальность источника
    private static final double EXTRA_SOURCE = 0.8; // каждый следующий на 20% слабее предыдущего

    public static List<HeatSource> collect(Level level, BlockPos center, int r) {
        List<HeatSource> result = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (!level.hasChunkAt(p)) continue;
            var state = level.getBlockState(p);
            if (HeatSourceRegistry.powerOf(state) > 0) result.add(HeatSourceRegistry.create(p, state));
        }
        return result;
    }

    /** 100% + 80% + 64% + 51% ... (сильные источники первыми). */
    public static double combine(List<Double> values) {
        values.sort(Collections.reverseOrder());
        double sum = 0.0, k = 1.0;
        for (int i = 0; i < values.size(); i++) {
            sum += values.get(i) * k;
            k *= EXTRA_SOURCE;
        }
        return sum;
    }

    /** Прямое тепло: спадает с расстоянием и не проходит сквозь стены. */
    public static double radiant(Level level, List<HeatSource> sources, Vec3 point) {
        List<Double> values = new ArrayList<>();
        for (HeatSource s : sources) {
            Vec3 from = Vec3.atCenterOf(s.pos());
            double d = from.distanceTo(point);
            if (d >= s.range() || blocked(level, s.pos(), from, point)) continue;
            double f = 1.0 - d / s.range();
            values.add(s.power() * f * Math.sqrt(f));
        }
        return combine(values);
    }

    private static boolean blocked(Level level, BlockPos source, Vec3 from, Vec3 to) {
        BlockPos target = BlockPos.containing(to);
        int steps = (int) Math.ceil(from.distanceTo(to) * 8);
        for (int i = 1; i < steps; i++) {
            BlockPos p = BlockPos.containing(from.lerp(to, (double) i / steps));
            if (p.equals(source) || p.equals(target)) continue;
            if (!RoomScanner.isPassable(level, p)) return true;
        }
        return false;
    }
}
