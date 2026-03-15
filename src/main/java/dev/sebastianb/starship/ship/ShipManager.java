package dev.sebastianb.starship.ship;

import dev.sebastianb.starship.dimension.DynamicDimensionManager;
import dev.sebastianb.starship.network.ShipNetworking;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.*;

public class ShipManager extends PersistentState {
    private static final String DATA_KEY = "starship_ships";
    private final Map<String, ShipData> ships = new LinkedHashMap<>();
    private int tickCounter = 0;

    public ShipManager() {
        super();
    }

    public static ShipManager get(MinecraftServer server) {
        ServerWorld overworld = server.getOverworld();
        return overworld.getPersistentStateManager().getOrCreate(
            ShipManager::fromNbt,
            ShipManager::new,
            DATA_KEY
        );
    }

    public static ShipManager fromNbt(NbtCompound nbt) {
        ShipManager mgr = new ShipManager();
        NbtList list = nbt.getList("ships", 10);
        for (int i = 0; i < list.size(); i++) {
            ShipData ship = ShipData.fromNbt(list.getCompound(i));
            mgr.ships.put(ship.getName(), ship);
        }
        return mgr;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList list = new NbtList();
        for (ShipData ship : ships.values()) {
            list.add(ship.toNbt());
        }
        nbt.put("ships", list);
        return nbt;
    }

    public ShipData createShip(String name, MinecraftServer server) {
        if (ships.containsKey(name)) {
            return null;
        }
        ShipData ship = new ShipData(name);
        ships.put(name, ship);
        DynamicDimensionManager.getOrCreateShipDimension(server, ship.getDimensionKey());
        this.markDirty();
        return ship;
    }

    public boolean deleteShip(String name, MinecraftServer server) {
        ShipData ship = ships.remove(name);
        if (ship == null) return false;
        DynamicDimensionManager.removeShipDimension(server, ship.getDimensionKey());
        this.markDirty();
        return true;
    }

    public ShipData getShip(String name) {
        return ships.get(name);
    }

    public Collection<ShipData> getAllShips() {
        return ships.values();
    }

    public ShipData getShipByPilot(UUID uuid) {
        for (ShipData ship : ships.values()) {
            if (ship.isPiloted() && uuid.equals(ship.getPilotUuid())) {
                return ship;
            }
        }
        return null;
    }

    public ShipData getShipByDimension(ServerPlayerEntity player) {
        for (ShipData ship : ships.values()) {
            if (player.getWorld().getRegistryKey().equals(ship.getDimensionKey())) {
                return ship;
            }
        }
        return null;
    }

    public void tick(MinecraftServer server) {
        tickCounter++;

        for (ShipData ship : ships.values()) {
            ship.tick();
        }

        if (tickCounter % 2 == 0) {
            List<ShipData> dirtyShips = new ArrayList<>();
            for (ShipData ship : ships.values()) {
                if (ship.isDirty()) {
                    dirtyShips.add(ship);
                    ship.markClean();
                }
            }
            if (!dirtyShips.isEmpty()) {
                for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                    ShipNetworking.sendShipStates(player, dirtyShips);
                }
            }
        }

        if (tickCounter % 20 == 0) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                ShipData playerShip = getShipByDimension(player);
                if (playerShip == null) continue;

                for (ShipData other : ships.values()) {
                    if (other == playerShip) continue;
                    double dist = playerShip.getSpacePos().distanceTo(other.getSpacePos());
                    if (dist < 500.0) {
                        ServerWorld otherWorld = server.getWorld(other.getDimensionKey());
                        if (otherWorld != null) {
                            ShipNetworking.sendShipBlocks(player, other, otherWorld);
                        }
                    }
                }
            }
        }

        if (tickCounter % 20 == 0) {
            this.markDirty();
        }
    }
}
