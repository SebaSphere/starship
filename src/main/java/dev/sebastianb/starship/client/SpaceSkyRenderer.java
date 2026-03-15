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
    private static boolean initialized = false;

    private static void initStars() {
        if (initialized) return;
        initialized = true;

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

        BufferBuilder.BuiltBuffer built;
        try {
            built = builder.end();
        } catch (Exception e) {
            return;
        }

        starsBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        starsBuffer.bind();
        starsBuffer.upload(built);
        VertexBuffer.unbind();
    }

    @Override
    public void render(WorldRenderContext context) {
        initStars();
        if (starsBuffer == null) return;

        MatrixStack matrices = context.matrixStack();
        matrices.push();

        float time = (float)(System.currentTimeMillis() % 360000L) / 1000.0f;
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(time * 0.5f));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(time * 0.2f));

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        Matrix4f projMat = context.projectionMatrix();
        Matrix4f modelViewMat = matrices.peek().getPositionMatrix();

        starsBuffer.bind();
        starsBuffer.draw(modelViewMat, projMat, RenderSystem.getShader());
        VertexBuffer.unbind();

        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();

        matrices.pop();
    }
}
