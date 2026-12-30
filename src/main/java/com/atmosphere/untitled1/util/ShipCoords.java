package com.atmosphere.untitled1.util;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ShipCoords {
    private static final int FLOOR_SEARCH = 8; // на сколько блоков ниже ищем палубу

    // отдельно для клиента и сервера: в одиночной игре они в разных потоках
    private static final Map<UUID, UUID> LAST_SERVER = new ConcurrentHashMap<>();
    private static final Map<UUID, UUID> LAST_CLIENT = new ConcurrentHashMap<>();

    public static void forget(Player player) {
        LAST_SERVER.remove(player.getUUID());
        LAST_CLIENT.remove(player.getUUID());
    }

    /** Постройка, на которой или внутри которой находится игрок; null = обычный мир. */
    public static SubLevel shipOf(Player player) {
        Level level = player.level();
        Map<UUID, UUID> last = level.isClientSide ? LAST_CLIENT : LAST_SERVER;

        // 1. позиция игрока уже во внутренних координатах; 2. Sable сам отслеживает
        SubLevel ship = Sable.HELPER.getContaining(level, player.blockPosition());
        if (ship == null) ship = Sable.HELPER.getTrackingOrVehicleSubLevel(player);
        // 3. прыжок или зависание: проверяем объёмы построек
        if (ship == null) ship = findAround(level, player.position(), last.get(player.getUUID()));

        if (ship == null) last.remove(player.getUUID());
        else last.put(player.getUUID(), ship.getUniqueId());
        return ship;
    }

    private static SubLevel findAround(Level level, Vec3 world, UUID previous) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return null;
        SubLevel found = null;
        for (SubLevel candidate : container.getAllSubLevels()) {
            if (!isInside(level, candidate, world)) continue;
            if (candidate.getUniqueId().equals(previous)) return candidate;
            if (found == null) found = candidate;
        }
        return found;
    }

    /** Внутри границ постройки и под игроком есть её блок (под кораблём не считается). */
    private static boolean isInside(Level level, SubLevel ship, Vec3 world) {
        Vec3 local = toLocal(ship, world);
        var box = ship.getPlot().getBoundingBox();
        if (local.x < box.minX() - 0.5 || local.x > box.maxX() + 1.5
                || local.z < box.minZ() - 0.5 || local.z > box.maxZ() + 1.5
                || local.y < box.minY() || local.y > box.maxY() + 4) {
            return false;
        }
        BlockPos.MutableBlockPos pos = BlockPos.containing(local).mutable();
        for (int i = 0; i <= FLOOR_SEARCH; i++) {
            if (!level.getBlockState(pos).isAir()) return true;
            pos.move(0, -1, 0);
        }
        return false;
    }

    private static boolean isPlotPosition(Player player) {
        return Sable.HELPER.getContaining(player.level(), player.blockPosition()) != null;
    }

    /** Глаза игрока над настоящим миром: биом и внешняя температура. */
    public static Vec3 worldEye(Player player) {
        SubLevel plot = Sable.HELPER.getContaining(player.level(), player.blockPosition());
        return toWorld(plot, player.getEyePosition());
    }

    /** Глаза игрока внутри постройки: тепло, комната, источники. */
    public static Vec3 localEye(Player player) {
        return isPlotPosition(player) ? player.getEyePosition() : toLocal(shipOf(player), player.getEyePosition());
    }

    public static Vec3 toLocal(SubLevel ship, Vec3 world) {
        if (ship == null) return world;
        Vector3d v = ship.logicalPose().transformPositionInverse(
                new Vector3d(world.x, world.y, world.z), new Vector3d());
        return new Vec3(v.x, v.y, v.z);
    }

    public static Vec3 toWorld(SubLevel ship, Vec3 local) {
        if (ship == null) return local;
        Vector3d v = ship.logicalPose().transformPosition(
                new Vector3d(local.x, local.y, local.z), new Vector3d());
        return new Vec3(v.x, v.y, v.z);
    }
}
