package com.example.spawnvis;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

/**
 * SpawnVis — F3+F6 включает/выключает подсветку блоков,
 * на которых по упрощённым правилам может заспавниться враждебный моб:
 * - блок снизу твёрдый (isSolidBlock)
 * - сам блок и блок сверху — воздух (нужно 2 клетки высоты)
 * - уровень освещённости в клетке < 8
 *
 * Это упрощение: реальный спавн ещё зависит от sky/block light раздельно,
 * дистанции до игрока, mob cap'а и биома. Для визуализации "куда бы мог влезть моб" — достаточно.
 */
public class SpawnVisClient implements ClientModInitializer {

    public static boolean enabled = false;

    private static boolean prevF6Down = false;
    private static final int RADIUS_HORIZONTAL = 16;
    private static final int RADIUS_VERTICAL = 8;

    @Override
    public void onInitializeClient() {
        // детект комбинации F3+F6 на каждый клиентский тик
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.getWindow() == null) return;
            long handle = client.getWindow().getHandle();

            boolean f3Down = InputUtil.isKeyPressed(handle, GLFW.GLFW_KEY_F3);
            boolean f6Down = InputUtil.isKeyPressed(handle, GLFW.GLFW_KEY_F6);

            // срабатываем по фронту нажатия F6, пока зажат F3 (аналогично F3+N, F3+B и т.д.)
            if (f3Down && f6Down && !prevF6Down) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.sendMessage(
                            Text.literal("[SpawnVis] " + (enabled ? "§aвключено" : "§cвыключено")),
                            true
                    );
                }
            }
            prevF6Down = f6Down;
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(this::render);
    }

    private void render(WorldRenderContext context) {
        if (!enabled) return;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;

        World world = client.world;
        BlockPos playerPos = client.player.getBlockPos();

        MatrixStack matrices = context.matrixStack();
        if (matrices == null) return;

        VertexConsumerProvider.Immediate vcp = client.getBufferBuilders().getEntityVertexConsumers();
        Vec3d camPos = context.camera().getPos();

        matrices.push();
        matrices.translate(-camPos.x, -camPos.y, -camPos.z);

        VertexConsumer vc = vcp.getBuffer(RenderLayer.getLines());

        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int x = -RADIUS_HORIZONTAL; x <= RADIUS_HORIZONTAL; x++) {
            for (int z = -RADIUS_HORIZONTAL; z <= RADIUS_HORIZONTAL; z++) {
                for (int y = -RADIUS_VERTICAL; y <= RADIUS_VERTICAL; y++) {
                    pos.set(playerPos, x, y, z);
                    if (isSpawnable(world, pos)) {
                        drawBoxOutline(matrices, vc, pos);
                    }
                }
            }
        }

        vcp.draw(RenderLayer.getLines());
        matrices.pop();
    }

    private boolean isSpawnable(World world, BlockPos pos) {
        BlockPos below = pos.down();
        BlockPos above = pos.up();

        BlockState belowState = world.getBlockState(below);
        BlockState hereState = world.getBlockState(pos);
        BlockState aboveState = world.getBlockState(above);

        if (!belowState.isSolidBlock(world, below)) return false;
        if (!hereState.isAir()) return false;
        if (!aboveState.isAir()) return false;

        int light = world.getLightLevel(pos);
        return light < 8;
    }

    private void drawBoxOutline(MatrixStack matrices, VertexConsumer vc, BlockPos pos) {
        // рамка на 2 блока в высоту (нижняя клетка + клетка над ней) — это и есть место под моба
        Box box = new Box(
                pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1, pos.getY() + 2, pos.getZ() + 1
        );
        // красная полупрозрачная рамка
        WorldRenderer.drawBox(
                matrices, vc,
                box.minX, box.minY, box.minZ,
                box.maxX, box.maxY, box.maxZ,
                1f, 0.15f, 0.15f, 0.6f
        );
    }
}
