package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.space.RoomScanner;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * Зоны вокруг источников. Раз в секунду считается цель для каждой клетки,
 * а текущая температура плавно движется к цели.
 */
public class HeatGrid {
    private record Zone(boolean outdoor, Map<BlockPos, Integer> distances, int leaks) {}

    private static final Map<ResourceKey<Level>, HeatGrid> GRIDS = new HashMap<>();

    private final Long2FloatOpenHashMap cells = new Long2FloatOpenHashMap(); // текущее тепло
    private final Long2FloatOpenHashMap targets = new Long2FloatOpenHashMap();
    private final Set<Long> sealed = new HashSet<>();                        // клетки закрытых зон
    private final Set<BlockPos> sources = new HashSet<>();
    private long lastStep = -1;
    private long lastScan = -1;

    public static HeatGrid of(Level level) {
        return GRIDS.computeIfAbsent(level.dimension(), k -> new HeatGrid());
    }

    public static void clearAll() {
        GRIDS.clear();
    }

    public void discover(Level level, BlockPos center) {
        for (HeatSource s : HeatField.collect(level, center, 16)) sources.add(s.pos());
    }

    public float get(BlockPos pos) {
        return cells.get(pos.asLong());
    }

    public Long2FloatOpenHashMap cells() {
        return cells;
    }

    public void step(Level level) {
        long now = level.getGameTime();
        if (now == lastStep) return;
        double dt = lastStep < 0 ? 0.25 : (now - lastStep) / 20.0;
        lastStep = now;

        if (lastScan < 0 || now - lastScan >= 20) { // пересчёт целей раз в секунду
            lastScan = now;
            recalculate(level);
        }

        LongSetBuilder keys = new LongSetBuilder(cells, targets);
        for (long key : keys.all) {
            float current = cells.get(key);
            float target = targets.get(key);
            double rate = target > current ? HeatBalance.HEAT_RATE
                    : sealed.contains(key) ? HeatBalance.COOL_RATE : HeatBalance.LEAK_RATE;
            float value = (float) (target + (current - target) * Math.exp(-rate * dt));
            boolean wall = level.hasChunkAt(BlockPos.of(key)) && !RoomScanner.isPassable(level, BlockPos.of(key));
            if (wall || (value < 0.05f && target <= 0f)) cells.remove(key);
            else cells.put(key, value);
        }
    }

    /** Объединение ключей двух карт. */
    private static final class LongSetBuilder {
        final Set<Long> all = new HashSet<>();

        LongSetBuilder(Long2FloatOpenHashMap a, Long2FloatOpenHashMap b) {
            all.addAll(a.keySet());
            all.addAll(b.keySet());
        }
    }

    private void recalculate(Level level) {
        Map<Long, List<Double>> parts = new HashMap<>();
        sealed.clear();

        Iterator<BlockPos> it = sources.iterator();
        while (it.hasNext()) {
            BlockPos source = it.next();
            if (!level.hasChunkAt(source)) continue;
            double power = HeatSourceRegistry.powerOf(level.getBlockState(source));
            Zone zone = scan(level, source);
            boolean stillWarm = false;

            for (var e : zone.distances().entrySet()) {
                long key = e.getKey().asLong();
                if (!zone.outdoor()) sealed.add(key);
                if (cells.get(key) > 0.1f) stillWarm = true;
                if (power > 0) {
                    double value = target(zone, e.getValue(), power / 10.0); // печка = 1.0
                    parts.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
                }
            }
            if (power <= 0 && !stillWarm) it.remove(); // потухла и всё остыло
        }

        targets.clear();
        parts.forEach((key, list) -> targets.put((long) key, (float) HeatField.combine(list)));
    }

    private static double target(Zone zone, int distance, double strength) {
        if (zone.outdoor()) {
            double f = Math.max(0.0, 1.0 - (double) distance / (HeatBalance.OUTDOOR_RADIUS + 1));
            return HeatBalance.OUTDOOR_PEAK * strength * f * f;
        }
        int volume = zone.distances().size();
        double base = HeatBalance.ROOM_PEAK * HeatBalance.ROOM_HALF_VOLUME
                / (HeatBalance.ROOM_HALF_VOLUME + volume);
        // чем больше помещение, тем сильнее падение с расстоянием
        double drop = 0.15 + 0.6 * volume / HeatBalance.MAX_VOLUME;
        double falloff = 1.0 - drop * Math.min(1.0, distance / 12.0);
        double near = HeatBalance.NEAR_BONUS * Math.max(0.0, 1.0 - distance / 3.0);
        return (base * falloff + near) * strength / (1.0 + zone.leaks() * HeatBalance.LEAK_PER_BLOCK);
    }

    /** Поиск в ширину: расстояние считается по пути в обход стен. */
    private static Zone scan(Level level, BlockPos source) {
        Map<BlockPos, Integer> distances = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (Direction dir : Direction.values()) {
            BlockPos next = source.relative(dir);
            if (level.hasChunkAt(next) && RoomScanner.isPassable(level, next)) {
                distances.put(next, 0);
                queue.add(next);
            }
        }
        if (level.hasChunkAt(source) && RoomScanner.isPassable(level, source)) {
            distances.put(source, 0);
            queue.add(source);
        }

        int leaks = 0;
        boolean outdoor = false;
        search:
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && state.is(HeatBlocks.LEAKING)) leaks++;
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (distances.containsKey(next)) continue;
                if (!level.hasChunkAt(next)) { outdoor = true; break search; }
                if (!RoomScanner.isPassable(level, next)) continue;
                distances.put(next, distances.get(pos) + 1);
                if (distances.size() > HeatBalance.MAX_VOLUME) { outdoor = true; break search; }
                queue.add(next);
            }
        }
        if (outdoor) distances.values().removeIf(d -> d > HeatBalance.OUTDOOR_RADIUS);
        return new Zone(outdoor, distances, leaks);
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
