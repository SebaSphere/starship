package dev.sebastianb.starship.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.DimensionRenderingRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import org.joml.Matrix4f;

public class SpaceSkyRenderer implements DimensionRenderingRegistry.SkyRenderer {

    private static VertexBuffer starsBuffer = null;
    private static VertexBuffer skyBoxBuffer = null;
    private static boolean initialized = false;

    private static void init() {
        if (initialized) return;
        initialized = true;

        buildSkyBox();
        buildStars();
    }

    /** A large black cube that covers the entire sky, overpainting the grey clear color. */
    private static void buildSkyBox() {
        // 6 faces * 4 vertices * 16 bytes (POSITION_COLOR: 3 floats + 4 ubytes)
        BufferBuilder builder = new BufferBuilder(6 * 4 * 16);
        builder.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        float s = 200.0f;

        // +X
        builder.vertex( s, -s, -s).color(0f,0f,0f,1f).next();
        builder.vertex( s,  s, -s).color(0f,0f,0f,1f).next();
        builder.vertex( s,  s,  s).color(0f,0f,0f,1f).next();
        builder.vertex( s, -s,  s).color(0f,0f,0f,1f).next();
        // -X
        builder.vertex(-s, -s,  s).color(0f,0f,0f,1f).next();
        builder.vertex(-s,  s,  s).color(0f,0f,0f,1f).next();
        builder.vertex(-s,  s, -s).color(0f,0f,0f,1f).next();
        builder.vertex(-s, -s, -s).color(0f,0f,0f,1f).next();
        // +Y
        builder.vertex(-s,  s, -s).color(0f,0f,0f,1f).next();
        builder.vertex(-s,  s,  s).color(0f,0f,0f,1f).next();
        builder.vertex( s,  s,  s).color(0f,0f,0f,1f).next();
        builder.vertex( s,  s, -s).color(0f,0f,0f,1f).next();
        // -Y
        builder.vertex(-s, -s,  s).color(0f,0f,0f,1f).next();
        builder.vertex(-s, -s, -s).color(0f,0f,0f,1f).next();
        builder.vertex( s, -s, -s).color(0f,0f,0f,1f).next();
        builder.vertex( s, -s,  s).color(0f,0f,0f,1f).next();
        // +Z
        builder.vertex( s, -s,  s).color(0f,0f,0f,1f).next();
        builder.vertex( s,  s,  s).color(0f,0f,0f,1f).next();
        builder.vertex(-s,  s,  s).color(0f,0f,0f,1f).next();
        builder.vertex(-s, -s,  s).color(0f,0f,0f,1f).next();
        // -Z
        builder.vertex(-s, -s, -s).color(0f,0f,0f,1f).next();
        builder.vertex(-s,  s, -s).color(0f,0f,0f,1f).next();
        builder.vertex( s,  s, -s).color(0f,0f,0f,1f).next();
        builder.vertex( s, -s, -s).color(0f,0f,0f,1f).next();

        try {
            skyBoxBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            skyBoxBuffer.bind();
            skyBoxBuffer.upload(builder.end());
            VertexBuffer.unbind();
        } catch (Exception ignored) {}
    }

    private static void buildStars() {
        Random random = Random.create(1337L);
        BufferBuilder builder = new BufferBuilder(7 * 4 * 3000);
        builder.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        for (int i = 0; i < 3000; i++) {
            double x = (random.nextDouble() * 2.0 - 1.0) * 100.0;
            double y = (random.nextDouble() * 2.0 - 1.0) * 100.0;
            double z = (random.nextDouble() * 2.0 - 1.0) * 100.0;

            double dist = Math.sqrt(x * x + y * y + z * z);
            if (dist < 1.0 || dist > 100.0) continue;

            x = (x / dist) * 100.0;
            y = (y / dist) * 100.0;
            z = (z / dist) * 100.0;

            float size = (float) (0.1 + random.nextDouble() * 0.2);
            float brightness = 0.6f + random.nextFloat() * 0.4f;

            float r = brightness * (0.9f + random.nextFloat() * 0.1f);
            float g = brightness * (0.9f + random.nextFloat() * 0.1f);
            float b = brightness;

            double dx = -z;
            double dz = x;
            double dLen = Math.sqrt(dx * dx + dz * dz);
            if (dLen < 0.001) { dx = 1.0; dz = 0.0; dLen = 1.0; }
            dx = (dx / dLen) * size;
            dz = (dz / dLen) * size;
            double ux = 0, uy = size, uz = 0;

            builder.vertex((float)(x-dx-ux),(float)(y-uy),(float)(z-dz-uz)).color(r,g,b,1.0f).next();
            builder.vertex((float)(x-dx+ux),(float)(y+uy),(float)(z-dz+uz)).color(r,g,b,1.0f).next();
            builder.vertex((float)(x+dx+ux),(float)(y+uy),(float)(z+dz+uz)).color(r,g,b,1.0f).next();
            builder.vertex((float)(x+dx-ux),(float)(y-uy),(float)(z+dz-uz)).color(r,g,b,1.0f).next();
        }

        try {
            starsBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            starsBuffer.bind();
            starsBuffer.upload(builder.end());
            VertexBuffer.unbind();
        } catch (Exception ignored) {}
    }

    @Override
    public void render(WorldRenderContext context) {
        init();
        if (starsBuffer == null || skyBoxBuffer == null) return;

        MatrixStack matrices = context.matrixStack();
        Matrix4f projMat = context.projectionMatrix();

        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        // Pass 1: black sky box (no rotation — always surrounds the camera)
        matrices.push();
        skyBoxBuffer.bind();
        skyBoxBuffer.draw(matrices.peek().getPositionMatrix(), projMat, RenderSystem.getShader());
        VertexBuffer.unbind();
        matrices.pop();

        // Pass 2: stars — oriented by ship heading so pitch/yaw affect what you see, plus slow drift
        matrices.push();
        ClientShipManager.ClientShipState localShip = ClientShipManager.INSTANCE.getLocalShip();
        if (localShip != null) {
            float tickDelta = context.tickDelta();
            float shipYaw   = lerpAngle(localShip.prevRenderYaw,   localShip.renderYaw,   tickDelta);
            float shipPitch = lerpAngle(localShip.prevRenderPitch, localShip.renderPitch, tickDelta);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-shipYaw));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-shipPitch));
        }
        float time = (float)(System.currentTimeMillis() % 360000L) / 1000.0f;
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(time * 0.5f));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(time * 0.2f));

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        starsBuffer.bind();
        starsBuffer.draw(matrices.peek().getPositionMatrix(), projMat, RenderSystem.getShader());
        VertexBuffer.unbind();
        RenderSystem.disableBlend();
        matrices.pop();

        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    private static float lerpAngle(float prev, float cur, float t) {
        float diff = cur - prev;
        while (diff >  180f) diff -= 360f;
        while (diff < -180f) diff += 360f;
        return prev + diff * t;
    }
}
