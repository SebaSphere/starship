package dev.sebastianb.starship.ship;

import dev.sebastianb.starship.dimension.DynamicDimensionManager;
import dev.sebastianb.starship.network.ShipNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.packet.s2c.play.PlayerSpawnPositionS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.PersistentState;

import java.util.*;

public class ShipManager extends PersistentState {
    private static final String DATA_KEY = "starship_ships";
    private final Map<String, ShipData> ships = new LinkedHashMap<>();
    private int tickCounter = 0;

    /** Tracks when each player last teleported to prevent instant re-entry (in server ticks). */
    private final Map<UUID, Long> teleportCooldowns = new HashMap<>();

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
        // Force-load the ship's chunks so block reads always succeed without needing players
        ServerWorld shipWorld = server.getWorld(ship.getDimensionKey());
        if (shipWorld != null) {
            forceLoadShipChunks(shipWorld, ship.getBlockBounds(), true);
        }
        this.markDirty();
        return ship;
    }

    public boolean deleteShip(String name, MinecraftServer server) {
        ShipData ship = ships.remove(name);
        if (ship == null) return false;
        ServerWorld shipWorld = server.getWorld(ship.getDimensionKey());
        if (shipWorld != null) {
            forceLoadShipChunks(shipWorld, ship.getBlockBounds(), false);
        }
        DynamicDimensionManager.removeShipDimension(server, ship.getDimensionKey());
        this.markDirty();
        return true;
    }

    /** Marks all chunks spanning {@code bounds} as forced (always loaded) or un-forces them. */
    private static void forceLoadShipChunks(ServerWorld world, BlockBox bounds, boolean force) {
        int minCX = bounds.getMinX() >> 4, maxCX = bounds.getMaxX() >> 4;
        int minCZ = bounds.getMinZ() >> 4, maxCZ = bounds.getMaxZ() >> 4;
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                world.setChunkForced(cx, cz, force);
            }
        }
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

    /** Clears pilot state for a given UUID — call on player disconnect. */
    public void clearPilot(UUID uuid) {
        ShipData ship = getShipByPilot(uuid);
        if (ship != null) {
            ship.setPiloted(false);
            ship.setPilotUuid(null);
            ship.markDirty();
            this.markDirty();
        }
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

        // Bootstrap: on first tick, ensure all ship chunks are force-loaded and caches populated.
        if (tickCounter == 1) {
            for (ShipData ship : ships.values()) {
                ServerWorld world = server.getWorld(ship.getDimensionKey());
                if (world != null) {
                    forceLoadShipChunks(world, ship.getBlockBounds(), true);
                    ship.refreshBlockCache(world);
                }
            }
        }

        // Send state every 3 ticks for moving ships.
        // Send state every tick for moving ships so clients never have a lerp gap.
        List<ShipData> activeShips = new ArrayList<>();
        for (ShipData ship : ships.values()) {
            if (ship.isDirty()) {
                activeShips.add(ship);
                ship.markClean();
            }
        }
        if (!activeShips.isEmpty()) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                ShipNetworking.sendShipStates(player, activeShips);
            }
        }

        // Send blocks + entities to players near other ships.
        if (tickCounter % 20 == 0) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                ShipData playerShip = getShipByDimension(player);
                if (playerShip == null) continue;

                for (ShipData other : ships.values()) {
                    if (other == playerShip) continue;
                    double dist = playerShip.getSpacePos().distanceTo(other.getSpacePos());
                    if (dist < 500.0) {
                        ServerWorld otherWorld = server.getWorld(other.getDimensionKey());
                        ShipNetworking.sendShipBlocks(player, other, otherWorld);
                    }
                }
            }
        }

        // Send entity snapshots every tick so the client can interpolate smoothly.
        {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                ShipData playerShip = getShipByDimension(player);
                if (playerShip == null) continue;

                for (ShipData other : ships.values()) {
                    if (other == playerShip) continue;
                    double dist = playerShip.getSpacePos().distanceTo(other.getSpacePos());
                    if (dist >= 500.0) continue;

                    ServerWorld otherWorld = server.getWorld(other.getDimensionKey());
                    if (otherWorld == null) continue;

                    List<ShipNetworking.EntityInfo> infos = new ArrayList<>();
                    for (Entity entity : otherWorld.iterateEntities()) {
                        ShipNetworking.EntityInfo info = new ShipNetworking.EntityInfo();
                        String typeId = Registries.ENTITY_TYPE.getId(entity.getType()).toString();
                        if (typeId.equals("minecraft:player")) {
                            // Only add players that are physically in this dim (not the receiver)
                            if (entity instanceof ServerPlayerEntity sp && sp != player) {
                                info.typeId     = typeId;
                                info.isPlayer   = true;
                                info.playerName = sp.getName().getString();
                                Vec3d rel = sp.getPos().subtract(Vec3d.of(other.getAnchor()));
                                info.relX  = (float) rel.x;
                                info.relY  = (float) rel.y;
                                info.relZ  = (float) rel.z;
                                info.yaw   = sp.getYaw();
                                info.pitch = sp.getPitch();
                                NbtCompound nbt = new NbtCompound();
                                sp.writeNbt(nbt);
                                info.entityNbt = nbt;
                                infos.add(info);
                            }
                        } else {
                            info.typeId   = typeId;
                            info.isPlayer = false;
                            Vec3d rel = entity.getPos().subtract(Vec3d.of(other.getAnchor()));
                            info.relX  = (float) rel.x;
                            info.relY  = (float) rel.y;
                            info.relZ  = (float) rel.z;
                            info.yaw   = entity.getYaw();
                            info.pitch = entity.getPitch();
                            NbtCompound nbt = new NbtCompound();
                            entity.writeNbt(nbt);
                            info.entityNbt = nbt;
                            infos.add(info);
                        }
                    }
                    ShipNetworking.sendShipEntities(player, other.getName(), infos);
                }
            }
        }

        // Proximity teleportation: if a player walks into a rendered ship's footprint,
        // seamlessly teleport them into that ship's dimension at the same relative position.
        //
        // The renderer positions remote ship blocks using:
        //   worldPos = Ry(-relYaw) * Rx(pitch) * anchorRel + offset + localAnchor
        // where anchorRel = blockWorldPos - remoteAnchor.
        // To invert: anchorRel = Rx(-pitch) * Ry(+relYaw) * (playerPos - offset - localAnchor)
        long now = server.getOverworld().getTime();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            ShipData localShip = getShipByDimension(player);
            if (localShip == null) continue;

            // Cooldown: 60 ticks (3 seconds) to prevent instant bounce-back.
            Long lastTp = teleportCooldowns.get(player.getUuid());
            if (lastTp != null && now - lastTp < 60) continue;

            Vec3d playerPos = player.getPos();

            for (ShipData remote : ships.values()) {
                if (remote == localShip) continue;

                ServerWorld targetWorld = server.getWorld(remote.getDimensionKey());
                if (targetWorld == null) continue;

                // Space offset between ships scaled to world units.
                Vec3d offset = remote.getSpacePos().subtract(localShip.getSpacePos()).multiply(16.0);

                // Ship rotation: R = Ry(-yaw)·Rx(-pitch).  R⁻¹ = Rx(pitch)·Ry(yaw).
                // Compute R_local⁻¹·offset — where the remote ship's origin appears in local dim
                // (must match ShipWorldRenderer's offset calculation exactly).
                double ly_rad = Math.toRadians(localShip.getSpaceYaw());
                double lp_rad = Math.toRadians(localShip.getSpacePitch());
                double cosLy = Math.cos(ly_rad), sinLy = Math.sin(ly_rad);
                double cosLp = Math.cos(lp_rad), sinLp = Math.sin(lp_rad);

                double ro_x1 =  offset.x * cosLy + offset.z * sinLy;   // Ry(localYaw)
                double ro_y1 =  offset.y;
                double ro_z1 = -offset.x * sinLy + offset.z * cosLy;
                double rotOffX = ro_x1;
                double rotOffY = ro_y1 * cosLp - ro_z1 * sinLp;          // Rx(localPitch)
                double rotOffZ = ro_y1 * sinLp + ro_z1 * cosLp;

                // Player position relative to where the remote ship appears in local dim.
                double dx = playerPos.x - rotOffX - localShip.getAnchor().getX();
                double dy = playerPos.y - rotOffY - localShip.getAnchor().getY();
                double dz = playerPos.z - rotOffZ - localShip.getAnchor().getZ();

                // Apply R_rel⁻¹ = Rx(remotePitch)·Ry(relYaw)·Rx(-localPitch) to position.
                // This is the exact inverse of renderShip's Rx(lp)·Ry(-relYaw)·Rx(-rp).
                double relYawRad = Math.toRadians(remote.getSpaceYaw() - localShip.getSpaceYaw());
                double cosRelY = Math.cos(relYawRad), sinRelY = Math.sin(relYawRad);
                double rp_rad  = Math.toRadians(remote.getSpacePitch());
                double cosRp   = Math.cos(rp_rad),  sinRp  = Math.sin(rp_rad);

                // Step 1: Rx(-localPitch)
                double ux =  dx;
                double uy =  dy * cosLp + dz * sinLp;
                double uz = -dy * sinLp + dz * cosLp;
                // Step 2: Ry(relYaw)
                double vx =  ux * cosRelY + uz * sinRelY;
                double vy =  uy;
                double vz = -ux * sinRelY + uz * cosRelY;
                // Step 3: Rx(remotePitch)
                double anchorRelX = vx;
                double anchorRelY = vy * cosRp - vz * sinRp;
                double anchorRelZ = vy * sinRp + vz * cosRp;

                // Convert anchor-relative coords to world coords in the remote ship's dimension.
                double destX = anchorRelX + remote.getAnchor().getX();
                double destY = anchorRelY + remote.getAnchor().getY();
                double destZ = anchorRelZ + remote.getAnchor().getZ();

                // Check if the mapped destination falls within the remote ship's block bounds,
                // expanded by 0.5 blocks to catch players that clip through edges.
                BlockBox bb = remote.getBlockBounds();
                if (destX < bb.getMinX() - 0.5 || destX > bb.getMaxX() + 1.5) continue;
                if (destY < bb.getMinY() - 0.5 || destY > bb.getMaxY() + 1.5) continue;
                if (destZ < bb.getMinZ() - 0.5 || destZ > bb.getMaxZ() + 1.5) continue;

                // Rotate the player's look direction through R_rel⁻¹ to preserve facing in space.
                double playerYawRad   = Math.toRadians(player.getYaw());
                double playerPitchRad = Math.toRadians(player.getPitch());
                double lookX = -Math.sin(playerYawRad) * Math.cos(playerPitchRad);
                double lookY = -Math.sin(playerPitchRad);
                double lookZ =  Math.cos(playerYawRad) * Math.cos(playerPitchRad);

                // Step 1: Rx(-localPitch)
                double rlX =  lookX;
                double rlY =  lookY * cosLp + lookZ * sinLp;
                double rlZ = -lookY * sinLp + lookZ * cosLp;
                // Step 2: Ry(relYaw)
                double rl2X =  rlX * cosRelY + rlZ * sinRelY;
                double rl2Y =  rlY;
                double rl2Z = -rlX * sinRelY + rlZ * cosRelY;
                // Step 3: Rx(remotePitch)
                double fLookX = rl2X;
                double fLookY = rl2Y * cosRp - rl2Z * sinRp;
                double fLookZ = rl2Y * sinRp + rl2Z * cosRp;

                float newPitch = (float) Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, fLookY))));
                float newYaw   = (float) Math.toDegrees(Math.atan2(-fLookX, fLookZ));

                // Rotate velocity through the same transform to preserve momentum.
                Vec3d vel = player.getVelocity();
                double vvx = vel.x, vvy = vel.y, vvz = vel.z;
                // Step 1: Rx(-localPitch)
                double rv_x =  vvx;
                double rv_y =  vvy * cosLp + vvz * sinLp;
                double rv_z = -vvy * sinLp + vvz * cosLp;
                // Step 2: Ry(relYaw)
                double rv2_x =  rv_x * cosRelY + rv_z * sinRelY;
                double rv2_y =  rv_y;
                double rv2_z = -rv_x * sinRelY + rv_z * cosRelY;
                // Step 3: Rx(remotePitch)
                double fvx = rv2_x;
                double fvy = rv2_y * cosRp - rv2_z * sinRp;
                double fvz = rv2_y * sinRp + rv2_z * cosRp;

                // Notify the client before the dimension change so it can suppress
                // the "Loading terrain" screen.  SHIP_ENTER_PACKET is queued first;
                // the vanilla PlayerRespawnS2CPacket follows in the same tick, so
                // the flag is guaranteed to be set before the loading screen appears.
                // fromPitch = pre-teleport pitch; the client animates from this to newPitch
                // so the camera smoothly adjusts on entry.
                ShipNetworking.sendShipEnterPacket(player, player.getPitch());
                player.teleport(targetWorld, destX, destY, destZ,
                        Collections.emptySet(), newYaw, newPitch);

                // Re-apply rotated velocity so the player keeps their momentum.
                player.setVelocity(fvx, fvy, fvz);
                player.velocityModified = true;

                // Trigger DownloadingTerrainScreen.setReady() on the client so the
                // "Loading terrain" overlay closes in 1–2 ticks instead of after 30 s.
                // PlayerSpawnPositionS2CPacket is normally sent by the respawn logic but
                // player.teleport() across ship dims skips that path.
                player.networkHandler.sendPacket(new PlayerSpawnPositionS2CPacket(
                        new BlockPos((int) destX, (int) destY, (int) destZ), newYaw));
                player.sendAbilitiesUpdate();
                teleportCooldowns.put(player.getUuid(), now);
                break;
            }
        }

        // Refresh block caches every 100 ticks so sendShipBlocks never needs chunk access.
        if (tickCounter % 100 == 0) {
            for (ShipData ship : ships.values()) {
                ServerWorld world = server.getWorld(ship.getDimensionKey());
                if (world != null) {
                    ship.refreshBlockCache(world);
                    forceLoadShipChunks(world, ship.getBlockBounds(), true);
                }
            }
            this.markDirty();
        }
    }
}
