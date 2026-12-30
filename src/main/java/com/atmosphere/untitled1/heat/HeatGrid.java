package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.space.RoomCache;
import com.atmosphere.untitled1.space.RoomScanner;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

/**
 * Warm air lives in cells. It rises fast, spreads sideways, sinks slowly.
 * airSpeed only changes how many simulation steps run per second.
 */
public class HeatGrid {
    private static final float UP = 0.30f;
    private static final float UP_BIAS = 0.92f;      // ceiling ends up slightly warmer per block
    private static final float SIDE = 0.08f;
    private static final float SIDE_BLOCKED = 0.13f; // nothing above: push sideways harder
    private static final float DOWN = 0.02f;
    private static final float LOSS = 0.0008f;       // indoor loss per step
    private static final float SKY_LOSS = 0.06f;     // loss in open air per step
    private static final float GAIN = 0.1f;
    private static final float SOURCE_MAX = 30f;     // heaters saturate: combining stays bounded
    private static final float FALLBACK_PEAK = 8f;   // local warmth in a leaking room
    private static final int FALLBACK_RADIUS = 4;
    private static final float MIN_HEAT = 0.02f;
    private static final int MAX_CELLS = 24000;
    private static final double STEPS_PER_SECOND = 8.0;

    private record Memo(RoomScanner.Room room, long time) {}

    private static final Map<ResourceKey<Level>, HeatGrid> GRIDS = new HashMap<>();

    private Long2FloatOpenHashMap cells = new Long2FloatOpenHashMap();
    private final Long2ByteOpenHashMap flowMasks = new Long2ByteOpenHashMap();
    private final Map<UUID, Memo> playerRooms = new HashMap<>();
    private final Map<BlockPos, Map<BlockPos, Integer>> fallback = new HashMap<>();
    private long lastTick = -1;
    private long lastFallback = 0;
    private double pendingSteps = 0;

    public static HeatGrid of(Level level) {
        return GRIDS.computeIfAbsent(level.dimension(), k -> new HeatGrid());
    }

    public static void clearAll() {
        GRIDS.clear();
    }

    // Heaters now come from RoomCache; these stay so older callers compile.
    public void addSource(BlockPos pos) {}

    public void discover(Level level, BlockPos center) {}

    public float get(BlockPos pos) {
        return cells.get(pos.asLong());
    }

    public Long2FloatOpenHashMap cells() {
        return cells;
    }

    /** Cached room around a player; rescanned only after edits, leaving it, or 10 s. */
    public RoomScanner.Room roomAt(UUID player, Level level, BlockPos pos) {
        Memo memo = playerRooms.get(player);
        long now = level.getGameTime();
        if (memo == null || now - memo.time() > 200 || !memo.room().cells().contains(pos)) {
            memo = new Memo(RoomScanner.scan(level, pos), now);
            playerRooms.put(player, memo);
        }
        return memo.room();
    }

    public void onBlockChanged(Level level, BlockPos pos) {
        flowMasks.remove(pos.asLong());
        for (Direction dir : Direction.values()) flowMasks.remove(pos.relative(dir).asLong());
        if (!RoomScanner.isPassable(level, pos)) cells.remove(pos.asLong());
        playerRooms.values().removeIf(memo -> {
            if (memo.room().cells().contains(pos)) return true;
            for (Direction dir : Direction.values()) {
                if (memo.room().cells().contains(pos.relative(dir))) return true;
            }
            return false;
        });
    }

    public void step(Level level) {
        if (!(level instanceof ServerLevel server)) return;
        long now = level.getGameTime();
        if (now == lastTick) return;
        double seconds = lastTick < 0 ? 0 : (now - lastTick) / 20.0;
        lastTick = now;
        pendingSteps = Math.min(16.0, pendingSteps + seconds * STEPS_PER_SECOND * HeatConfig.airSpeed());

        RoomCache cache = RoomCache.get(server);
        if (now - lastFallback >= 20) {
            lastFallback = now;
            updateFallback(level, cache);
        }
        while (pendingSteps >= 1.0) {
            pendingSteps -= 1.0;
            emit(level, cache);
            transport(level);
            applyFallback();
        }
    }

    private int flowMask(Level level, BlockPos pos) {
        long key = pos.asLong();
        if (flowMasks.containsKey(key)) return flowMasks.get(key);
        int mask = 0;
        boolean complete = true;
        for (Direction dir : Direction.values()) {
            if (!level.hasChunkAt(pos.relative(dir))) complete = false;
            else if (RoomScanner.canFlow(level, pos, dir)) mask |= 1 << dir.ordinal();
        }
        if (complete) flowMasks.put(key, (byte) mask);
        return mask;
    }

