package com.atmosphere.untitled1.network;

import com.atmosphere.untitled1.Untitled1;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = Untitled1.MODID, bus = EventBusSubscriber.Bus.MOD)
public class ModNetwork {
    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(HeatCellsPayload.TYPE, HeatCellsPayload.CODEC,
                (payload, context) -> HeatCellsPayload.latest = payload);
    }
}
