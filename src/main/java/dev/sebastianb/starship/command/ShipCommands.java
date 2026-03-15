package dev.sebastianb.starship.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.sebastianb.starship.dimension.DynamicDimensionManager;
import dev.sebastianb.starship.network.ShipNetworking;
import dev.sebastianb.starship.ship.ShipData;
import dev.sebastianb.starship.ship.ShipManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.network.packet.s2c.play.PlayerSpawnPositionS2CPacket;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Collection;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class ShipCommands {

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher,
                                CommandRegistryAccess registryAccess,
                                CommandManager.RegistrationEnvironment environment) {
        dispatcher.register(literal("ship")
            .requires(src -> src.hasPermissionLevel(2))

            .then(literal("create")
                .then(argument("name", StringArgumentType.word())
                    .executes(ShipCommands::createShip)))

            .then(literal("delete")
                .then(argument("name", StringArgumentType.word())
                    .executes(ShipCommands::deleteShip)))

            .then(literal("tp")
                .then(argument("name", StringArgumentType.word())
                    .executes(ShipCommands::teleportToShip)))

            .then(literal("list")
                .executes(ShipCommands::listShips))

            .then(literal("pilot")
                .then(argument("name", StringArgumentType.word())
                    .executes(ShipCommands::pilotShip)))

            .then(literal("unpilot")
                .executes(ShipCommands::unpilotShip))

            .then(literal("setbounds")
                .then(argument("name", StringArgumentType.word())
                    .executes(ShipCommands::recalcBounds)))

            .then(literal("setpos")
                .then(argument("name", StringArgumentType.word())
                    .then(argument("coords", StringArgumentType.greedyString())
                        .executes(ShipCommands::setShipPos))))
        );
    }

    private static int createShip(CommandContext<ServerCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        ServerCommandSource src = ctx.getSource();
        ShipManager mgr = ShipManager.get(src.getServer());

        ShipData ship = mgr.createShip(name, src.getServer());
        if (ship == null) {
            src.sendError(Text.literal("Ship '" + name + "' already exists!"));
            return 0;
        }

        ServerWorld world = src.getServer().getWorld(ship.getDimensionKey());
        if (world != null) {
            BlockPos anchor = ship.getAnchor();
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    world.setBlockState(anchor.add(x, -1, z), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
            for (int x = -1; x <= 1; x++) {
                world.setBlockState(anchor.add(x, 1, -3), Blocks.GLASS.getDefaultState());
                world.setBlockState(anchor.add(x, 2, -3), Blocks.GLASS.getDefaultState());
            }
            for (int z = -3; z <= 3; z++) {
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(anchor.add(-3, y, z), Blocks.IRON_BLOCK.getDefaultState());
                    world.setBlockState(anchor.add(3, y, z), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
            for (int x = -3; x <= 3; x++) {
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(anchor.add(x, y, 3), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
            for (int x = -3; x <= -2; x++) {
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(anchor.add(x, y, -3), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
            for (int x = 2; x <= 3; x++) {
                for (int y = 0; y <= 2; y++) {
                    world.setBlockState(anchor.add(x, y, -3), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
            world.setBlockState(anchor.add(-1, 0, -3), Blocks.IRON_BLOCK.getDefaultState());
            world.setBlockState(anchor.add(0, 0, -3), Blocks.IRON_BLOCK.getDefaultState());
            world.setBlockState(anchor.add(1, 0, -3), Blocks.IRON_BLOCK.getDefaultState());
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    world.setBlockState(anchor.add(x, 3, z), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
            world.setBlockState(anchor.add(0, 3, 0), Blocks.GLOWSTONE.getDefaultState());
            world.setBlockState(anchor.add(-2, 3, -2), Blocks.GLOWSTONE.getDefaultState());
            world.setBlockState(anchor.add(2, 3, 2), Blocks.GLOWSTONE.getDefaultState());
            world.setBlockState(anchor.add(0, 0, -1), Blocks.REDSTONE_BLOCK.getDefaultState());
        }

        src.sendFeedback(() -> Text.literal("§aShip '" + name + "' created!"), true);
        return 1;
    }

    private static int deleteShip(CommandContext<ServerCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        ServerCommandSource src = ctx.getSource();
        ShipManager mgr = ShipManager.get(src.getServer());

        if (mgr.deleteShip(name, src.getServer())) {
            src.sendFeedback(() -> Text.literal("§cShip '" + name + "' deleted."), true);
            return 1;
        }
        src.sendError(Text.literal("Ship '" + name + "' not found."));
        return 0;
    }

    private static int teleportToShip(CommandContext<ServerCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        ServerCommandSource src = ctx.getSource();
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.literal("Only players can teleport to ships."));
            return 0;
        }

        ShipManager mgr = ShipManager.get(src.getServer());
        ShipData ship = mgr.getShip(name);
        if (ship == null) {
            src.sendError(Text.literal("Ship '" + name + "' not found."));
            return 0;
        }

        ServerWorld shipWorld = src.getServer().getWorld(ship.getDimensionKey());
        if (shipWorld == null) {
            shipWorld = DynamicDimensionManager.getOrCreateShipDimension(
                src.getServer(), ship.getDimensionKey()
            );
        }

        BlockPos anchor = ship.getAnchor();
        Vec3d vel = player.getVelocity();

        // Suppress the loading screen for cross-dimension teleport.
        ShipNetworking.sendShipEnterPacket(player, player.getPitch());
        player.teleport(shipWorld, anchor.getX() + 0.5, anchor.getY() + 0.5,
                         anchor.getZ() + 0.5, 0f, 0f);

        // Preserve momentum through the dimension switch.
        player.setVelocity(vel);
        player.velocityModified = true;

        // player.teleport() across ship dimensions skips the vanilla path that sends
        // PlayerSpawnPositionS2CPacket, so the client's DownloadingTerrainScreen never
        // receives setReady() and stays open indefinitely. Send it manually.
        player.networkHandler.sendPacket(new PlayerSpawnPositionS2CPacket(anchor, 0f));

        ShipNetworking.sendFullSync(player, mgr);
        src.sendFeedback(() -> Text.literal("§aTeleported to ship '" + name + "'."), false);
        return 1;
    }

    private static int listShips(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource src = ctx.getSource();
        ShipManager mgr = ShipManager.get(src.getServer());
        Collection<ShipData> ships = mgr.getAllShips();

        if (ships.isEmpty()) {
            src.sendFeedback(() -> Text.literal("§7No ships exist."), false);
            return 0;
        }

        src.sendFeedback(() -> Text.literal("§6=== Ships ==="), false);
        for (ShipData ship : ships) {
            String pilotStr = ship.isPiloted() ? " §a[PILOTED]" : " §7[IDLE]";
            String posStr = String.format("(%.1f, %.1f, %.1f)",
                ship.getSpacePos().x, ship.getSpacePos().y, ship.getSpacePos().z);
            String line = "§e" + ship.getName() + "§r " + posStr + pilotStr;
            src.sendFeedback(() -> Text.literal(line), false);
        }
        return 1;
    }

    private static int pilotShip(CommandContext<ServerCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        ServerCommandSource src = ctx.getSource();
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.literal("Only players can pilot ships."));
            return 0;
        }

        ShipManager mgr = ShipManager.get(src.getServer());

        ShipData current = mgr.getShipByPilot(player.getUuid());
        if (current != null) {
            current.setPiloted(false);
            current.setPilotUuid(null);
        }

        ShipData ship = mgr.getShip(name);
        if (ship == null) {
            src.sendError(Text.literal("Ship '" + name + "' not found."));
            return 0;
        }

        if (ship.isPiloted()) {
            UUID existingPilot = ship.getPilotUuid();
            boolean pilotOnline = existingPilot != null
                && src.getServer().getPlayerManager().getPlayer(existingPilot) != null;
            if (pilotOnline) {
                src.sendError(Text.literal("Ship '" + name + "' is already being piloted!"));
                return 0;
            }
            // Pilot is offline — clear stale state and allow takeover.
            ship.setPiloted(false);
            ship.setPilotUuid(null);
        }

        ship.setPiloted(true);
        ship.setPilotUuid(player.getUuid());
        ship.markDirty();

        src.sendFeedback(() -> Text.literal("§aYou are now piloting '" + name + "'. Use arrow keys to fly!"), false);
        return 1;
    }

    private static int unpilotShip(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource src = ctx.getSource();
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.literal("Only players can unpilot ships."));
            return 0;
        }

        ShipManager mgr = ShipManager.get(src.getServer());
        ShipData ship = mgr.getShipByPilot(player.getUuid());
        if (ship == null) {
            src.sendError(Text.literal("You are not piloting any ship."));
            return 0;
        }

        ship.setPiloted(false);
        ship.setPilotUuid(null);
        ship.markDirty();

        src.sendFeedback(() -> Text.literal("§eYou stopped piloting '" + ship.getName() + "'."), false);
        return 1;
    }

    private static int recalcBounds(CommandContext<ServerCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        ServerCommandSource src = ctx.getSource();
        ShipManager mgr = ShipManager.get(src.getServer());
        ShipData ship = mgr.getShip(name);
        if (ship == null) {
            src.sendError(Text.literal("Ship '" + name + "' not found."));
            return 0;
        }

        ServerWorld world = src.getServer().getWorld(ship.getDimensionKey());
        if (world == null) {
            src.sendError(Text.literal("Ship dimension not loaded."));
            return 0;
        }

        BlockPos anchor = ship.getAnchor();
        int searchRadius = 64;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int blockCount = 0;

        for (int x = anchor.getX() - searchRadius; x <= anchor.getX() + searchRadius; x++) {
            for (int y = Math.max(world.getBottomY(), anchor.getY() - searchRadius);
                 y <= Math.min(world.getTopY() - 1, anchor.getY() + searchRadius); y++) {
                for (int z = anchor.getZ() - searchRadius; z <= anchor.getZ() + searchRadius; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = world.getBlockState(pos);
                    if (!state.isAir()) {
                        minX = Math.min(minX, x);
                        minY = Math.min(minY, y);
                        minZ = Math.min(minZ, z);
                        maxX = Math.max(maxX, x);
                        maxY = Math.max(maxY, y);
                        maxZ = Math.max(maxZ, z);
                        blockCount++;
                    }
                }
            }
        }

        if (blockCount == 0) {
            src.sendError(Text.literal("No blocks found near anchor!"));
            return 0;
        }

        BlockBox newBounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        ship.setBlockBounds(newBounds);
        ship.markDirty();

        final int fc = blockCount;
        src.sendFeedback(() -> Text.literal(String.format(
            "§aBounds recalculated: %d blocks, (%d,%d,%d)->(%d,%d,%d)",
            fc, newBounds.getMinX(), newBounds.getMinY(), newBounds.getMinZ(),
            newBounds.getMaxX(), newBounds.getMaxY(), newBounds.getMaxZ()
        )), true);
        return 1;
    }

    private static int setShipPos(CommandContext<ServerCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        String coordStr = StringArgumentType.getString(ctx, "coords");
        ServerCommandSource src = ctx.getSource();
        ShipManager mgr = ShipManager.get(src.getServer());
        ShipData ship = mgr.getShip(name);
        if (ship == null) {
            src.sendError(Text.literal("Ship '" + name + "' not found."));
            return 0;
        }

        String[] parts = coordStr.trim().split("\\s+");
        if (parts.length != 3) {
            src.sendError(Text.literal("Usage: /ship setpos <name> <x> <y> <z>"));
            return 0;
        }

        try {
            double x = Double.parseDouble(parts[0]);
            double y = Double.parseDouble(parts[1]);
            double z = Double.parseDouble(parts[2]);
            ship.setSpacePos(new Vec3d(x, y, z));
            ship.markDirty();
            src.sendFeedback(() -> Text.literal(String.format(
                "§aShip '%s' position set to (%.1f, %.1f, %.1f)", name, x, y, z
            )), true);
            return 1;
        } catch (NumberFormatException e) {
            src.sendError(Text.literal("Invalid coordinates."));
            return 0;
        }
    }
}
