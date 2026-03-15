package dev.sebastianb.starship.client;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.Vec3d;

import java.util.Collection;

public class ShipHudRenderer implements HudRenderCallback {

    public static final ShipHudRenderer INSTANCE = new ShipHudRenderer();

    @Override
    public void onHudRender(DrawContext drawContext, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;

        String namespace = client.world.getRegistryKey().getValue().getNamespace();
        if (!"starship".equals(namespace)) return;

        ClientShipManager manager = ClientShipManager.INSTANCE;
        ClientShipManager.ClientShipState localShip = manager.getLocalShip();
        if (localShip == null) return;

        TextRenderer textRenderer = client.textRenderer;
        int screenWidth = client.getWindow().getScaledWidth();
        int screenHeight = client.getWindow().getScaledHeight();

        int x = 10;
        int y = 10;
        int lineHeight = 12;
        int bgColor = 0x88000000;

        String title = "§b[STARSHIP] §f" + localShip.name;
        drawContext.fill(x - 2, y - 2, x + 200, y + lineHeight * 6 + 4, bgColor);
        drawContext.drawText(textRenderer, title, x, y, 0xFFFFFF, true);
        y += lineHeight;

        Vec3d pos = localShip.spacePos;
        String posStr = String.format("§7Pos: §f%.1f, %.1f, %.1f", pos.x, pos.y, pos.z);
        drawContext.drawText(textRenderer, posStr, x, y, 0xFFFFFF, true);
        y += lineHeight;

        String headStr = String.format("§7Yaw: §f%.1f° §7Pitch: §f%.1f°",
            localShip.spaceYaw, localShip.spacePitch);
        drawContext.drawText(textRenderer, headStr, x, y, 0xFFFFFF, true);
        y += lineHeight;

        Vec3d vel = localShip.renderPos.subtract(localShip.prevRenderPos);
        double speed = vel.length() * 20.0;
        String speedStr = String.format("§7Speed: §f%.2f u/s", speed);
        drawContext.drawText(textRenderer, speedStr, x, y, 0xFFFFFF, true);
        y += lineHeight;

        Collection<ClientShipManager.ClientShipState> remoteShips = manager.getRemoteShips();
        String nearbyStr = "§7Contacts: §f" + remoteShips.size();
        drawContext.drawText(textRenderer, nearbyStr, x, y, 0xFFFFFF, true);
        y += lineHeight;

        for (ClientShipManager.ClientShipState remote : remoteShips) {
            double dist = localShip.spacePos.distanceTo(remote.spacePos);
            String contactColor = dist < 50 ? "§c" : (dist < 200 ? "§e" : "§a");
            String contactStr = String.format("  %s%s §7(%.0fu)", contactColor, remote.name, dist);
            drawContext.drawText(textRenderer, contactStr, x, y, 0xFFFFFF, true);
            y += lineHeight;
        }

        int hintY = screenHeight - 30;
        String hint = "§8[↑↓] Throttle  [←→] Yaw  [R/F] Pitch";
        drawContext.drawText(textRenderer, hint, 10, hintY, 0xAAAAAA, true);

        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        drawContext.fill(cx - 1, cy - 8, cx + 1, cy - 3, 0xAA00FFFF);
        drawContext.fill(cx - 1, cy + 3, cx + 1, cy + 8, 0xAA00FFFF);
        drawContext.fill(cx - 8, cy - 1, cx - 3, cy + 1, 0xAA00FFFF);
        drawContext.fill(cx + 3, cy - 1, cx + 8, cy + 1, 0xAA00FFFF);
    }
}
