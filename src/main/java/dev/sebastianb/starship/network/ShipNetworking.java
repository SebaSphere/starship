package dev.sebastianb.starship.network;

import dev.sebastianb.starship.Starship;
import dev.sebastianb.starship.client.ClientShipManager;
import dev.sebastianb.starship.client.SeamlessTransitionTracker;
import dev.sebastianb.starship.ship.ShipData;
import dev.sebastianb.starship.ship.ShipManager;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class ShipNetworking {

    public static final Identifier SHIP_STATES_PACKET    = Starship.id("ship_states");
    public static final Identifier SHIP_BLOCKS_PACKET    = Starship.id("ship_blocks");
    public static final Identifier SHIP_ENTITIES_PACKET  = Starship.id("ship_entities");
    public static final Identifier SHIP_FULL_SYNC_PACKET = Starship.id("ship_full_sync");
    public static final Identifier SHIP_CONTROL_PACKET   = Starship.id("ship_control");
    public static final Identifier SHIP_ALIGN_PACKET     = Starship.id("ship_align");
    /** Sent S2C immediately before a cross-ship teleport so the client can suppress the loading screen. */
    public static final Identifier SHIP_ENTER_PACKET     = Starship.id("ship_enter");

    /** Lightweight entity snapshot sent from server → client for cross-stencil rendering. */
    public static class EntityInfo {
        public String      typeId;
        public float       relX, relY, relZ;
        public float       yaw, pitch;
        public boolean     isPlayer;
        public String      playerName; // only present when isPlayer == true
        public net.minecraft.nbt.NbtCompound entityNbt; // full entity data for client-side rendering
    }

    public static void registerC2SReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(SHIP_ALIGN_PACKET, (server, player, handler, buf, responseSender) -> {
            String targetName = buf.readString();
            server.execute(() -> {
                ShipManager mgr = ShipManager.get(server);
                ShipData playerShip = mgr.getShipByPilot(player.getUuid());
                ShipData targetShip = mgr.getShip(targetName);
                if (playerShip == null || targetShip == null) return;
                playerShip.setSpaceYaw(targetShip.getSpaceYaw());
                playerShip.setSpacePitch(targetShip.getSpacePitch());
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(SHIP_CONTROL_PACKET, (server, player, handler, buf, responseSender) -> {
            byte controlFlags = buf.readByte();
            server.execute(() -> {
                ShipManager mgr = ShipManager.get(server);
                ShipData ship = mgr.getShipByPilot(player.getUuid());
                if (ship == null) return;

                double throttleAmount = 0.05;
                float turnAmount = 1.5f;

                if ((controlFlags & 0x01) != 0) ship.applyThrottle(throttleAmount);
                if ((controlFlags & 0x02) != 0) ship.applyThrottle(-throttleAmount);
                if ((controlFlags & 0x04) != 0) ship.applyYaw(-turnAmount);
                if ((controlFlags & 0x08) != 0) ship.applyYaw(turnAmount);
                if ((controlFlags & 0x10) != 0) ship.applyPitch(turnAmount);
                if ((controlFlags & 0x20) != 0) ship.applyPitch(-turnAmount);
            });
        });
    }

    public static void sendShipStates(ServerPlayerEntity player, Collection<ShipData> ships) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(ships.size());
        for (ShipData ship : ships) {
            buf.writeString(ship.getName());
            Vec3d pos = ship.getSpacePos();
            buf.writeDouble(pos.x);
            buf.writeDouble(pos.y);
            buf.writeDouble(pos.z);
            buf.writeFloat(ship.getSpaceYaw());
            buf.writeFloat(ship.getSpacePitch());
            buf.writeString(ship.getDimensionKey().getValue().toString());
            BlockBox bb = ship.getBlockBounds();
            buf.writeInt(bb.getMinX()); buf.writeInt(bb.getMinY()); buf.writeInt(bb.getMinZ());
            buf.writeInt(bb.getMaxX()); buf.writeInt(bb.getMaxY()); buf.writeInt(bb.getMaxZ());
            buf.writeBlockPos(ship.getAnchor());
        }
        ServerPlayNetworking.send(player, SHIP_STATES_PACKET, buf);
    }

    /**
     * Sends ship blocks using the server-side cache stored in {@link ShipData}.
     * Falls back to a direct world scan when the cache is empty (e.g. first tick after
     * ship creation before the 100-tick refresh runs).  Either way the caller never
     * needs to worry about whether the ship dimension's chunks are loaded.
     */
    public static void sendShipBlocks(ServerPlayerEntity player, ShipData ship, ServerWorld fallbackWorld) {
        Map<BlockPos, BlockState> cached = ship.getCachedBlocks();

        List<BlockPos>   positions = new ArrayList<>();
        List<BlockState> states    = new ArrayList<>();

        if (!cached.isEmpty()) {
            positions.addAll(cached.keySet());
            states.addAll(cached.values());
        } else if (fallbackWorld != null) {
            // Cache not yet populated — read directly from the world this once.
            BlockBox bb = ship.getBlockBounds();
            for (int x = bb.getMinX(); x <= bb.getMaxX(); x++) {
                for (int y = bb.getMinY(); y <= bb.getMaxY(); y++) {
                    for (int z = bb.getMinZ(); z <= bb.getMaxZ(); z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        BlockState state = fallbackWorld.getBlockState(pos);
                        if (!state.isAir()) { positions.add(pos); states.add(state); }
                    }
                }
            }
        }

        if (positions.isEmpty()) return;

        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(ship.getName());
        buf.writeInt(positions.size());
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            buf.writeInt(pos.getX() - ship.getAnchor().getX());
            buf.writeInt(pos.getY() - ship.getAnchor().getY());
            buf.writeInt(pos.getZ() - ship.getAnchor().getZ());
            buf.writeInt(Block.getRawIdFromState(states.get(i)));
        }
        ServerPlayNetworking.send(player, SHIP_BLOCKS_PACKET, buf);
    }

    public static void sendShipEntities(ServerPlayerEntity player, String shipName,
                                         List<EntityInfo> entities) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(shipName);
        buf.writeInt(entities.size());
        for (EntityInfo e : entities) {
            buf.writeString(e.typeId);
            buf.writeFloat(e.relX); buf.writeFloat(e.relY); buf.writeFloat(e.relZ);
            buf.writeFloat(e.yaw);  buf.writeFloat(e.pitch);
            buf.writeBoolean(e.isPlayer);
            if (e.isPlayer) buf.writeString(e.playerName);
            buf.writeNbt(e.entityNbt);
        }
        ServerPlayNetworking.send(player, SHIP_ENTITIES_PACKET, buf);
    }

    public static void sendFullSync(ServerPlayerEntity player, ShipManager manager) {
        Collection<ShipData> all = manager.getAllShips();
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(all.size());
        for (ShipData ship : all) {
            buf.writeNbt(ship.toNbt());
        }
        ServerPlayNetworking.send(player, SHIP_FULL_SYNC_PACKET, buf);
    }

    public static void registerS2CReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(SHIP_STATES_PACKET, (client, handler, buf, responseSender) -> {
            int count = buf.readInt();
            List<ClientShipManager.ShipStateUpdate> updates = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ClientShipManager.ShipStateUpdate u = new ClientShipManager.ShipStateUpdate();
                u.name = buf.readString();
                u.x = buf.readDouble();
                u.y = buf.readDouble();
                u.z = buf.readDouble();
                u.yaw = buf.readFloat();
                u.pitch = buf.readFloat();
                u.dimensionId = buf.readString();
                u.bbMinX = buf.readInt(); u.bbMinY = buf.readInt(); u.bbMinZ = buf.readInt();
                u.bbMaxX = buf.readInt(); u.bbMaxY = buf.readInt(); u.bbMaxZ = buf.readInt();
                u.anchor = buf.readBlockPos();
                updates.add(u);
            }
            client.execute(() -> {
                for (ClientShipManager.ShipStateUpdate u : updates) {
                    ClientShipManager.INSTANCE.updateShipState(u);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SHIP_BLOCKS_PACKET, (client, handler, buf, responseSender) -> {
            String name = buf.readString();
            int count = buf.readInt();
            List<BlockPos> positions = new ArrayList<>();
            List<Integer> stateIds = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                positions.add(new BlockPos(buf.readInt(), buf.readInt(), buf.readInt()));
                stateIds.add(buf.readInt());
            }
            client.execute(() -> {
                ClientShipManager.INSTANCE.updateShipBlocks(name, positions, stateIds);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SHIP_ENTITIES_PACKET, (client, handler, buf, responseSender) -> {
            String name  = buf.readString();
            int    count = buf.readInt();
            List<ClientShipManager.EntitySnapshot> snapshots = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String  typeId   = buf.readString();
                float   rx       = buf.readFloat(), ry = buf.readFloat(), rz = buf.readFloat();
                float   yaw      = buf.readFloat(), pitch = buf.readFloat();
                boolean isPlayer = buf.readBoolean();
                String  pName    = isPlayer ? buf.readString() : null;
                net.minecraft.nbt.NbtCompound nbt = buf.readNbt();

                ClientShipManager.EntitySnapshot snap = new ClientShipManager.EntitySnapshot();
                snap.typeId      = typeId;
                snap.relPos      = new Vec3d(rx, ry, rz);
                snap.yaw         = yaw;
                snap.pitch       = pitch;
                snap.isPlayer    = isPlayer;
                snap.playerName  = pName;
                snap.nbt         = nbt;
                if (nbt != null && nbt.containsUuid("UUID")) {
                    snap.entityUuid = nbt.getUuid("UUID");
                }
                snapshots.add(snap);
            }
            client.execute(() -> ClientShipManager.INSTANCE.updateShipEntities(name, snapshots));
        });

        ClientPlayNetworking.registerGlobalReceiver(SHIP_ENTER_PACKET, (client, handler, buf, responseSender) -> {
            float fromPitch = buf.readFloat();
            // Set the flag immediately on the network thread so it's visible
            // BEFORE the vanilla PlayerRespawnS2CPacket creates DownloadingTerrainScreen.
            // Deferring via client.execute() causes a race where the screen renders
            // for 1-2 frames before the flag is set.
            SeamlessTransitionTracker.pendingShipEntry = true;
            client.execute(() -> {
                SeamlessTransitionTracker.startCameraAnimation(fromPitch);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SHIP_FULL_SYNC_PACKET, (client, handler, buf, responseSender) -> {
            int count = buf.readInt();
            List<net.minecraft.nbt.NbtCompound> nbts = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                nbts.add(buf.readNbt());
            }
            client.execute(() -> {
                // Clear all stale VBOs/meshes before populating from the fresh server state.
                ClientShipManager.INSTANCE.clear();
                for (var nbt : nbts) {
                    ShipData data = ShipData.fromNbt(nbt);
                    ClientShipManager.INSTANCE.addShipFromFullSync(data);
                }
            });
        });
    }

    /**
     * Sent S2C just before {@link ServerPlayerEntity#teleport} on a cross-ship dimension change.
     * The client sets {@link SeamlessTransitionTracker#pendingShipEntry} so the loading screen
     * is suppressed for the subsequent PlayerRespawnS2CPacket.
     */
    public static void sendShipEnterPacket(ServerPlayerEntity player, float fromPitch) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(fromPitch);
        ServerPlayNetworking.send(player, SHIP_ENTER_PACKET, buf);
    }

    public static void sendControlPacket(byte flags) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeByte(flags);
        ClientPlayNetworking.send(SHIP_CONTROL_PACKET, buf);
    }

    public static void sendAlignPacket(String targetShipName) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(targetShipName);
        ClientPlayNetworking.send(SHIP_ALIGN_PACKET, buf);
    }
}
