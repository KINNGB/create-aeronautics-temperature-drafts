package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.network.HeatCellsPayload;
import com.atmosphere.untitled1.space.RoomScanner;
import com.atmosphere.untitled1.util.ShipCoords;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/** Вызывается раз в секунду (20 тиков). */
public class HeatSystem {
    private static final double SMOKE_FACTOR = 3.4;
    private static final double BODY_HEAT_RATE = 0.10;
    private static final double BODY_COOL_RATE = 0.05;
    private static final double MAX_STEP = 1.0;
    public static final double SMOKE_DANGER = 60.0;     // с этого уровня дым наносит урон

    public static class ClimateData {
        public double temperature = Double.NaN;
        public double wetness = 0.0;
        public double smoke = 0.0;
        public boolean onShip = false;
        public int roomVolume = -1;  // -1 = открытое пространство
        public double boost = 0.0;     // прибавка от огня там, где стоит игрок
    }

    private static class SmokeState {
        ResourceKey<Level> dimension;
        BlockPos anchor;
        double smoke;
        long lastTick;
    }

    private static final Map<UUID, ClimateData> DATA = new HashMap<>();
    private static final List<SmokeState> SMOKE = new ArrayList<>();

    public static ClimateData dataFor(Player player) {
        return DATA.computeIfAbsent(player.getUUID(), id -> new ClimateData());
    }

    public static void forget(Player player) {
        DATA.remove(player.getUUID());
    }

    public static void clear() {
        DATA.clear();
        SMOKE.clear();
        HeatGrid.clearAll();
    }

    public static void tick(Player player) {
        ClimateData data = dataFor(player);
        Level level = player.level();
        SubLevel ship = ShipCoords.shipOf(player);

        data.onShip = ship != null;
        BlockPos worldPos = BlockPos.containing(ShipCoords.worldEye(player)); // климат улицы
        Vec3 eye = ShipCoords.localEye(player); // тепло внутри постройки
        BlockPos pos = HeatGrid.airNear(level, BlockPos.containing(eye));

        boolean exposed = level.canSeeSky(worldPos) && (ship == null || level.canSeeSky(pos));
        boolean rainedOn = exposed && level.isRainingAt(worldPos);

        // равнина ~17, саванна ~30, снежная тундра ~8
        double base = 8.0 + level.getBiome(worldPos).value().getBaseTemperature() * 11.0;
        if (rainedOn) base -= 4.0;
        if (!level.isDay()) base -= 3.0;

        HeatGrid grid = HeatGrid.of(level);
        grid.discover(level, pos);
        double radiant = HeatField.radiant(level, HeatField.collect(level, pos, HeatField.RADIUS),
                Vec3.atCenterOf(pos));
        // под крышей главное тепло воздуха, на улице прямой жар огня
        double boost = grid.get(pos) + (exposed ? Math.min(15.0, radiant * 0.8) : Math.min(3.0, radiant * 0.2));
        boost *= 1.0 - Mth.clamp((base - 20.0) / 30.0, 0.0, 0.8);
        data.boost = boost;

        // комната нужна только для дыма
        RoomScanner.Room room = grid.roomAt(player.getUUID(), level, pos);
        data.roomVolume = room.sealed() ? room.volume() : -1;
        data.smoke = room.sealed() ? updateSmoke(level, room) : 0.0;

        if (player instanceof ServerPlayer serverPlayer && player.isCreative()) {
            PacketDistributor.sendToPlayer(serverPlayer, HeatCellsPayload.around(grid, pos));
        }
        double target = base + boost;

        if (player.isInWater()) {
            data.wetness = Math.min(1.0, data.wetness + 0.2);
        } else if (rainedOn) {
            data.wetness = Math.min(1.0, data.wetness + 0.05);
        } else {
            data.wetness = Math.max(0.0, data.wetness - 0.03);
        }
        target -= data.wetness * 5.0;

        if (Double.isNaN(data.temperature)) {
            data.temperature = target;
        } else {
            double diff = target - data.temperature;
            double step = diff * (diff > 0 ? BODY_HEAT_RATE : BODY_COOL_RATE);
            data.temperature += Mth.clamp(step, -MAX_STEP, MAX_STEP);
        }

        if (data.smoke >= SMOKE_DANGER) {
            player.hurt(level.damageSources().drown(), 1.0f); // в креативе урона нет
        }
    }

    private static double updateSmoke(Level level, RoomScanner.Room room) {
        long now = level.getGameTime();
        // комнату узнаём по старой клетке внутри неё, поэтому достройка дым не сбрасывает
        SmokeState state = SMOKE.stream()
                .filter(s -> s.dimension == level.dimension() && room.cells().contains(s.anchor))
                .findFirst().orElse(null);
        if (state == null) {
            state = new SmokeState();
            state.dimension = level.dimension();
            state.anchor = room.anchor();
            state.lastTick = now;
            SMOKE.add(state);
        }
        double seconds = (now - state.lastTick) / 20.0;
        state.lastTick = now;

        double smokePower = unventedSmoke(level, room);
        if (smokePower > 0) {
            state.smoke += seconds * Math.min(4.0, smokePower * SMOKE_FACTOR / Math.max(room.volume(), 30));
        } else {
            state.smoke -= seconds * 3.0;
        }
        state.smoke = Mth.clamp(state.smoke, 0.0, 100.0);
        return state.smoke;
    }

    /** Суммарная сила источников, которым не хватило вентиляции. */
    private static double unventedSmoke(Level level, RoomScanner.Room room) {
        Set<BlockPos> free = new HashSet<>(room.vents());
        List<HeatSource> others = new ArrayList<>();
        double unvented = 0.0;
        for (HeatSource s : room.sources()) {
            if (!s.smoky()) continue;
            if (level.getBlockState(s.pos()).getBlock() instanceof CampfireBlock) {
                BlockPos vent = free.stream()
                        .filter(v -> v.getX() == s.pos().getX() && v.getZ() == s.pos().getZ()
                                && v.getY() > s.pos().getY())
                        .findFirst().orElse(null);
                if (vent == null) unvented += s.power();
                else free.remove(vent);
            } else {
                others.add(s);
            }
        }
        for (int i = free.size(); i < others.size(); i++) {
            unvented += others.get(i).power();
        }
        return unvented;
    }

    public static boolean canSleep(Player player) {
        ClimateData data = dataFor(player);
        return data.temperature >= 5.0 && data.smoke < SMOKE_DANGER;
    }
}
