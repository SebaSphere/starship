package dev.sebastianb.starship.mixin;

import dev.sebastianb.starship.Starship;
import dev.sebastianb.starship.client.SeamlessTransitionTracker;
import dev.sebastianb.starship.client.ShipWorldRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow @Final MinecraftClient client;

    @Shadow public abstract Camera getCamera();

    @Shadow public abstract double getFov(Camera camera, float tickDelta, boolean changingFov);

    @Shadow public abstract Matrix4f getBasicProjectionMatrix(double fov);

    // ── Camera animation: override yaw/pitch for the duration of renderWorld ────

    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void starship_beforeRenderWorld(float tickDelta, long limitTime,
                                             MatrixStack matrices, CallbackInfo ci) {
        if (client.player == null || !SeamlessTransitionTracker.isAnimating) return;

        float toYaw   = client.player.getYaw();
        float toPitch = client.player.getPitch();
        float[] anim  = SeamlessTransitionTracker.getAnimatedAngles(toYaw, toPitch);
        if (anim == null) return;

        EntityViewAccessor acc = (EntityViewAccessor) client.player;
        SeamlessTransitionTracker.savedYaw       = toYaw;
        SeamlessTransitionTracker.savedPitch     = toPitch;
        SeamlessTransitionTracker.savedPrevYaw   = acc.starship_getPrevYaw();
        SeamlessTransitionTracker.savedPrevPitch = acc.starship_getPrevPitch();

        client.player.setYaw(anim[0]);
        client.player.setPitch(anim[1]);
        acc.starship_setPrevYaw(anim[0]);
        acc.starship_setPrevPitch(anim[1]);
        SeamlessTransitionTracker.overrideActive = true;
    }

    @Inject(method = "renderWorld", at = @At("TAIL"))
    private void starship_afterRenderWorld(float tickDelta, long limitTime,
                                            MatrixStack matrices, CallbackInfo ci) {
        if (!SeamlessTransitionTracker.overrideActive) return;

        EntityViewAccessor acc = (EntityViewAccessor) client.player;
        client.player.setYaw(SeamlessTransitionTracker.savedYaw);
        client.player.setPitch(SeamlessTransitionTracker.savedPitch);
        acc.starship_setPrevYaw(SeamlessTransitionTracker.savedPrevYaw);
        acc.starship_setPrevPitch(SeamlessTransitionTracker.savedPrevPitch);
        SeamlessTransitionTracker.overrideActive = false;
    }

    // ── Remote-ship world render ─────────────────────────────────────────────

    @Inject(
        method = "renderWorld",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/WorldRenderer;render(Lnet/minecraft/client/util/math/MatrixStack;FJZLnet/minecraft/client/render/Camera;Lnet/minecraft/client/render/GameRenderer;Lnet/minecraft/client/render/LightmapTextureManager;Lorg/joml/Matrix4f;)V",
            shift = At.Shift.AFTER
        )
    )
    private void starship_afterWorldRender(float tickDelta, long limitTime,
                                            MatrixStack matrices, CallbackInfo ci) {
        if (client.world == null) return;
        String namespace = client.world.getRegistryKey().getValue().getNamespace();
        if (!"starship".equals(namespace)) return;

        try {
            Matrix4f projMatrix = getBasicProjectionMatrix(getFov(getCamera(), tickDelta, true));
            ShipWorldRenderer.renderRemoteShips(matrices, projMatrix, tickDelta);
        } catch (Exception e) {
            Starship.LOGGER.error("Error rendering remote ships", e);
        }
    }
}
