package com.atmosphere.untitled1.network;

import com.atmosphere.untitled1.Untitled1;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RoomSyncPayload(boolean sealed, BlockPos anchor, double heat, double fill, double scale)
        implements CustomPacketPayload {

    /** Последнее, что прислал сервер (читается только на клиенте). */
    public static volatile RoomSyncPayload latest;

    public static final Type<RoomSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Untitled1.MODID, "room_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RoomSyncPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, RoomSyncPayload::sealed,
            BlockPos.STREAM_CODEC, RoomSyncPayload::anchor,
            ByteBufCodecs.DOUBLE, RoomSyncPayload::heat,
            ByteBufCodecs.DOUBLE, RoomSyncPayload::fill,
            ByteBufCodecs.DOUBLE, RoomSyncPayload::scale,
            RoomSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
