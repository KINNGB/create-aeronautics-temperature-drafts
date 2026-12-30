package com.atmosphere.untitled1.space;

import com.atmosphere.untitled1.heat.HeatBlocks;
import com.atmosphere.untitled1.heat.HeatSource;
import com.atmosphere.untitled1.heat.HeatSourceRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.*;

public class RoomScanner {
    public static final int MAX_VOLUME = 12000; // roughly 22x22x22

    public enum Status { SEALED, LEAK, CAP_REACHED }

    public record Room(boolean sealed, int volume, BlockPos anchor, int minY, int maxY,
                       List<HeatSource> sources, Set<BlockPos> vents, Set<BlockPos> cells, Status status) {}

    public static Room scan(Level level, BlockPos start) {
        BlockPos first = start.immutable();
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> checked = new HashSet<>();
        Set<BlockPos> vents = new HashSet<>();
        List<HeatSource> sources = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos anchor = first;
        int minY = first.getY(), maxY = first.getY();
        visited.add(first);
        queue.add(first);
        inspect(level, first, checked, sources, vents);
        Status status = !level.hasChunkAt(first) || isSkyExposed(level, first) ? Status.LEAK : Status.SEALED;

        search:
        while (status == Status.SEALED && !queue.isEmpty()) {
            BlockPos pos = queue.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (visited.contains(next)) continue;
                if (!level.hasChunkAt(next)) { status = Status.LEAK; break search; }
                inspect(level, next, checked, sources, vents);
                if (!canFlow(level, pos, dir)) continue;
                if (visited.size() >= MAX_VOLUME) { status = Status.CAP_REACHED; break search; }
                visited.add(next);
                // only real outside air is a leak, whatever blocks we passed on the way
                if (isSkyExposed(level, next)) { status = Status.LEAK; break search; }
                if (next.compareTo(anchor) < 0) anchor = next;
                minY = Math.min(minY, next.getY());
                maxY = Math.max(maxY, next.getY());
                queue.add(next);
            }
        }
        return new Room(status == Status.SEALED, visited.size(), anchor, minY, maxY,
                sources, vents, visited, status);
    }

    private static void inspect(Level level, BlockPos pos, Set<BlockPos> checked,
                                List<HeatSource> sources, Set<BlockPos> vents) {
        if (!checked.add(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        if (HeatSourceRegistry.powerOf(state) > 0) sources.add(HeatSourceRegistry.create(pos, state));
        if (state.is(Blocks.IRON_TRAPDOOR) && !state.getValue(TrapDoorBlock.OPEN)) vents.add(pos);
    }

    public static boolean isSkyExposed(Level level, BlockPos pos) {
        return pos.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
    }

    /** Can air move from this cell to its neighbour? Partial blocks only stop it with a covered face. */
    public static boolean canFlow(Level level, BlockPos from, Direction dir) {
        BlockPos to = from.relative(dir);
        if (!isPassable(level, from) || !isPassable(level, to)) return false;
        VoxelShape a = faceShape(level, from);
        VoxelShape b = faceShape(level, to);
        if (a.isEmpty() && b.isEmpty()) return true; // air, decor: fast path
        return !Shapes.mergedFaceOccludes(a, b, dir);
    }

    private static VoxelShape faceShape(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        // configured openings and open doors never block
        if (state.isAir() || state.is(HeatBlocks.LEAKING)
                || state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock) {
            return Shapes.empty();
        }
        return state.getCollisionShape(level, pos);
    }

    /** Kept for older callers. */
    public static boolean sealsFace(Level level, BlockPos pos, Direction face) {
        return !canFlow(level, pos, face);
    }

    /** True if the cell holds air at all (not a solid wall, closed door or pane). */
    public static boolean isPassable(Level level, BlockPos pos) {
        return !HeatBlocks.holdsHeat(level, pos);
    }
}
