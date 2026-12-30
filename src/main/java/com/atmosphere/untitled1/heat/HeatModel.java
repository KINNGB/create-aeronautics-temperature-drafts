package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.space.RoomScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Все формулы прибавки тепла: общие для сервера и /heatdebug. */
public class HeatModel {
    private static final double MAX_BOOST = 22.0;
    private static final double BLOCKS_PER_POWER = 8.0; // сколько блоков "полноценно" тянет 1 единица силы

    /** До какой прибавки прогреется комната. Без обрыва: чем больше объём, тем слабее. */
    public static double roomGoal(double power, int volume) {
        if (power <= 0) return 0.0;
        double strength = MAX_BOOST * power / (power + 6.0);
        return strength * Math.min(1.0, Math.sqrt(power * BLOCKS_PER_POWER / volume));
    }

    /** Воздух одинаков по всей комнате; отличается только высота и жар вплотную. */
    public static double sealedBoost(RoomScanner.Room room, double heat, double fill, int y, double radiant) {
        double height = room.maxY() == room.minY() ? 1.0
                : Mth.clamp((double) (y - room.minY()) / (room.maxY() - room.minY()), 0.0, 1.0);
        double layer = 0.2 + 0.8 * Mth.clamp(fill * 2.0 - (1.0 - height), 0.0, 1.0);
        return heat * layer * (0.85 + 0.15 * height) + Math.min(3.0, radiant * 0.2);
    }

    public static double openBoost(double radiant) {
        return Math.min(15.0, radiant * 0.8);
    }

    /** Чем жарче вокруг, тем меньше добавляет огонь. */
    public static double hotScale(double base) {
        return 1.0 - Mth.clamp((base - 20.0) / 30.0, 0.0, 0.8);
    }

    public static BlockPos airNear(Level level, BlockPos pos) {
        if (RoomScanner.isPassable(level, pos)) return pos;
        for (BlockPos p : new BlockPos[]{pos.above(), pos.below(), pos.north(), pos.south(), pos.east(), pos.west()}) {
            if (RoomScanner.isPassable(level, p)) return p;
        }
        return pos;
    }
}