    private void transport(Level level) {
        Long2FloatOpenHashMap next = new Long2FloatOpenHashMap(cells);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos other = new BlockPos.MutableBlockPos();

        for (Long2FloatMap.Entry e : cells.long2FloatEntrySet()) {
            pos.set(e.getLongKey());
            if (!level.hasChunkAt(pos)) continue;
            float heat = e.getFloatValue();
            int mask = flowMask(level, pos);
            float side = (mask & 1 << Direction.UP.ordinal()) != 0 ? SIDE : SIDE_BLOCKED;
            for (Direction dir : Direction.values()) {
                if ((mask & 1 << dir.ordinal()) == 0) continue;
                other.setWithOffset(pos, dir);
                long key = other.asLong();
                float there = cells.get(key);
                float flow = switch (dir) {
                    case UP -> (heat - there * UP_BIAS) * UP;
                    case DOWN -> (heat - there) * DOWN;
                    default -> (heat - there) * side;
                };
                if (flow <= 0f) continue;
                if (!next.containsKey(key) && (flow < MIN_HEAT || next.size() >= MAX_CELLS)) continue;
                next.addTo(e.getLongKey(), -flow);
                next.addTo(key, flow);
            }
        }

        // cells under open sky cool fast, so warmth drains from the opening inwards
        var it = next.long2FloatEntrySet().fastIterator();
        while (it.hasNext()) {
            Long2FloatMap.Entry e = it.next();
            pos.set(e.getLongKey());
            if (!level.hasChunkAt(pos)) continue; // frozen while unloaded
            float loss = RoomScanner.isSkyExposed(level, pos) ? SKY_LOSS : LOSS;
            float value = e.getFloatValue() * (1f - loss);
            if (value < MIN_HEAT) it.remove();
            else e.setValue(value);
        }
        cells = next;
    }

    private void emit(Level level, RoomCache cache) {
        for (BlockPos heater : cache.heaters.keySet()) {
            if (!level.hasChunkAt(heater)) continue;
            BlockState state = level.getBlockState(heater);
            double power = HeatSourceRegistry.powerOf(state);
            if (power <= 0) continue;
            List<BlockPos> outlets = outlets(level, heater, state);
            for (BlockPos p : outlets) {
                float room = Math.max(0f, 1f - get(p) / SOURCE_MAX);
                cells.addTo(p.asLong(), (float) (GAIN * power / outlets.size()) * room);
            }
        }
    }

    /** Above if possible, else the front, else any open side. */
    private static List<BlockPos> outlets(Level level, BlockPos heater, BlockState state) {
        if (RoomScanner.isPassable(level, heater)) return List.of(heater);
        if (RoomScanner.isPassable(level, heater.above())) return List.of(heater.above());
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            BlockPos front = heater.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            if (RoomScanner.isPassable(level, front)) return List.of(front);
        }
        List<BlockPos> open = new ArrayList<>();
        for (Direction dir : Direction.values()) {
            if (RoomScanner.isPassable(level, heater.relative(dir))) open.add(heater.relative(dir));
        }
        return open;
    }

    /** Heaters whose room leaks also warm a small radius around themselves. */
    private void updateFallback(Level level, RoomCache cache) {
        fallback.clear();
        cache.heaters.forEach((heater, id) -> {
            var room = cache.rooms.get(id);
            if (room == null || room.status == RoomScanner.Status.SEALED || !level.hasChunkAt(heater)) return;
            BlockState state = level.getBlockState(heater);
            if (HeatSourceRegistry.powerOf(state) <= 0) return;

            Map<BlockPos, Integer> distance = new HashMap<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            for (BlockPos p : outlets(level, heater, state)) {
                distance.put(p, 0);
                queue.add(p);
            }
            while (!queue.isEmpty()) {
                BlockPos pos = queue.poll();
                int d = distance.get(pos);
                if (d >= FALLBACK_RADIUS) continue;
                int mask = flowMask(level, pos);
                for (Direction dir : Direction.values()) {
                    BlockPos next = pos.relative(dir);
                    if ((mask & 1 << dir.ordinal()) == 0 || distance.containsKey(next)) continue;
                    distance.put(next, d + 1);
                    queue.add(next);
                }
            }
            fallback.put(heater, distance);
        });
    }

    /** Only raises cold cells; it never lowers stored heat. */
    private void applyFallback() {
        for (Map<BlockPos, Integer> zone : fallback.values()) {
            zone.forEach((pos, d) -> {
                float target = FALLBACK_PEAK * (1f - d / (FALLBACK_RADIUS + 1f));
                float current = get(pos);
                if (current < target) cells.put(pos.asLong(), current + (target - current) * 0.2f);
            });
        }
    }

    public static BlockPos airNear(Level level, BlockPos pos) {
        if (RoomScanner.isPassable(level, pos)) return pos;
        for (Direction dir : Direction.values()) {
            BlockPos p = pos.relative(dir);
            if (RoomScanner.isPassable(level, p)) return p;
        }
        return pos;
    }
}
