package dev.sebastianb.starship.client;

import dev.sebastianb.starship.network.ShipNetworking;
import dev.sebastianb.starship.ship.ShipData;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.*;
import java.util.UUID;

public class ClientShipManager {
    public static final ClientShipManager INSTANCE = new ClientShipManager();

    private final Map<String, ClientShipState> ships = new LinkedHashMap<>();

    private RegistryKey<World> localShipDimKey = null;
    private String localShipName = null;

    // -------------------------------------------------------------------------
    // Data classes
    // -------------------------------------------------------------------------

    /** Lightweight entity description received from the server for cross-stencil rendering. */
    public static class EntitySnapshot {
        public String      typeId;
        public UUID        entityUuid;               // from NBT — used to match across tick updates

        // Tick-boundary interpolation state (same pattern as ship posLerpSteps).
        public Vec3d       prevRelPos    = Vec3d.ZERO; // position at start of previous tick
        public Vec3d       relPos        = Vec3d.ZERO; // position at start of current tick
        public float       prevYaw,      prevPitch;
        public float       yaw,          pitch;

        // Pending values from the latest network packet, flushed at the next tick boundary.
        public Vec3d       pendingRelPos = Vec3d.ZERO;
        public float       pendingYaw,   pendingPitch;
        public boolean     hasPending    = false;

        public boolean     isPlayer;
        public String      playerName;
        public net.minecraft.nbt.NbtCompound nbt;        // full entity NBT for visual state
        public net.minecraft.entity.Entity   fakeEntity; // client-side fake entity (render thread only)
    }

    public static class ShipStateUpdate {
        public String name;
        public double x, y, z;
        public float yaw, pitch;
        public String dimensionId;
        public int bbMinX, bbMinY, bbMinZ, bbMaxX, bbMaxY, bbMaxZ;
        public BlockPos anchor;
    }

    public static class ClientShipState {
        public String name;

        // --- authoritative position from the server ---
        /** Latest confirmed position from a state packet. */
        public Vec3d spacePos  = Vec3d.ZERO;
        public float spaceYaw, spacePitch;

        // --- smooth render positions (MC entity-style interpolation) ---
        // The renderer lerps between prevRenderPos and renderPos using tickDelta.
        // Each client tick, renderPos steps 1/posLerpSteps of the way toward spacePos.
        public Vec3d prevRenderPos  = Vec3d.ZERO;
        public Vec3d renderPos      = Vec3d.ZERO;
        public float prevRenderYaw, prevRenderPitch;
        public float renderYaw,     renderPitch;
        public int   posLerpSteps   = 0;

        // --- pending state from the latest network packet ---
        public Vec3d  pendingSpacePos = Vec3d.ZERO;
        public float  pendingYaw, pendingPitch;
        public boolean hasPending = false;

        public RegistryKey<World> dimensionKey;
        public BlockBox blockBounds;
        public BlockPos anchor = BlockPos.ORIGIN;

        public Map<BlockPos, BlockState> blocks = new HashMap<>();
        public boolean blocksDirty = true;
        /** True when the hull AABB VBO needs to be rebuilt (e.g. blockBounds changed). */
        public boolean hullDirty = true;

        public ShipBlockMeshBuilder.ShipMesh mesh = null;

        /** Latest entity snapshots from the server, rendered inside the stencil clip. */
        public List<EntitySnapshot> entities = new ArrayList<>();
    }

    // -------------------------------------------------------------------------
    // Packet handlers
    // -------------------------------------------------------------------------

