package dev.sebastianb.starship.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.Collection;

public class ShipWorldRenderer {

    public static void renderRemoteShips(MatrixStack matrices, Matrix4f projectionMatrix,
                                          float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;

        ClientShipManager manager = ClientShipManager.INSTANCE;
        manager.detectLocalShip(client);

        ClientShipManager.ClientShipState localShip = manager.getLocalShip();
        if (localShip == null) return;

        Collection<ClientShipManager.ClientShipState> remoteShips = manager.getRemoteShips();
        if (remoteShips.isEmpty()) return;

        for (ClientShipManager.ClientShipState ship : remoteShips) {
            if (ship.blocksDirty && !ship.blocks.isEmpty()) {
                if (ship.mesh != null) ship.mesh.close();
                ship.mesh = ShipBlockMeshBuilder.buildMesh(ship.blocks);
                ship.blocksDirty = false;
            }
        }

        Camera camera = client.gameRenderer.getCamera();
        Vec3d cameraPos = camera.getPos();
        Vec3d localSpacePos = lerp(localShip.prevSpacePos, localShip.spacePos, tickDelta);

        GL11.glEnable(GL11.GL_STENCIL_TEST);

        int stencilIndex = 1;
        for (ClientShipManager.ClientShipState remoteShip : remoteShips) {
            if (remoteShip.mesh == null || remoteShip.mesh.vertexBuffer == null) continue;

            Vec3d remoteSpacePos = lerp(remoteShip.prevSpacePos, remoteShip.spacePos, tickDelta);
            Vec3d offset = remoteSpacePos.subtract(localSpacePos);

            double renderScale = 16.0;
            Vec3d renderOffset = offset.multiply(renderScale);

            double rx = renderOffset.x - cameraPos.x + localShip.anchor.getX();
            double ry = renderOffset.y - cameraPos.y + localShip.anchor.getY();
            double rz = renderOffset.z - cameraPos.z + localShip.anchor.getZ();

            float remoteYaw = lerpAngle(remoteShip.prevSpaceYaw, remoteShip.spaceYaw, tickDelta);
            float remotePitch = lerpAngle(remoteShip.prevSpacePitch, remoteShip.spacePitch, tickDelta);
            float localYaw = lerpAngle(localShip.prevSpaceYaw, localShip.spaceYaw, tickDelta);
            float relativeYaw = remoteYaw - localYaw;

            GL11.glStencilMask(0xFF);
            GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
            GL11.glStencilFunc(GL11.GL_ALWAYS, stencilIndex, 0xFF);
            GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
            GL11.glColorMask(false, false, false, false);
            GL11.glDepthMask(false);

            renderStencilBox(matrices, projectionMatrix, rx, ry, rz,
                             remoteShip, relativeYaw, remotePitch);

            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);

            GL11.glStencilFunc(GL11.GL_EQUAL, stencilIndex, 0xFF);
            GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
            GL11.glStencilMask(0x00);

            renderShipMesh(matrices, projectionMatrix, remoteShip,
                           rx, ry, rz, relativeYaw, remotePitch, tickDelta);

            stencilIndex++;
        }

