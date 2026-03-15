package dev.sebastianb.starship.mixin;

import dev.sebastianb.starship.client.StencilHelper;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Arms the StencilHelper flag just before MinecraftClient recreates its main framebuffer
 * (both on initial startup and on window resize).  FramebufferMixin reads the flag inside
 * Framebuffer.initFbo and only patches that one FBO, then clears the flag immediately —
 * so no other framebuffer Minecraft creates is ever affected.
 */
@Mixin(MinecraftClient.class)
public class MinecraftClientFboMixin {

    /** Called when the main render target is about to be (re)created. */
    @Inject(method = "onResolutionChanged", at = @At("HEAD"))
    private void starship_armStencilPatch(CallbackInfo ci) {
        StencilHelper.shouldPatch = true;
    }

    /** Safety reset — clear the flag even if initFbo somehow didn't fire. */
    @Inject(method = "onResolutionChanged", at = @At("RETURN"))
    private void starship_clearStencilPatch(CallbackInfo ci) {
        StencilHelper.shouldPatch = false;
    }
}