    /**
     * Called when a SHIP_STATES packet arrives (every tick while the ship moves).
     * Position goes into the pending buffer; the tick-boundary flush in StarshipClient
     * promotes it to current/prev so tickDelta stays meaningful.
     */
    public void updateShipState(ShipStateUpdate update) {
        ClientShipState state = ships.computeIfAbsent(update.name, k -> {
            ClientShipState s = new ClientShipState();
            s.name = k;
            return s;
        });

        // Buffer position — do NOT touch spacePos/prevSpacePos here.
        state.pendingSpacePos = new Vec3d(update.x, update.y, update.z);
        state.pendingYaw      = update.yaw;
        state.pendingPitch    = update.pitch;
        state.hasPending      = true;

        // Non-positional state updates immediately.
        state.dimensionKey = RegistryKey.of(RegistryKeys.WORLD, new Identifier(update.dimensionId));

        BlockBox newBounds = new BlockBox(
            update.bbMinX, update.bbMinY, update.bbMinZ,
            update.bbMaxX, update.bbMaxY, update.bbMaxZ
        );
        if (state.blockBounds == null
                || state.blockBounds.getMinX() != newBounds.getMinX()
                || state.blockBounds.getMinY() != newBounds.getMinY()
                || state.blockBounds.getMinZ() != newBounds.getMinZ()
                || state.blockBounds.getMaxX() != newBounds.getMaxX()
                || state.blockBounds.getMaxY() != newBounds.getMaxY()
                || state.blockBounds.getMaxZ() != newBounds.getMaxZ()) {
            state.hullDirty = true;
        }
        state.blockBounds = newBounds;
        state.anchor      = update.anchor;

        StarshipClient.registerSkyRenderer(state.dimensionKey);

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null) {
            RegistryKey<World> playerDim = client.world.getRegistryKey();
            if (playerDim.equals(state.dimensionKey)) {
                localShipDimKey = state.dimensionKey;
                localShipName   = state.name;
            }
        }
    }

    public void updateShipBlocks(String name, List<BlockPos> relativePositions,
                                  List<Integer> stateIds) {
        ClientShipState state = ships.computeIfAbsent(name, k -> {
            ClientShipState s = new ClientShipState();
            s.name = k;
            return s;
        });
        state.blocks.clear();
        for (int i = 0; i < relativePositions.size(); i++) {
            state.blocks.put(relativePositions.get(i), Block.getStateFromRawId(stateIds.get(i)));
        }
        state.blocksDirty = true;
        state.hullDirty   = true;  // hull AABB may need realignment after block change
    }

    /** Full sync on join — writes positions directly (no lerp needed, we just arrived). */
    public void addShipFromFullSync(ShipData data) {
        ClientShipState state = ships.computeIfAbsent(data.getName(), k -> {
            ClientShipState s = new ClientShipState();
            s.name = k;
            return s;
        });

        // Close any old VBOs before overwriting state with fresh server data.
        if (state.mesh != null) {
            state.mesh.close();
            state.mesh = null;
        }
        state.blocks.clear();
        state.entities.clear();

        state.spacePos        = data.getSpacePos();
        state.spaceYaw        = data.getSpaceYaw();
        state.spacePitch      = data.getSpacePitch();
        // Snap render position directly — no interpolation lag on join.
        state.renderPos       = data.getSpacePos();
        state.prevRenderPos   = data.getSpacePos();
        state.renderYaw       = data.getSpaceYaw();
        state.prevRenderYaw   = data.getSpaceYaw();
        state.renderPitch     = data.getSpacePitch();
        state.prevRenderPitch = data.getSpacePitch();
        state.posLerpSteps    = 0;
        state.hasPending      = false;

        state.dimensionKey  = data.getDimensionKey();
        state.blockBounds   = data.getBlockBounds();
        state.anchor        = data.getAnchor();
        state.blocksDirty   = true;
        state.hullDirty     = true;

        StarshipClient.registerSkyRenderer(state.dimensionKey);

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null) {
            RegistryKey<World> playerDim = client.world.getRegistryKey();
            if (playerDim.equals(state.dimensionKey)) {
                localShipDimKey = state.dimensionKey;
                localShipName   = state.name;
            }
        }
    }

    public void updateShipEntities(String name, List<EntitySnapshot> incoming) {
        ClientShipState state = ships.get(name);
        if (state == null) return;

        // Build a UUID → existing snapshot map so we can carry over fakeEntity and prev state.
        Map<UUID, EntitySnapshot> existingByUuid = new HashMap<>();
        for (EntitySnapshot snap : state.entities) {
            if (snap.entityUuid != null) existingByUuid.put(snap.entityUuid, snap);
        }

        List<EntitySnapshot> merged = new ArrayList<>(incoming.size());
        for (EntitySnapshot update : incoming) {
            EntitySnapshot existing = update.entityUuid != null
                    ? existingByUuid.get(update.entityUuid) : null;
            if (existing != null) {
                // Buffer — do NOT touch prev/current here. flushPendingStates() will advance
                // them at the tick boundary so tickDelta interpolates correctly.
                existing.pendingRelPos = update.relPos;
                existing.pendingYaw    = update.yaw;
                existing.pendingPitch  = update.pitch;
                existing.hasPending    = true;
                existing.nbt           = update.nbt;
                merged.add(existing);
            } else {
                // Brand-new entity — snap everything so there's no lerp artifact on frame 0.
                update.prevRelPos    = update.relPos;
                update.prevYaw       = update.yaw;
                update.prevPitch     = update.pitch;
                update.pendingRelPos = update.relPos;
                update.pendingYaw    = update.yaw;
                update.pendingPitch  = update.pitch;
                update.hasPending    = false;
                merged.add(update);
            }
        }
        state.entities = merged;
    }

    // -------------------------------------------------------------------------
    // Tick-boundary flush  (called from StarshipClient.START_CLIENT_TICK)
    // -------------------------------------------------------------------------

    /**
     * Called at START_CLIENT_TICK.  For each ship:
     *   1. Save the current render position as "previous" for sub-tick lerp.
     *   2. If a network packet arrived since the last tick, update the authoritative
     *      position and reset the step counter to 3 (matching MC entity interpolation).
     *   3. Step renderPos one tick's worth toward spacePos.
     *
     * With the server sending every 3 ticks and posLerpSteps=3, the client advances
     * renderPos by exactly (spacePos - renderPos)/steps each tick, producing smooth
     * linear motion.  tickDelta then sub-divides each step into per-frame lerps.
     */
    public void flushPendingStates() {
        for (ClientShipState state : ships.values()) {
            // 1. Snapshot current render position for sub-tick lerp.
            state.prevRenderPos   = state.renderPos;
            state.prevRenderYaw   = state.renderYaw;
            state.prevRenderPitch = state.renderPitch;

            // 2. Consume any pending packet.
            if (state.hasPending) {
                state.spacePos   = state.pendingSpacePos;
                state.spaceYaw   = state.pendingYaw;
                state.spacePitch = state.pendingPitch;
                state.posLerpSteps = 3;
                state.hasPending = false;
            }

            // 3. Flush pending entity positions at the tick boundary.
            for (EntitySnapshot snap : state.entities) {
                snap.prevRelPos = snap.relPos;
                snap.prevYaw    = snap.yaw;
                snap.prevPitch  = snap.pitch;
                if (snap.hasPending) {
                    snap.relPos    = snap.pendingRelPos;
                    snap.yaw       = snap.pendingYaw;
                    snap.pitch     = snap.pendingPitch;
                    snap.hasPending = false;
                }
            }

            // 4. Step renderPos toward spacePos.
            if (state.posLerpSteps > 0) {
                double f = 1.0 / state.posLerpSteps;

                state.renderPos = state.renderPos.add(
                    state.spacePos.subtract(state.renderPos).multiply(f)
                );

                float yawDiff = state.spaceYaw - state.renderYaw;
                while (yawDiff >  180f) yawDiff -= 360f;
                while (yawDiff < -180f) yawDiff += 360f;
                state.renderYaw   += yawDiff * (float) f;
                state.renderPitch += (state.spacePitch - state.renderPitch) * (float) f;

                state.posLerpSteps--;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Controls
    // -------------------------------------------------------------------------

    public void tickControls(MinecraftClient client) {
        if (client.currentScreen != null) return;

        byte flags = 0;
        if (StarshipClient.keyThrottleForward.isPressed()) flags |= 0x01;
        if (StarshipClient.keyThrottleBack.isPressed())    flags |= 0x02;
        if (StarshipClient.keyYawLeft.isPressed())          flags |= 0x04;
        if (StarshipClient.keyYawRight.isPressed())         flags |= 0x08;
        if (StarshipClient.keyPitchUp.isPressed())          flags |= 0x10;
        if (StarshipClient.keyPitchDown.isPressed())        flags |= 0x20;

        if (flags != 0) {
            ShipNetworking.sendControlPacket(flags);
        }
    }

    // -------------------------------------------------------------------------
    // Queries
    // -------------------------------------------------------------------------

    public Collection<ClientShipState> getRemoteShips() {
        List<ClientShipState> remote = new ArrayList<>();
        for (ClientShipState state : ships.values()) {
            if (!state.name.equals(localShipName)) {
                remote.add(state);
            }
        }
        return remote;
    }

    public ClientShipState getLocalShip() {
        if (localShipName == null) return null;
        return ships.get(localShipName);
    }

    public Map<String, ClientShipState> getAllShips() {
        return ships;
    }

    public void detectLocalShip(MinecraftClient client) {
        if (client.world == null) {
            localShipName   = null;
            localShipDimKey = null;
            return;
        }
        RegistryKey<World> playerDim = client.world.getRegistryKey();
        for (ClientShipState state : ships.values()) {
            if (state.dimensionKey != null && state.dimensionKey.equals(playerDim)) {
                localShipName   = state.name;
                localShipDimKey = state.dimensionKey;
                return;
            }
        }
        localShipName   = null;
        localShipDimKey = null;
    }

    /**
     * Returns the remote ship closest to the player's look direction, within 45°.
     * Uses the same world-space offset calculation as ShipWorldRenderer.
     */
    public ClientShipState getAimedRemoteShip(MinecraftClient client) {
        if (client.player == null) return null;
        ClientShipState localShip = getLocalShip();
        if (localShip == null) return null;

        Vec3d lookDir    = client.player.getRotationVec(1.0f);
        Vec3d cameraPos  = client.gameRenderer.getCamera().getPos();
        Vec3d localPos   = localShip.renderPos;

        ClientShipState best    = null;
        double          bestCos = Math.cos(Math.toRadians(45));

        for (ClientShipState remote : getRemoteShips()) {
            Vec3d offset = remote.spacePos.subtract(localPos).multiply(16.0);
            double rx = offset.x - cameraPos.x + localShip.anchor.getX();
            double ry = offset.y - cameraPos.y + localShip.anchor.getY();
            double rz = offset.z - cameraPos.z + localShip.anchor.getZ();

            double len = Math.sqrt(rx*rx + ry*ry + rz*rz);
            if (len < 0.001) continue;

            double cosAngle = lookDir.dotProduct(new Vec3d(rx/len, ry/len, rz/len));
            if (cosAngle > bestCos) {
                bestCos = cosAngle;
                best    = remote;
            }
        }
        return best;
    }

    public void clear() {
        for (ClientShipState state : ships.values()) {
            if (state.mesh != null) state.mesh.close();
        }
        ships.clear();
        localShipName   = null;
        localShipDimKey = null;
    }
}
