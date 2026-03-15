package dev.sebastianb.starship.mixin;

import dev.sebastianb.starship.dimension.DynamicDimensionManager;
import dev.sebastianb.starship.ship.ShipManager;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {

    @Inject(method = "createWorlds", at = @At("RETURN"))
    private void starship_onCreateWorlds(CallbackInfo ci) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        ShipManager manager = ShipManager.get(server);
        DynamicDimensionManager.restoreAllDimensions(server, manager.getAllShips());
    }

    @Inject(method = "tickWorlds", at = @At("RETURN"))
    private void starship_tickDynamicWorlds(BooleanSupplier shouldKeepTicking, CallbackInfo ci) {
        // Ship worlds are in the worlds map and ticked by the vanilla loop.
    }
}
