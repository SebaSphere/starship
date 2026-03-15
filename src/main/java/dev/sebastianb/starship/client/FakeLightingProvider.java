package dev.sebastianb.starship.client;

import net.minecraft.util.math.BlockPos;

public class FakeLightingProvider {

    public static int getLight(BlockPos pos) {
        return 15;
    }

    public static int getPackedFullBright() {
        return 0x00F000F0;
    }
}
