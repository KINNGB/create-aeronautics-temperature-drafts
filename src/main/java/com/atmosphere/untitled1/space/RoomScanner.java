package com.atmosphere.untitled1.space;

import com.atmosphere.untitled1.heat.HeatBlocks;
import com.atmosphere.untitled1.heat.HeatSource;
import com.atmosphere.untitled1.heat.HeatSourceRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

public class RoomScanner {
    private static final int MAX_VOLUME = 4000; // больше этого считается открытым пространством

    public record Room(boolean sealed, int volume, BlockPos anchor, int minY, int maxY,
                       List<HeatSource> sources, Set<BlockPos> vents, Set<BlockPos> cells) {}

    public static Room scan(Level level, BlockPos start) {
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> checked = new HashSet<>();
        Set<BlockPos> vents = new HashSet<>();
        List<HeatSource> sources = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos first = start.immutable();
        BlockPos anchor = first;
        int minY = first.getY(), maxY = first.getY();
        boolean sealed = true;
        queue.add(first);
        visited.add(first);
        inspect(level, first, checked, sources, vents);

        search:
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (visited.contains(next)) continue;
                if (!level.hasChunkAt(next)) { sealed = false; break search; }
                inspect(level, next, checked, sources, vents);
                if (sealsFace(level, pos, dir) || sealsFace(level, next, dir.getOpposite())) continue;
                visited.add(next);
                if (visited.size() > MAX_VOLUME) { sealed = false; break search; }
                if (next.compareTo(anchor) < 0) anchor = next;
                minY = Math.min(minY, next.getY());
                maxY = Math.max(maxY, next.getY());
                queue.add(next);
            }
        }
        return new Room(sealed, visited.size(), anchor, minY, maxY, sources, vents, visited);
    }

    private static void inspect(Level level, BlockPos pos, Set<BlockPos> checked,
                                List<HeatSource> sources, Set<BlockPos> vents) {
        if (!checked.add(pos)) return;
        BlockState state = level.getBlockState(pos);
        double power = HeatSourceRegistry.powerOf(state);
        if (power > 0) sources.add(HeatSourceRegistry.create(pos, state));
        // закрытый железный люк = вентиляция
        if (state.is(Blocks.IRON_TRAPDOOR) && !state.getValue(TrapDoorBlock.OPEN)) vents.add(pos);
    }

    public static boolean sealsFace(Level level, BlockPos pos, Direction face) {
        return !isPassable(level, pos);
    }

    public static boolean isPassable(Level level, BlockPos pos) {
        return !HeatBlocks.holdsHeat(level, pos);
    }
}
