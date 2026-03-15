package dev.sebastianb.starship.mixin;

import net.minecraft.client.network.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Retained as a stub — screen suppression is now handled entirely by
 * DownloadingTerrainScreenMixin, which closes the overlay on the first tick
 * when pendingShipEntry is true.  The earlier @Redirect approach was fragile
 * because it cleared the flag before DownloadingTerrainScreenMixin could use it.
 */
@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {
}
