package dev.sebastianb.starship.mixin;

import dev.sebastianb.starship.client.SeamlessTransitionTracker;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses the "Loading terrain…" overlay during seamless ship-to-ship transitions.
 *
 * The server sends SHIP_ENTER_PACKET → PlayerRespawnS2CPacket → PlayerSpawnPositionS2CPacket
 * in the same network batch.  PlayerSpawnPositionS2CPacket calls setReady() which starts
 * the vanilla 2-tick close sequence.  While pendingShipEntry is true we cancel render()
 * so the overlay is never drawn even during those 2 ticks.
 */
@Mixin(DownloadingTerrainScreen.class)
public class DownloadingTerrainScreenMixin {

    /** Suppress the loading overlay while a seamless ship entry is in progress. */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void starship_render(DrawContext context, int mouseX, int mouseY,
                                  float delta, CallbackInfo ci) {
        if (SeamlessTransitionTracker.pendingShipEntry) {
            ci.cancel();
        }
    }

    /**
     * If pendingShipEntry is set when the screen ticks, close it immediately.
     * Ship dimensions are void — there is nothing to load — so the overlay should
     * never be visible.  Using close() directly (rather than setReady()) bypasses
     * whatever vanilla version-specific mechanism drives the 2-tick close sequence.
     * ci.cancel() prevents the original tick body from running on a now-dead screen.
     */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void starship_tick(CallbackInfo ci) {
        if (SeamlessTransitionTracker.pendingShipEntry) {
            ((DownloadingTerrainScreen) (Object) this).close();
            ci.cancel();
        }
    }

    /**
     * Once the vanilla close sequence fires (closeOnNextTick → isRenderingReady check),
     * clear the pendingShipEntry flag so normal dimension changes still show the overlay.
     */
    @Inject(method = "close", at = @At("HEAD"))
    private void starship_close(CallbackInfo ci) {
        SeamlessTransitionTracker.pendingShipEntry = false;
    }
}
