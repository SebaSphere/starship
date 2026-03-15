package dev.sebastianb.starship.ship;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;

public class ShipData {
    private final String name;
    private final RegistryKey<World> dimensionKey;

    private Vec3d spacePos;
    private float spaceYaw;
    private float spacePitch;
    private Vec3d velocity;

    private BlockBox blockBounds;
    private BlockPos anchor;

    private UUID pilotUuid;
    private boolean isPiloted;

    private boolean dirty = true;

    private final Map<BlockPos, BlockState> cachedBlocks = new HashMap<>();

    public ShipData(String name) {
        this.name = name;
        this.dimensionKey = RegistryKey.of(
            RegistryKeys.WORLD,
            new Identifier("starship", "ship_" + name.toLowerCase())
        );
        this.spacePos = Vec3d.ZERO;
        this.spaceYaw = 0f;
        this.spacePitch = 0f;
        this.velocity = Vec3d.ZERO;
        this.anchor = new BlockPos(0, 64, 0);
        this.blockBounds = new BlockBox(-8, 60, -8, 8, 68, 8);
        this.pilotUuid = null;
        this.isPiloted = false;
    }

    public void applyThrottle(double forward) {
        double yawRad = Math.toRadians(spaceYaw);
        double pitchRad = Math.toRadians(spacePitch);
        double dx = -Math.sin(yawRad) * Math.cos(pitchRad) * forward;
        double dy = Math.sin(pitchRad) * forward;
        double dz = Math.cos(yawRad) * Math.cos(pitchRad) * forward;
        velocity = velocity.add(dx, dy, dz);
        double maxSpeed = 2.0;
        if (velocity.length() > maxSpeed) {
            velocity = velocity.normalize().multiply(maxSpeed);
        }
        dirty = true;
    }

    public void applyYaw(float deltaYaw) {
        this.spaceYaw = (this.spaceYaw + deltaYaw) % 360f;
        dirty = true;
    }

    public void applyPitch(float deltaPitch) {
        this.spacePitch = Math.max(-89f, Math.min(89f, this.spacePitch + deltaPitch));
        dirty = true;
    }

    public void tick() {
        if (velocity.lengthSquared() > 0.0001) {
            spacePos = spacePos.add(velocity);
            velocity = velocity.multiply(0.98);
            dirty = true;
        } else if (velocity.lengthSquared() > 0) {
            velocity = Vec3d.ZERO;
            dirty = true;
        }
    }

