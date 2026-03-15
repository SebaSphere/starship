package dev.sebastianb.starship.client;

/**
 * Client-side state for cross-ship transitions.
 *
 * <p>SHIP_ENTER_PACKET sets {@link #pendingShipEntry} to suppress the loading screen, and
 * calls {@link #startCameraAnimation} to smoothly animate pitch from the pre-teleport
 * value to the remapped post-teleport value. Yaw is left unchanged.</p>
 */
public final class SeamlessTransitionTracker {

    /** Consumed by DownloadingTerrainScreenMixin to suppress the loading overlay.
     *  Volatile because it is set on the network thread and read on the render thread. */
    public static volatile boolean pendingShipEntry = false;

    // ── Camera rotation animation ──────────────────────────────────────────────

    public static boolean isAnimating   = false;
    public static float   fromPitch;
    public static long    animStartMs;

    public static final long ANIM_DURATION_MS = 500L;

    // ── Per-frame render-override bookkeeping (HEAD sets, TAIL clears) ─────────

    public static boolean overrideActive;
    public static float   savedYaw,  savedPrevYaw;
    public static float   savedPitch, savedPrevPitch;

    private SeamlessTransitionTracker() {}

    /**
     * Starts the camera animation. Only pitch is animated — yaw is left unchanged
     * since the player's horizontal facing direction doesn't need correction on entry.
     */
    public static void startCameraAnimation(float fromPitch) {
        SeamlessTransitionTracker.fromPitch   = fromPitch;
        SeamlessTransitionTracker.animStartMs = System.currentTimeMillis();
        SeamlessTransitionTracker.isAnimating = true;
    }

    /**
     * Returns the animated {@code [yaw, pitch]} for the current render frame, or
     * {@code null} if the animation has finished (or was never started).
     *
     * @param toYaw   the player's actual yaw (passed through unchanged)
     * @param toPitch the player's actual pitch after teleport (animation target)
     */
    public static float[] getAnimatedAngles(float toYaw, float toPitch) {
        if (!isAnimating) return null;

        long elapsed = System.currentTimeMillis() - animStartMs;
        if (elapsed >= ANIM_DURATION_MS) {
            isAnimating = false;
            return null;
        }

        float t = elapsed / (float) ANIM_DURATION_MS;
        // Ease-out quadratic — fast start, smooth finish
        t = 1f - (1f - t) * (1f - t);

        float pitch = fromPitch + (toPitch - fromPitch) * t;

        return new float[]{ toYaw, pitch };
    }
}
