package dev.sebastianb.starship.client;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class FakeBlockRenderView implements BlockRenderView {

    private final Map<BlockPos, BlockState> blocks;

    public FakeBlockRenderView(Map<BlockPos, BlockState> blocks) {
        this.blocks = blocks;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState state = blocks.get(pos);
        return state != null ? state : Blocks.AIR.getDefaultState();
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        BlockState state = blocks.get(pos);
        if (state != null) {
            return state.getFluidState();
        }
        return Fluids.EMPTY.getDefaultState();
    }

    @Override
    @Nullable
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getHeight() {
        return 384;
    }

    @Override
    public int getBottomY() {
        return -64;
    }

    @Override
    public float getBrightness(Direction direction, boolean shaded) {
        return switch (direction) {
            case UP -> 1.0f;
            case DOWN -> 0.5f;
            case NORTH, SOUTH -> 0.8f;
            case EAST, WEST -> 0.6f;
        };
    }

    /**
     * WorldRenderer.getLightmapCoordinates calls this directly on the BlockRenderView.
     * Return sky=15 (open void space, no occlusion) and block=0 so that emissive blocks
     * contribute their own luminance via the max(blockLight, state.getLuminance()) path,
     * while non-emissive blocks are lit purely by ambient sky light.
     * The lightmap texture handles the actual per-dimension/time-of-day brightness.
     */
    @Override
    public int getLightLevel(LightType type, BlockPos pos) {
        // Space void dimension has no sky light source; block light comes solely from
        // block luminance via WorldRenderer's max(providerBlockLight, state.getLuminance()).
        return 0;
    }

    @Override
    public LightingProvider getLightingProvider() {
        net.minecraft.client.MinecraftClient client = net.minecraft.client.MinecraftClient.getInstance();
        if (client.world != null) {
            return client.world.getLightingProvider();
        }
        return null;
    }

    @Override
    public int getColor(BlockPos pos, ColorResolver colorResolver) {
        return 0x7DB05A;
    }

    @Override
    public int getLuminance(BlockPos pos) {
        BlockState state = blocks.get(pos);
        return state != null ? state.getLuminance() : 0;
    }
}
