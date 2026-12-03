package com.whichonespink.rtg.workbench.platform;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Registers synchronous authoring callbacks at their existing server lifecycle phases.
 * Starting runs before level initialization, and endTick runs after the server tick.
 * Stopping and stopped are distinct phases. Registration order is preserved within each phase.
 */
public interface WorkbenchServerHooks {

    void commands(CommandRegistration callback);

    void playerJoined(Consumer<ServerPlayer> callback);

    /**
     * Receives each command dispatcher as it's built, including resource reloads.
     */
    interface CommandRegistration {

        void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext build,
                      Commands.CommandSelection selection);
    }

    void starting(Consumer<MinecraftServer> callback);

    void started(Consumer<MinecraftServer> callback);

    void stopping(Consumer<MinecraftServer> callback);

    void stopped(Consumer<MinecraftServer> callback);

    void endTick(Consumer<MinecraftServer> callback);

    void chunkLoaded(BiConsumer<ServerLevel, LevelChunk> callback);

    void chunkUnloaded(BiConsumer<ServerLevel, LevelChunk> callback);
}
