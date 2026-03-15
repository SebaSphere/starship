package dev.sebastianb.starship.mixin;

import dev.sebastianb.starship.Starship;
import net.minecraft.client.gl.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the depth-only texture that Minecraft attaches to its FBO with a
 * DEPTH24_STENCIL8 renderbuffer so the stencil buffer is available for
 * ship rendering.
 *
 * The key mistake in naive implementations: Minecraft stores a TEXTURE in
 * depthAttachment (not a renderbuffer), so we must:
 *   1. Detach the texture from the FBO via glFramebufferTexture2D(..., 0)
 *   2. Delete it with glDeleteTextures (not glDeleteRenderbuffers)
 *   3. Attach the new renderbuffer via glFramebufferRenderbuffer
 */
@Mixin(Framebuffer.class)
public abstract class FramebufferMixin {

    @Shadow public int depthAttachment;
    @Shadow public int fbo;
    @Shadow public int textureWidth;
    @Shadow public int textureHeight;

    @Inject(method = "initFbo", at = @At("RETURN"))
    private void starship_addStencilToFbo(int width, int height, boolean getError, CallbackInfo ci) {
        if (depthAttachment == -1 || fbo == -1) return;

        try {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);

            // Detach the existing depth texture (it's a texture, not a renderbuffer)
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
                GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, 0, 0);

            // Delete the old depth texture
            GL11.glDeleteTextures(depthAttachment);

            // Create DEPTH24_STENCIL8 renderbuffer
            int rbo = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, rbo);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER,
                GL30.GL_DEPTH24_STENCIL8, textureWidth, textureHeight);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);

            // Attach as combined depth+stencil
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER,
                GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, rbo);

            depthAttachment = rbo;

            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                Starship.LOGGER.warn(
                    "Framebuffer not complete after stencil patch: 0x{}",
                    Integer.toHexString(status)
                );
            }

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        } catch (Exception e) {
            Starship.LOGGER.error("Failed to patch framebuffer for stencil", e);
        }
    }
}
