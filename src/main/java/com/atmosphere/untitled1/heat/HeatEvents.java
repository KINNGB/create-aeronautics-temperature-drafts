package com.atmosphere.untitled1.heat;

import com.atmosphere.untitled1.Untitled1;
import com.atmosphere.untitled1.util.ShipCoords;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = Untitled1.MODID)
public class HeatEvents {
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        if (player.tickCount % 20 != 0) return;

        HeatSystem.tick(player);
        HeatSystem.ClimateData data = HeatSystem.dataFor(player);

        String room = data.roomVolume < 0
                ? String.format("открыто (+%.1f)", data.boost)
                : String.format("комната %d бл. (+%.1f)", data.roomVolume, data.boost);
        String comfort = HeatSystem.canSleep(player) ? "можно спать" : "нельзя спать";
        String text = String.format("%.1f°C | %s | Влажн: %.0f%% | Дым: %.0f%% | %s",
                data.temperature, room, data.wetness * 100, data.smoke, comfort);
        if (data.onShip) text = "[постройка] " + text;
        player.displayClientMessage(Component.literal(text), true);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 5 != 0) return;
        HeatGrid grid = HeatGrid.of(level);
        grid.step(level);
        grid.step(level);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HeatSystem.forget(event.getEntity());
        ShipCoords.forget(event.getEntity());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        HeatSystem.clear();
    }
}
