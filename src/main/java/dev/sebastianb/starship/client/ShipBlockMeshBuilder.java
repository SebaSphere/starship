package dev.sebastianb.starship.client;

import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.*;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

import java.util.Map;

public class ShipBlockMeshBuilder {

    public static class ShipMesh implements AutoCloseable {
        /** Full block mesh: POSITION_COLOR_TEXTURE_LIGHT_NORMAL, drawn with the block atlas shader. */
        public VertexBuffer vertexBuffer;
        /** AABB hull mesh: POSITION_COLOR, used for stencil stamp and depth prepass. */
        public VertexBuffer hullBuffer;

        @Override
        public void close() {
            if (vertexBuffer != null) { vertexBuffer.close(); vertexBuffer = null; }
            if (hullBuffer != null)   { hullBuffer.close();   hullBuffer = null;   }
        }

        public boolean isValid() {
            return vertexBuffer != null;
        }
    }

    // -------------------------------------------------------------------------
    // Block mesh
    // -------------------------------------------------------------------------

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
                    blockRenderer.renderBlock(state, pos, fakeView, matrixStack, bufferBuilder,
                                             true, random);
                    renderedBlocks++;
                }
            } catch (Exception e) {
                // Some blocks may fail outside a real world context; skip silently.
            }

            matrixStack.pop();
        }

        if (renderedBlocks == 0) return buildFallbackMesh(blocks);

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

    // -------------------------------------------------------------------------
    // Hull mesh  — 6 AABB faces in POSITION_COLOR for stencil operations
    // -------------------------------------------------------------------------

    /**
     * Builds a simple axis-aligned box covering the ship's block bounds.
     * Coordinates are in the same local space as the block mesh (relative to anchor).
     */
    public static VertexBuffer buildHullMesh(BlockBox bounds, BlockPos anchor) {
        float x0 = bounds.getMinX() - anchor.getX();
        float y0 = bounds.getMinY() - anchor.getY();
        float z0 = bounds.getMinZ() - anchor.getZ();
        // +1 because a block at max occupies [max, max+1]
        float x1 = bounds.getMaxX() - anchor.getX() + 1f;
        float y1 = bounds.getMaxY() - anchor.getY() + 1f;
        float z1 = bounds.getMaxZ() - anchor.getZ() + 1f;

        // 6 faces × 4 vertices, each vertex = 3 floats pos + 4 bytes color ≈ 28 bytes
        BufferBuilder buf = new BufferBuilder(6 * 4 * 32);
        buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        // +Y (top)
        buf.vertex(x0, y1, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y1, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y1, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y1, z1).color(1f,1f,1f,1f).next();

        // -Y (bottom)
        buf.vertex(x0, y0, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y0, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y0, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y0, z0).color(1f,1f,1f,1f).next();

        // +Z (south)
        buf.vertex(x0, y0, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y1, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y1, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y0, z1).color(1f,1f,1f,1f).next();

        // -Z (north)
        buf.vertex(x1, y0, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y1, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y1, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y0, z0).color(1f,1f,1f,1f).next();

        // +X (east)
        buf.vertex(x1, y0, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y1, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y1, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x1, y0, z0).color(1f,1f,1f,1f).next();

        // -X (west)
        buf.vertex(x0, y0, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y1, z0).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y1, z1).color(1f,1f,1f,1f).next();
        buf.vertex(x0, y0, z1).color(1f,1f,1f,1f).next();

        BufferBuilder.BuiltBuffer built;
        try {
            built = buf.end();
        } catch (IllegalStateException e) {
            return null;
        }

        VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind();
        vbo.upload(built);
        VertexBuffer.unbind();
        return vbo;
    }

    // -------------------------------------------------------------------------
    // Fallback block mesh (map-color cubes)
    // -------------------------------------------------------------------------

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
            float g = ((mapColor >> 8)  & 0xFF) / 255.0f;
            float b = (mapColor         & 0xFF) / 255.0f;
            int light = FakeLightingProvider.getPackedFullBright();

            // Only emit a face if the neighbor in that direction is absent (air/outside ship).
            if (isExposed(blocks, pos, Direction.DOWN)) {
                buf.vertex(x,  y,  z  ).color(r*.5f,g*.5f,b*.5f,1f).texture(0,0).light(light).normal(0,-1,0).next();
                buf.vertex(x,  y,  z+1).color(r*.5f,g*.5f,b*.5f,1f).texture(0,1).light(light).normal(0,-1,0).next();
                buf.vertex(x+1,y,  z+1).color(r*.5f,g*.5f,b*.5f,1f).texture(1,1).light(light).normal(0,-1,0).next();
                buf.vertex(x+1,y,  z  ).color(r*.5f,g*.5f,b*.5f,1f).texture(1,0).light(light).normal(0,-1,0).next();
            }
            if (isExposed(blocks, pos, Direction.UP)) {
                buf.vertex(x,  y+1,z  ).color(r,g,b,1f).texture(0,0).light(light).normal(0,1,0).next();
                buf.vertex(x+1,y+1,z  ).color(r,g,b,1f).texture(1,0).light(light).normal(0,1,0).next();
                buf.vertex(x+1,y+1,z+1).color(r,g,b,1f).texture(1,1).light(light).normal(0,1,0).next();
                buf.vertex(x,  y+1,z+1).color(r,g,b,1f).texture(0,1).light(light).normal(0,1,0).next();
            }
            if (isExposed(blocks, pos, Direction.NORTH)) {
                buf.vertex(x,  y,  z  ).color(r*.8f,g*.8f,b*.8f,1f).texture(0,0).light(light).normal(0,0,-1).next();
                buf.vertex(x+1,y,  z  ).color(r*.8f,g*.8f,b*.8f,1f).texture(1,0).light(light).normal(0,0,-1).next();
                buf.vertex(x+1,y+1,z  ).color(r*.8f,g*.8f,b*.8f,1f).texture(1,1).light(light).normal(0,0,-1).next();
                buf.vertex(x,  y+1,z  ).color(r*.8f,g*.8f,b*.8f,1f).texture(0,1).light(light).normal(0,0,-1).next();
            }
            if (isExposed(blocks, pos, Direction.SOUTH)) {
                buf.vertex(x,  y,  z+1).color(r*.8f,g*.8f,b*.8f,1f).texture(0,0).light(light).normal(0,0,1).next();
                buf.vertex(x,  y+1,z+1).color(r*.8f,g*.8f,b*.8f,1f).texture(0,1).light(light).normal(0,0,1).next();
                buf.vertex(x+1,y+1,z+1).color(r*.8f,g*.8f,b*.8f,1f).texture(1,1).light(light).normal(0,0,1).next();
                buf.vertex(x+1,y,  z+1).color(r*.8f,g*.8f,b*.8f,1f).texture(1,0).light(light).normal(0,0,1).next();
            }
            if (isExposed(blocks, pos, Direction.WEST)) {
                buf.vertex(x,  y,  z  ).color(r*.6f,g*.6f,b*.6f,1f).texture(0,0).light(light).normal(-1,0,0).next();
                buf.vertex(x,  y+1,z  ).color(r*.6f,g*.6f,b*.6f,1f).texture(0,1).light(light).normal(-1,0,0).next();
                buf.vertex(x,  y+1,z+1).color(r*.6f,g*.6f,b*.6f,1f).texture(1,1).light(light).normal(-1,0,0).next();
                buf.vertex(x,  y,  z+1).color(r*.6f,g*.6f,b*.6f,1f).texture(1,0).light(light).normal(-1,0,0).next();
            }
            if (isExposed(blocks, pos, Direction.EAST)) {
                buf.vertex(x+1,y,  z  ).color(r*.6f,g*.6f,b*.6f,1f).texture(0,0).light(light).normal(1,0,0).next();
                buf.vertex(x+1,y,  z+1).color(r*.6f,g*.6f,b*.6f,1f).texture(1,0).light(light).normal(1,0,0).next();
                buf.vertex(x+1,y+1,z+1).color(r*.6f,g*.6f,b*.6f,1f).texture(1,1).light(light).normal(1,0,0).next();
                buf.vertex(x+1,y+1,z  ).color(r*.6f,g*.6f,b*.6f,1f).texture(0,1).light(light).normal(1,0,0).next();
            }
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

    /** Returns true if the face toward {@code dir} is exposed (no solid neighbor in the ship map). */
    private static boolean isExposed(Map<BlockPos, BlockState> blocks, BlockPos pos, Direction dir) {
        BlockState neighbor = blocks.get(pos.offset(dir));
        return neighbor == null || neighbor.isAir();
    }
}
