package dev.sebastianb.starship.mixin;

import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldGenerationProgressListenerFactory;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import net.minecraft.world.level.storage.LevelStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.concurrent.Executor;

@Mixin(MinecraftServer.class)
public interface MinecraftServerAccessor {

    @Accessor("worlds")
    Map<RegistryKey<World>, ServerWorld> starship_getWorlds();

    @Accessor("session")
    LevelStorage.Session starship_getSession();

    @Accessor("worldGenerationProgressListenerFactory")
    WorldGenerationProgressListenerFactory starship_getWorldGenProgressListenerFactory();

    @Accessor("workerExecutor")
    Executor starship_getWorkerExecutor();
}
