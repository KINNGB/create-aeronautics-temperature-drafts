package com.atmosphere.untitled1.network;

import com.atmosphere.untitled1.Untitled1;
import com.atmosphere.untitled1.heat.HeatGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;

/** Тёплые клетки вокруг игрока в креативе. */
public record HeatCellsPayload(long[] positions, float[] heat) implements CustomPacketPayload {
    private static final int LIMIT = 4000;

    public static volatile HeatCellsPayload latest;

    public static final Type<HeatCellsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Untitled1.MODID, "heat_cells"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HeatCellsPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeLongArray(payload.positions);
                for (float h : payload.heat) buf.writeFloat(h);
            },
            buf -> {
                long[] positions = buf.readLongArray();
                float[] heat = new float[positions.length];
                for (int i = 0; i < heat.length; i++) heat[i] = buf.readFloat();
                return new HeatCellsPayload(positions, heat);
            });

    public static HeatCellsPayload around(HeatGrid grid, BlockPos center) {
        long[] positions = new long[LIMIT];
        float[] heat = new float[LIMIT];
        int n = 0;
        for (var e : grid.cells().long2FloatEntrySet()) {
            if (n == LIMIT) break;
            if (e.getFloatValue() < 0.5f || BlockPos.of(e.getLongKey()).distSqr(center) > 256) continue;
            positions[n] = e.getLongKey();
            heat[n++] = e.getFloatValue();
        }
        return new HeatCellsPayload(Arrays.copyOf(positions, n), Arrays.copyOf(heat, n));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