        GL11.glStencilMask(0xFF);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
    }

    private static void renderStencilBox(MatrixStack matrices, Matrix4f projectionMatrix,
                                          double rx, double ry, double rz,
                                          ClientShipManager.ClientShipState ship,
                                          float yawDeg, float pitchDeg) {
        matrices.push();
        matrices.translate(rx, ry, rz);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yawDeg));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchDeg));

        float hx, hy, hz;
        if (ship.blockBounds != null) {
            hx = (ship.blockBounds.getMaxX() - ship.blockBounds.getMinX() + 1) / 2.0f + 1.0f;
            hy = (ship.blockBounds.getMaxY() - ship.blockBounds.getMinY() + 1) / 2.0f + 1.0f;
            hz = (ship.blockBounds.getMaxZ() - ship.blockBounds.getMinZ() + 1) / 2.0f + 1.0f;
        } else {
            hx = 8f; hy = 4f; hz = 8f;
        }

        RenderSystem.setShader(GameRenderer::getPositionProgram);

        Matrix4f modelView = matrices.peek().getPositionMatrix();
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);

        buf.vertex(modelView, -hx, -hy, -hz).next();
        buf.vertex(modelView, -hx, -hy,  hz).next();
        buf.vertex(modelView,  hx, -hy,  hz).next();
        buf.vertex(modelView,  hx, -hy, -hz).next();

        buf.vertex(modelView, -hx,  hy, -hz).next();
        buf.vertex(modelView,  hx,  hy, -hz).next();
        buf.vertex(modelView,  hx,  hy,  hz).next();
        buf.vertex(modelView, -hx,  hy,  hz).next();

        buf.vertex(modelView, -hx, -hy, -hz).next();
        buf.vertex(modelView,  hx, -hy, -hz).next();
        buf.vertex(modelView,  hx,  hy, -hz).next();
        buf.vertex(modelView, -hx,  hy, -hz).next();

        buf.vertex(modelView, -hx, -hy,  hz).next();
        buf.vertex(modelView, -hx,  hy,  hz).next();
        buf.vertex(modelView,  hx,  hy,  hz).next();
        buf.vertex(modelView,  hx, -hy,  hz).next();

        buf.vertex(modelView, -hx, -hy, -hz).next();
        buf.vertex(modelView, -hx,  hy, -hz).next();
        buf.vertex(modelView, -hx,  hy,  hz).next();
        buf.vertex(modelView, -hx, -hy,  hz).next();

        buf.vertex(modelView,  hx, -hy, -hz).next();
        buf.vertex(modelView,  hx, -hy,  hz).next();
        buf.vertex(modelView,  hx,  hy,  hz).next();
        buf.vertex(modelView,  hx,  hy, -hz).next();

        Tessellator.getInstance().draw();

        matrices.pop();
    }

    private static void renderShipMesh(MatrixStack matrices, Matrix4f projectionMatrix,
                                        ClientShipManager.ClientShipState ship,
                                        double rx, double ry, double rz,
                                        float yawDeg, float pitchDeg, float tickDelta) {
        matrices.push();
        matrices.translate(rx, ry, rz);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yawDeg));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchDeg));

        RenderSystem.setShaderTexture(0, net.minecraft.client.texture.SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        RenderSystem.setShader(GameRenderer::getPositionColorTexLightmapProgram);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        double dist = Math.sqrt(rx * rx + ry * ry + rz * rz);
        float alpha = 1.0f;
        if (dist > 300.0) {
            alpha = (float) Math.max(0.0, 1.0 - (dist - 300.0) / 200.0);
        }

        if (alpha <= 0.01f) {
            matrices.pop();
            return;
        }

        if (alpha < 1.0f) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, alpha);
        }

        Matrix4f modelViewMatrix = matrices.peek().getPositionMatrix();

        ship.mesh.vertexBuffer.bind();
        ship.mesh.vertexBuffer.draw(modelViewMatrix, projectionMatrix, RenderSystem.getShader());
        net.minecraft.client.gl.VertexBuffer.unbind();

        if (alpha < 1.0f) {
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        }

        RenderSystem.disableCull();
        matrices.pop();
    }

    private static Vec3d lerp(Vec3d prev, Vec3d current, float delta) {
        return new Vec3d(
            prev.x + (current.x - prev.x) * delta,
            prev.y + (current.y - prev.y) * delta,
            prev.z + (current.z - prev.z) * delta
        );
    }

    private static float lerpAngle(float prev, float current, float delta) {
        float diff = current - prev;
        while (diff > 180f) diff -= 360f;
        while (diff < -180f) diff += 360f;
        return prev + diff * delta;
    }
}
