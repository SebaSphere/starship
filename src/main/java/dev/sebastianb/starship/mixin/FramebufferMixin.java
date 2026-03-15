package dev.sebastianb.starship.mixin;

import dev.sebastianb.starship.Starship;
import dev.sebastianb.starship.client.StencilHelper;
import net.minecraft.client.gl.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Upgrades the main framebuffer's depth attachment from GL_DEPTH_COMPONENT (texture, no stencil)
 * to GL_DEPTH24_STENCIL8 (texture, has stencil).
 *
 * Key design decisions vs the previous broken version:
 *
 *  1. We create a TEXTURE (not a renderbuffer) so Minecraft can still call
 *     glBindTexture(depthAttachment) for depth-based post-processing.  Using a
 *     renderbuffer caused "GL_INVALID_OPERATION in glBindTexture(non-gen name)" on resize
 *     because renderbuffer IDs are not in the texture name-space.
 *
 *  2. The gating flag (StencilHelper.shouldPatch) ensures we only touch the FBO that
 *     MinecraftClient.onResolutionChanged() creates — never post-processing FBOs.
 *
 *  3. We save/restore GL_FRAMEBUFFER_BINDING instead of blindly binding 0, so any FBO
 *     Minecraft is mid-setup is left untouched (fixes the tilted-world bug).
 */
@Mixin(Framebuffer.class)
public abstract class FramebufferMixin {

    @Shadow public int depthAttachment;
    @Shadow public int fbo;
    @Shadow public int textureWidth;
    @Shadow public int textureHeight;

    @Inject(method = "initFbo", at = @At("RETURN"))
    private void starship_patchForStencil(int width, int height, boolean getError, CallbackInfo ci) {
        if (!StencilHelper.shouldPatch) return;
        StencilHelper.shouldPatch      = false;  // consume immediately
        StencilHelper.stencilAvailable = false;  // reset; set true only on success

        if (depthAttachment == -1 || fbo == -1) return;

        int prevFbo = GL30.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);

        try {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);

            // ── 1. Detach and delete Minecraft's depth-only texture ──────────────────
            GL30.glFramebufferTexture2D(
                GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL11.GL_TEXTURE_2D, 0, 0
            );
            GL11.glDeleteTextures(depthAttachment);

            // ── 2. Create a DEPTH24_STENCIL8 texture ────────────────────────────────
            // We use a texture (not a renderbuffer) so Minecraft can still call
            // glBindTexture(depthAttachment) for post-processing depth reads.
            int newTex = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, newTex);
            GL30.glTexImage2D(
                GL11.GL_TEXTURE_2D, 0,
                GL30.GL_DEPTH24_STENCIL8,
                textureWidth, textureHeight, 0,
                GL30.GL_DEPTH_STENCIL,
                GL30.GL_UNSIGNED_INT_24_8,
                (java.nio.ByteBuffer) null
            );
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

            // ── 3. Attach as combined depth+stencil ─────────────────────────────────
            GL30.glFramebufferTexture2D(
                GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT,
                GL11.GL_TEXTURE_2D, newTex, 0
            );

            // Keep the field a valid texture ID so Minecraft's delete/bind paths work.
            depthAttachment = newTex;

            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status == GL30.GL_FRAMEBUFFER_COMPLETE) {
                StencilHelper.stencilAvailable = true;
                Starship.LOGGER.info("Starship: main FBO patched to DEPTH24_STENCIL8 texture");
            } else {
                Starship.LOGGER.warn("Starship: FBO incomplete after stencil patch: 0x{}",
                    Integer.toHexString(status));
            }
        } catch (Exception e) {
            Starship.LOGGER.error("Starship: failed to patch FBO for stencil", e);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        }
    }
}