    public NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("name", name);
        nbt.putDouble("spacePosX", spacePos.x);
        nbt.putDouble("spacePosY", spacePos.y);
        nbt.putDouble("spacePosZ", spacePos.z);
        nbt.putFloat("spaceYaw", spaceYaw);
        nbt.putFloat("spacePitch", spacePitch);
        nbt.putDouble("velX", velocity.x);
        nbt.putDouble("velY", velocity.y);
        nbt.putDouble("velZ", velocity.z);
        nbt.putInt("anchorX", anchor.getX());
        nbt.putInt("anchorY", anchor.getY());
        nbt.putInt("anchorZ", anchor.getZ());
        nbt.putInt("bbMinX", blockBounds.getMinX());
        nbt.putInt("bbMinY", blockBounds.getMinY());
        nbt.putInt("bbMinZ", blockBounds.getMinZ());
        nbt.putInt("bbMaxX", blockBounds.getMaxX());
        nbt.putInt("bbMaxY", blockBounds.getMaxY());
        nbt.putInt("bbMaxZ", blockBounds.getMaxZ());
        nbt.putBoolean("isPiloted", isPiloted);
        if (pilotUuid != null) {
            nbt.putUuid("pilotUuid", pilotUuid);
        }
        return nbt;
    }

    public static ShipData fromNbt(NbtCompound nbt) {
        ShipData data = new ShipData(nbt.getString("name"));
        data.spacePos = new Vec3d(
            nbt.getDouble("spacePosX"),
            nbt.getDouble("spacePosY"),
            nbt.getDouble("spacePosZ")
        );
        data.spaceYaw = nbt.getFloat("spaceYaw");
        data.spacePitch = nbt.getFloat("spacePitch");
        data.velocity = new Vec3d(
            nbt.getDouble("velX"),
            nbt.getDouble("velY"),
            nbt.getDouble("velZ")
        );
        data.anchor = new BlockPos(
            nbt.getInt("anchorX"),
            nbt.getInt("anchorY"),
            nbt.getInt("anchorZ")
        );
        data.blockBounds = new BlockBox(
            nbt.getInt("bbMinX"), nbt.getInt("bbMinY"), nbt.getInt("bbMinZ"),
            nbt.getInt("bbMaxX"), nbt.getInt("bbMaxY"), nbt.getInt("bbMaxZ")
        );
        data.isPiloted = nbt.getBoolean("isPiloted");
        if (nbt.containsUuid("pilotUuid")) {
            data.pilotUuid = nbt.getUuid("pilotUuid");
        }
        return data;
    }

    public String getName() { return name; }
    public RegistryKey<World> getDimensionKey() { return dimensionKey; }
    public Vec3d getSpacePos() { return spacePos; }
    public void setSpacePos(Vec3d pos) { this.spacePos = pos; dirty = true; }
    public float getSpaceYaw() { return spaceYaw; }
    public void setSpaceYaw(float yaw) { this.spaceYaw = yaw; dirty = true; }
    public float getSpacePitch() { return spacePitch; }
    public void setSpacePitch(float pitch) { this.spacePitch = Math.max(-89f, Math.min(89f, pitch)); dirty = true; }
    public Vec3d getVelocity() { return velocity; }
    public BlockBox getBlockBounds() { return blockBounds; }
    public void setBlockBounds(BlockBox bb) { this.blockBounds = bb; dirty = true; }
    public BlockPos getAnchor() { return anchor; }
    public void setAnchor(BlockPos a) { this.anchor = a; dirty = true; }
    public UUID getPilotUuid() { return pilotUuid; }
    public void setPilotUuid(UUID uuid) { this.pilotUuid = uuid; dirty = true; }
    public boolean isPiloted() { return isPiloted; }
    public void setPiloted(boolean p) { this.isPiloted = p; dirty = true; }
    public boolean isDirty() { return dirty; }
    public void markClean() { dirty = false; }
    public void markDirty() { dirty = true; }

    public Map<BlockPos, BlockState> getCachedBlocks() { return Collections.unmodifiableMap(cachedBlocks); }

    /**
     * Flood-fills from the anchor block, jumping gaps up to 4 blocks,
     * collecting up to 2000 solid blocks. After the flood fill, scans
     * the bounding box for any solid blocks in enclosed spaces that the
     * flood fill missed. Updates {@link #blockBounds} to match.
     */
    public void refreshBlockCache(ServerWorld world) {
        cachedBlocks.clear();
        final int maxBlocks = 2000;
        final int gap = 4;

        BlockState anchorState = world.getBlockState(anchor);
        if (anchorState.isAir()) return;

        Queue<BlockPos> queue = new LinkedList<>();
        cachedBlocks.put(anchor, anchorState);
        queue.add(anchor);

        // Phase 1: Flood fill with gap jumping (Chebyshev distance <= gap)
        while (!queue.isEmpty() && cachedBlocks.size() < maxBlocks) {
            BlockPos current = queue.poll();
            for (int dx = -gap; dx <= gap; dx++) {
                for (int dy = -gap; dy <= gap; dy++) {
                    for (int dz = -gap; dz <= gap; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos neighbor = current.add(dx, dy, dz);
                        if (cachedBlocks.containsKey(neighbor)) continue;
                        BlockState state = world.getBlockState(neighbor);
                        if (!state.isAir()) {
                            cachedBlocks.put(neighbor, state);
                            queue.add(neighbor);
                            if (cachedBlocks.size() >= maxBlocks) { queue.clear(); break; }
                        }
                    }
                    if (cachedBlocks.size() >= maxBlocks) break;
                }
                if (cachedBlocks.size() >= maxBlocks) break;
            }
        }

        // Phase 2: Fill enclosed spaces — any solid block inside the bounding box
        // that the flood fill didn't reach (void dims have no stray blocks).
        if (cachedBlocks.size() < maxBlocks && !cachedBlocks.isEmpty()) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos pos : cachedBlocks.keySet()) {
                minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
                minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
                minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
            }
            for (int x = minX; x <= maxX && cachedBlocks.size() < maxBlocks; x++) {
                for (int y = minY; y <= maxY && cachedBlocks.size() < maxBlocks; y++) {
                    for (int z = minZ; z <= maxZ && cachedBlocks.size() < maxBlocks; z++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (cachedBlocks.containsKey(p)) continue;
                        BlockState st = world.getBlockState(p);
                        if (!st.isAir()) {
                            cachedBlocks.put(p, st);
                        }
                    }
                }
            }
        }

        // Update block bounds from discovered blocks
        if (!cachedBlocks.isEmpty()) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos pos : cachedBlocks.keySet()) {
                minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
                minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
                minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
            }
            blockBounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
            dirty = true;
        }
    }
}
