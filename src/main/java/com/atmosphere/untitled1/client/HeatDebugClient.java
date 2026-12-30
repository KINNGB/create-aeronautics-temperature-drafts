package com.atmosphere.untitled1.client;

import com.atmosphere.untitled1.Untitled1;
import com.atmosphere.untitled1.network.HeatCellsPayload;
import com.atmosphere.untitled1.space.RoomScanner;
import com.atmosphere.untitled1.util.ShipCoords;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.*;

@EventBusSubscriber(modid = Untitled1.MODID, value = Dist.CLIENT)
public class HeatDebugClient {
    private static final double VIEW_DISTANCE = 16.0;

    private record Label(Vec3 localPos, double heat) {}

    private static int mode = 0; // 0 выкл, 1 цифры, 2 зона тепла
    private static List<Label> labels = List.of();

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("heatdebug").executes(ctx -> {
            var player = Minecraft.getInstance().player;
            if (player == null) return 0;
            if (!player.isCreative()) {
                player.displayClientMessage(Component.literal("heatdebug: только в креативе"), false);
                return 0;
            }
            mode = (mode + 1) % 3;
            labels = List.of();
            player.displayClientMessage(Component.literal("heatdebug: " + new String[]{"выкл", "цифры", "зона тепла"}[mode]), false);
            return 1;
        }));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        mode = 0;
        labels = List.of();
        HeatCellsPayload.latest = null;
    }

    /** Раз в 4 тика выбирает из присланных сервером клеток то, что нужно показать. */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        HeatCellsPayload data = HeatCellsPayload.latest;
        if (mode == 0 || data == null || player == null || level == null || !player.isCreative()) {
            labels = List.of();
            return;
        }
        if (player.tickCount % 4 != 0) return;

        SubLevel ship = ShipCoords.shipOf(player);
        Vec3 worldEye = ShipCoords.worldEye(player);
        Vec3 eye = ShipCoords.localEye(player);
        Vec3 look = ShipCoords.toLocal(ship, worldEye.add(player.getLookAngle())).subtract(eye).normalize();

        List<Label> result = new ArrayList<>();
        for (int i = 0; i < data.positions().length; i++) {
            Vec3 center = Vec3.atCenterOf(BlockPos.of(data.positions()[i]));
            Vec3 to = center.subtract(eye);
            double distance = to.length();
            // цифры: узкий конус взгляда; зона: всё поле зрения
            if (distance < 1.0 || distance > (mode == 1 ? 10.0 : 16.0)) continue;
            if (to.normalize().dot(look) < (mode == 1 ? 0.93 : 0.5)) continue;
            if (mode == 1 && hidden(level, eye, center)) continue;
            result.add(new Label(center, data.heat()[i]));
        }
        labels = result;
    }

    private static boolean hidden(Level level, Vec3 from, Vec3 to) {
        int steps = (int) Math.ceil(from.distanceTo(to) * 4);
        for (int i = 1; i < steps; i++) {
            if (!RoomScanner.isPassable(level, BlockPos.containing(from.lerp(to, (double) i / steps)))) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mode == 0 || labels.isEmpty() || mc.player == null) return;

        SubLevel ship = ShipCoords.shipOf(mc.player);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        if (mode == 2) {
            var lines = buffers.getBuffer(RenderType.lines());
            for (Label label : labels) {
                Vec3 p = ShipCoords.toWorld(ship, label.localPos()).subtract(camera);
                double half = 0.05 + 0.4 * Mth.clamp(label.heat() / 20.0, 0.0, 1.0); // горячее = крупнее
                int c = color(label.heat());
                LevelRenderer.renderLineBox(pose, lines,
                        p.x - half, p.y - half, p.z - half, p.x + half, p.y + half, p.z + half,
                        (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 0.8f);
            }
            buffers.endBatch(RenderType.lines());
            return;
        }

        for (Label label : labels) {
            Vec3 world = ShipCoords.toWorld(ship, label.localPos());
            String text = String.format("%.1f", label.heat());

            pose.pushPose();
            pose.translate(world.x - camera.x, world.y - camera.y, world.z - camera.z);
            pose.mulPose(event.getCamera().rotation());
            pose.scale(0.02f, -0.02f, 0.02f);
            mc.font.drawInBatch(text, -mc.font.width(text) / 2f, -4, color(label.heat()), false,
                    pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH,
                    0x60000000, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch();
    }

    /** Синий (слабо) -> жёлтый -> красный (20 и выше). */
    private static int color(double heat) {
        float k = (float) Mth.clamp(heat / 20.0, 0.0, 1.0);
        return 0xFF000000 | Mth.hsvToRgb((1.0f - k) * 0.62f, 0.9f, 1.0f);
    }
}
