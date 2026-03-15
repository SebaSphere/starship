package dev.sebastianb.starship.dimension;

import com.google.common.collect.ImmutableList;
import dev.sebastianb.starship.Starship;
import dev.sebastianb.starship.mixin.MinecraftServerAccessor;
import dev.sebastianb.starship.ship.ShipData;
import net.minecraft.registry.*;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.border.WorldBorderListener;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.dimension.DimensionTypes;
import net.minecraft.world.level.UnmodifiableLevelProperties;
import net.minecraft.world.level.ServerWorldProperties;

import java.util.Collection;
import java.util.Map;

public class DynamicDimensionManager {

    public static ServerWorld getOrCreateShipDimension(MinecraftServer server,
                                                        RegistryKey<World> dimKey) {
        ServerWorld existing = server.getWorld(dimKey);
        if (existing != null) {
            return existing;
        }

        Starship.LOGGER.info("Creating dynamic ship dimension: {}", dimKey.getValue());

        MinecraftServerAccessor accessor = (MinecraftServerAccessor) server;
        Map<RegistryKey<World>, ServerWorld> worldMap = accessor.starship_getWorlds();

        ServerWorld overworld = server.getOverworld();
        ServerWorldProperties overworldProps = (ServerWorldProperties) overworld.getLevelProperties();

        RegistryEntry.Reference<net.minecraft.world.dimension.DimensionType> dimTypeEntry =
            server.getRegistryManager()
                .get(RegistryKeys.DIMENSION_TYPE)
                .getEntry(DimensionTypes.THE_END)
                .orElseThrow();

        RegistryEntry<net.minecraft.world.biome.Biome> voidBiome = server.getRegistryManager()
            .get(RegistryKeys.BIOME)
            .getEntry(BiomeKeys.THE_VOID)
            .orElseThrow();

        VoidChunkGenerator chunkGen = new VoidChunkGenerator(voidBiome);

        DimensionOptions dimOptions = new DimensionOptions(dimTypeEntry, chunkGen);

        UnmodifiableLevelProperties derivedProps = new UnmodifiableLevelProperties(
            server.getSaveProperties(), overworldProps
        );

        ServerWorld newWorld = new ServerWorld(
            server,
            accessor.starship_getWorkerExecutor(),
            accessor.starship_getSession(),
            derivedProps,
            dimKey,
            dimOptions,
            accessor.starship_getWorldGenProgressListenerFactory().create(11),
            false,
            0L,
            ImmutableList.of(),
            false,
            null
        );

        overworld.getWorldBorder().addListener(
            new WorldBorderListener.WorldBorderSyncer(newWorld.getWorldBorder())
        );

        worldMap.put(dimKey, newWorld);

        Starship.LOGGER.info("Ship dimension {} created successfully", dimKey.getValue());
        return newWorld;
    }

    public static void removeShipDimension(MinecraftServer server,
                                            RegistryKey<World> dimKey) {
        MinecraftServerAccessor accessor = (MinecraftServerAccessor) server;
        Map<RegistryKey<World>, ServerWorld> worldMap = accessor.starship_getWorlds();
        ServerWorld world = worldMap.get(dimKey);
        if (world != null) {
            ServerWorld overworld = server.getOverworld();
            for (var player : world.getPlayers()) {
                player.teleport(overworld, 0, 100, 0, 0f, 0f);
            }
            try {
                world.close();
            } catch (Exception e) {
                Starship.LOGGER.error("Error closing ship dimension", e);
            }
            worldMap.remove(dimKey);
        }
    }

    public static void restoreAllDimensions(MinecraftServer server,
                                             Collection<ShipData> ships) {
        for (var ship : ships) {
            getOrCreateShipDimension(server, ship.getDimensionKey());
        }
    }
}
