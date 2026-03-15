# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build Commands

```bash
./gradlew build          # Compile and package the mod JAR
./gradlew runClient      # Launch Minecraft client with mod loaded
./gradlew runServer      # Launch dedicated server with mod loaded
```

There are no unit tests. Testing is done by running the client/server.

## Architecture Overview

This is a **Fabric mod for Minecraft 1.20.1** that implements a spaceship piloting system. Players can pilot ship structures that move through 3D space in custom void dimensions.

### Data Flow

```
Client Input (keybindings)
  → C2S SHIP_CONTROL_PACKET
    → ShipData.applyThrottle/applyYaw/applyPitch (server)
      → ShipManager.tick() marks ship dirty
        → S2C SHIP_STATES_PACKET to all players
          → ClientShipManager updates state
            → ShipWorldRenderer interpolates + renders
```

### Server Side

- **`ShipData`** — Mutable state container for one ship: position (`spacePos`), orientation (`spaceYaw`, `spacePitch`), velocity, block bounds, and pilot UUID. Physics runs here (`tick()` applies 0.98 velocity decay; `applyThrottle()` caps speed at 2.0). Uses a `dirty` flag to track changes needing sync.
- **`ShipManager`** — `PersistentState` subclass that owns the `Map<String, ShipData>` for all ships. Called every server tick: runs physics, broadcasts dirty ships via `ShipNetworking`, and writes to disk every 20 ticks.
- **`ShipCommands`** — Admin commands (`/ship create|delete|tp|pilot|list|...`), requires permission level 2.
- **`Starship`** — `ModInitializer` entry point: registers the void chunk generator, alignment tool item, S2C/C2S packet receivers, and the server tick callback.

### Client Side

- **`ClientShipManager`** — Caches remote ship states received from the server. Stores current and previous-frame position/rotation for interpolation. Identifies the "local ship" (the one the player is currently inside) by dimension key. `tickControls()` polls the 6 keybindings and sends `SHIP_CONTROL_PACKET`.
- **`StarshipClient`** — `ClientModInitializer`: registers keybindings (arrow keys + R/F for pitch), S2C packet receivers, HUD renderer, and per-dimension sky renderer.
- **`ShipWorldRenderer`** — Renders remote ships in world space. Space coords → world coords via `× 16.0` scale, lerped between frames using `tickDelta`. Alpha fades from 1.0 to 0.0 between 300–500 blocks. Uses `position-color-texlight` shader with the block texture atlas.
- **`ShipBlockMeshBuilder`** — Converts `Map<BlockPos, BlockState>` geometry into a `VertexBuffer` (`ShipMesh`).

### Network Packets (defined in `ShipNetworking`)

| Direction | Packet | Content | When |
|-----------|--------|---------|------|
| S2C | `SHIP_STATES_PACKET` | name, spacePos, yaw, pitch, dimensionId, blockBounds, anchor | Every tick for dirty ships |
| S2C | `SHIP_BLOCKS_PACKET` | ship name, list of (BlockPos, blockStateId) | Every 20 ticks for ships within 500 blocks |
| S2C | `SHIP_FULL_SYNC_PACKET` | complete NBT for all ships | On player join |
| C2S | `SHIP_CONTROL_PACKET` | 6 bit flags (forward, back, yaw L/R, pitch U/D) | Each tick while piloting |
| C2S | `SHIP_ALIGN_PACKET` | target ship name | On alignment tool use |

### Dimensions

Each ship lives in its own void dimension created at runtime by `DynamicDimensionManager`. `VoidChunkGenerator` (registered as `starship:void`) produces empty worlds. The dimension's registry key is stored in `ShipData.dimensionKey`.

### Mixins

Mixins are in `src/main/java/dev/sebastianb/starship/mixin/`. They hook into `GameRenderer` (render pipeline injection), `MinecraftServer`/`ServerWorld` (lifecycle), `Window`/`Framebuffer` (framebuffer access), and use accessor patterns (`WorldRendererAccessor`, `MinecraftServerAccessor`) to expose private fields.

## Key Constants

- Max ship speed: `2.0` units/tick (`ShipData.applyThrottle`)
- Velocity decay: `0.98` per tick
- Turn rate: `1.5°` per tick
- Throttle delta: `0.05` per tick
- Space-to-world scale: `16.0` (1 space unit = 16 blocks)
- Block sync radius: `500` space units
- Render alpha fade: 300–500 blocks
