package dev.sebastianb.starship.client;

import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.*;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

import java.util.Map;

public class ShipBlockMeshBuilder {

    public static class ShipMesh implements AutoCloseable {
        public VertexBuffer vertexBuffer;

        @Override
        public void close() {
            if (vertexBuffer != null) {
                vertexBuffer.close();
                vertexBuffer = null;
            }
        }

        public boolean isValid() {
            return vertexBuffer != null;
        }
    }

    public static ShipMesh buildMesh(Map<BlockPos, BlockState> blocks) {
        if (blocks.isEmpty()) return null;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;

        BlockRenderManager blockRenderer = client.getBlockRenderManager();
        FakeBlockRenderView fakeView = new FakeBlockRenderView(blocks);
        Random random = Random.create();

        int estimatedSize = blocks.size() * 1024;
        BufferBuilder bufferBuilder = new BufferBuilder(Math.max(estimatedSize, 65536));
        bufferBuilder.begin(VertexFormat.DrawMode.QUADS,
                            VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);

        MatrixStack matrixStack = new MatrixStack();
        int renderedBlocks = 0;

        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();

            if (state.isAir()) continue;
            if (state.getRenderType() == BlockRenderType.INVISIBLE) continue;

            matrixStack.push();
            matrixStack.translate(pos.getX(), pos.getY(), pos.getZ());

            try {
                if (state.getRenderType() == BlockRenderType.MODEL) {
                    blockRenderer.renderBlock(
                        state, pos, fakeView, matrixStack, bufferBuilder,
                        false,
                        random
                    );
                    renderedBlocks++;
                }
            } catch (Exception e) {
                // Some blocks may fail outside a real world context; skip silently
            }

            matrixStack.pop();
        }

        if (renderedBlocks == 0) {
            return buildFallbackMesh(blocks);
        }

        BufferBuilder.BuiltBuffer builtBuffer;
        try {
            builtBuffer = bufferBuilder.end();
        } catch (IllegalStateException e) {
            return buildFallbackMesh(blocks);
        }

        ShipMesh mesh = new ShipMesh();
        mesh.vertexBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        mesh.vertexBuffer.bind();
        mesh.vertexBuffer.upload(builtBuffer);
        VertexBuffer.unbind();

        return mesh;
    }

    private static ShipMesh buildFallbackMesh(Map<BlockPos, BlockState> blocks) {
        BufferBuilder buf = new BufferBuilder(blocks.size() * 6 * 4 * 32);
        buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);

        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();
            if (state.isAir()) continue;

            float x = pos.getX();
            float y = pos.getY();
            float z = pos.getZ();

            int mapColor = state.getMapColor(null, pos).color;
            float r = ((mapColor >> 16) & 0xFF) / 255.0f;
            float g = ((mapColor >> 8) & 0xFF) / 255.0f;
            float b = (mapColor & 0xFF) / 255.0f;

            int light = FakeLightingProvider.getPackedFullBright();

            // -Y
            buf.vertex(x,   y,   z  ).color(r*0.5f,g*0.5f,b*0.5f,1f).texture(0,0).light(light).normal(0,-1,0).next();
            buf.vertex(x,   y,   z+1).color(r*0.5f,g*0.5f,b*0.5f,1f).texture(0,1).light(light).normal(0,-1,0).next();
            buf.vertex(x+1, y,   z+1).color(r*0.5f,g*0.5f,b*0.5f,1f).texture(1,1).light(light).normal(0,-1,0).next();
            buf.vertex(x+1, y,   z  ).color(r*0.5f,g*0.5f,b*0.5f,1f).texture(1,0).light(light).normal(0,-1,0).next();
            // +Y
            buf.vertex(x,   y+1, z  ).color(r,g,b,1f).texture(0,0).light(light).normal(0,1,0).next();
            buf.vertex(x+1, y+1, z  ).color(r,g,b,1f).texture(1,0).light(light).normal(0,1,0).next();
            buf.vertex(x+1, y+1, z+1).color(r,g,b,1f).texture(1,1).light(light).normal(0,1,0).next();
            buf.vertex(x,   y+1, z+1).color(r,g,b,1f).texture(0,1).light(light).normal(0,1,0).next();
            // -Z
            buf.vertex(x,   y,   z  ).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(0,0).light(light).normal(0,0,-1).next();
            buf.vertex(x+1, y,   z  ).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(1,0).light(light).normal(0,0,-1).next();
            buf.vertex(x+1, y+1, z  ).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(1,1).light(light).normal(0,0,-1).next();
            buf.vertex(x,   y+1, z  ).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(0,1).light(light).normal(0,0,-1).next();
            // +Z
            buf.vertex(x,   y,   z+1).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(0,0).light(light).normal(0,0,1).next();
            buf.vertex(x,   y+1, z+1).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(0,1).light(light).normal(0,0,1).next();
            buf.vertex(x+1, y+1, z+1).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(1,1).light(light).normal(0,0,1).next();
            buf.vertex(x+1, y,   z+1).color(r*0.8f,g*0.8f,b*0.8f,1f).texture(1,0).light(light).normal(0,0,1).next();
            // -X
            buf.vertex(x,   y,   z  ).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(0,0).light(light).normal(-1,0,0).next();
            buf.vertex(x,   y+1, z  ).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(0,1).light(light).normal(-1,0,0).next();
            buf.vertex(x,   y+1, z+1).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(1,1).light(light).normal(-1,0,0).next();
            buf.vertex(x,   y,   z+1).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(1,0).light(light).normal(-1,0,0).next();
            // +X
            buf.vertex(x+1, y,   z  ).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(0,0).light(light).normal(1,0,0).next();
            buf.vertex(x+1, y,   z+1).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(1,0).light(light).normal(1,0,0).next();
            buf.vertex(x+1, y+1, z+1).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(1,1).light(light).normal(1,0,0).next();
            buf.vertex(x+1, y+1, z  ).color(r*0.6f,g*0.6f,b*0.6f,1f).texture(0,1).light(light).normal(1,0,0).next();
        }

        BufferBuilder.BuiltBuffer built;
        try {
            built = buf.end();
        } catch (IllegalStateException e) {
            return null;
        }

        ShipMesh mesh = new ShipMesh();
        mesh.vertexBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        mesh.vertexBuffer.bind();
        mesh.vertexBuffer.upload(built);
        VertexBuffer.unbind();
        return mesh;
    }
}
