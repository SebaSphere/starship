package dev.sebastianb.starship.client;

import dev.sebastianb.starship.network.ShipNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.DimensionRenderingRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

public class StarshipClient implements ClientModInitializer {
    public static KeyBinding keyThrottleForward;
    public static KeyBinding keyThrottleBack;
    public static KeyBinding keyYawLeft;
    public static KeyBinding keyYawRight;
    public static KeyBinding keyPitchUp;
    public static KeyBinding keyPitchDown;

    private static final Set<RegistryKey<World>> registeredSkyDims = new HashSet<>();

    @Override
    public void onInitializeClient() {
        keyThrottleForward = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.starship.throttle_forward", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_UP, "category.starship"
        ));
        keyThrottleBack = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.starship.throttle_back", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_DOWN, "category.starship"
        ));
        keyYawLeft = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.starship.yaw_left", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT, "category.starship"
        ));
        keyYawRight = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.starship.yaw_right", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT, "category.starship"
        ));
        keyPitchUp = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.starship.pitch_up", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_R, "category.starship"
        ));
        keyPitchDown = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.starship.pitch_down", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_F, "category.starship"
        ));

        ShipNetworking.registerS2CReceivers();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            ClientShipManager.INSTANCE.tickControls(client);
        });

        HudRenderCallback.EVENT.register(ShipHudRenderer.INSTANCE);
    }

    public static void registerSkyRenderer(RegistryKey<World> dimKey) {
        if (registeredSkyDims.add(dimKey)) {
            DimensionRenderingRegistry.registerSkyRenderer(dimKey, new SpaceSkyRenderer());
        }
    }
}
