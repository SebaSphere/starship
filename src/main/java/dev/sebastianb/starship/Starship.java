package dev.sebastianb.starship;

import dev.sebastianb.starship.command.ShipCommands;
import dev.sebastianb.starship.dimension.VoidChunkGenerator;
import dev.sebastianb.starship.item.ShipAlignmentTool;
import dev.sebastianb.starship.network.ShipNetworking;
import dev.sebastianb.starship.ship.ShipManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Starship implements ModInitializer {
    public static final String MOD_ID = "starship";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final Item ALIGNMENT_TOOL = new ShipAlignmentTool(new Item.Settings().maxCount(1));

    public static Identifier id(String path) {
        return new Identifier(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        Registry.register(Registries.CHUNK_GENERATOR, id("void"), VoidChunkGenerator.CODEC);
        Registry.register(Registries.ITEM, id("alignment_tool"), ALIGNMENT_TOOL);

        ShipNetworking.registerC2SReceivers();

        CommandRegistrationCallback.EVENT.register(ShipCommands::register);

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ShipManager manager = ShipManager.get(server);
            manager.tick(server);
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
            server.execute(() -> {
                ShipManager mgr = ShipManager.get(server);
                if (!mgr.getAllShips().isEmpty()) {
                    ShipNetworking.sendFullSync(handler.player, mgr);
                }
            })
        );

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ShipManager mgr = ShipManager.get(server);
            mgr.clearPilot(handler.player.getUuid());
        });

        LOGGER.info("Starship Sim initialized");
    }
}
