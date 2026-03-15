package dev.sebastianb.starship.mixin;

import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
public class ServerWorldMixin {

    @Inject(method = "tickChunk", at = @At("HEAD"), cancellable = true)
    private void starship_preventMobSpawning(net.minecraft.world.chunk.WorldChunk chunk,
                                              int randomTickSpeed, CallbackInfo ci) {
        // Hook available for future customization in ship dimensions.
    }
}
