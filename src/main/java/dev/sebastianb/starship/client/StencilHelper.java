package dev.sebastianb.starship.client;

/**
 * Shared flags between MinecraftClientFboMixin (which knows WHEN the main FBO is being
 * recreated) and FramebufferMixin (which has @Shadow access to the private FBO fields).
 *
 * Flow:
 *   onResolutionChanged HEAD  → shouldPatch = true
 *   Framebuffer.initFbo RETURN → FramebufferMixin reads shouldPatch, performs patch, clears flag
 *   onResolutionChanged RETURN → shouldPatch = false  (safety reset in case initFbo didn't fire)
 */
public final class StencilHelper {
    private StencilHelper() {}

    /** Set by MinecraftClientFboMixin just before the main FBO is (re)created. */
    public static boolean shouldPatch = false;

    /** Set to true once the main FBO has been successfully patched for stencil. */
    public static boolean stencilAvailable = false;
}
