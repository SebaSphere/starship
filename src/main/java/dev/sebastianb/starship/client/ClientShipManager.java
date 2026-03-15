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

public class ClientShipManager {
    public static final ClientShipManager INSTANCE = new ClientShipManager();

    private final Map<String, ClientShipState> ships = new LinkedHashMap<>();

    private RegistryKey<World> localShipDimKey = null;
    private String localShipName = null;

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
        public Vec3d spacePos = Vec3d.ZERO;
        public Vec3d prevSpacePos = Vec3d.ZERO;
        public float spaceYaw, spacePitch;
        public float prevSpaceYaw, prevSpacePitch;
        public RegistryKey<World> dimensionKey;
        public BlockBox blockBounds;
        public BlockPos anchor = BlockPos.ORIGIN;

        public Map<BlockPos, BlockState> blocks = new HashMap<>();
        public boolean blocksDirty = true;

        public ShipBlockMeshBuilder.ShipMesh mesh = null;
    }

    public void updateShipState(ShipStateUpdate update) {
        ClientShipState state = ships.computeIfAbsent(update.name, k -> {
            ClientShipState s = new ClientShipState();
            s.name = k;
            return s;
        });

        state.prevSpacePos = state.spacePos;
        state.prevSpaceYaw = state.spaceYaw;
        state.prevSpacePitch = state.spacePitch;

        state.spacePos = new Vec3d(update.x, update.y, update.z);
        state.spaceYaw = update.yaw;
        state.spacePitch = update.pitch;
        state.dimensionKey = RegistryKey.of(RegistryKeys.WORLD,
            new Identifier(update.dimensionId));
        state.blockBounds = new BlockBox(
            update.bbMinX, update.bbMinY, update.bbMinZ,
            update.bbMaxX, update.bbMaxY, update.bbMaxZ
        );
        state.anchor = update.anchor;

        StarshipClient.registerSkyRenderer(state.dimensionKey);

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null) {
            RegistryKey<World> playerDim = client.world.getRegistryKey();
            if (playerDim.equals(state.dimensionKey)) {
                localShipDimKey = state.dimensionKey;
                localShipName = state.name;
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
            BlockState blockState = Block.getStateFromRawId(stateIds.get(i));
            state.blocks.put(relativePositions.get(i), blockState);
        }
        state.blocksDirty = true;
    }

    public void addShipFromFullSync(ShipData data) {
        ClientShipState state = ships.computeIfAbsent(data.getName(), k -> {
            ClientShipState s = new ClientShipState();
            s.name = k;
            return s;
        });

        state.spacePos = data.getSpacePos();
        state.prevSpacePos = data.getSpacePos();
        state.spaceYaw = data.getSpaceYaw();
        state.spacePitch = data.getSpacePitch();
        state.prevSpaceYaw = data.getSpaceYaw();
        state.prevSpacePitch = data.getSpacePitch();
        state.dimensionKey = data.getDimensionKey();
        state.blockBounds = data.getBlockBounds();
        state.anchor = data.getAnchor();

        StarshipClient.registerSkyRenderer(state.dimensionKey);

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null) {
            RegistryKey<World> playerDim = client.world.getRegistryKey();
            if (playerDim.equals(state.dimensionKey)) {
                localShipDimKey = state.dimensionKey;
                localShipName = state.name;
            }
        }
    }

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
            localShipName = null;
            localShipDimKey = null;
            return;
        }
        RegistryKey<World> playerDim = client.world.getRegistryKey();
        for (ClientShipState state : ships.values()) {
            if (state.dimensionKey != null && state.dimensionKey.equals(playerDim)) {
                localShipName = state.name;
                localShipDimKey = state.dimensionKey;
                return;
            }
        }
        localShipName = null;
        localShipDimKey = null;
    }

    public void clear() {
        for (ClientShipState state : ships.values()) {
            if (state.mesh != null) {
                state.mesh.close();
            }
        }
        ships.clear();
        localShipName = null;
        localShipDimKey = null;
    }
}
