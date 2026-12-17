package com.whichonespink.rtg.workbench.diagnostics;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Clears a loaded sphere in batches so authors can inspect a single material in place.
 */
public final class Excavation {

    public static final int MAX_RADIUS = 128;
    private static final int BLOCKS_PER_TICK = 8192;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

    private Job active;

    public static void register(WorkbenchServerHooks hooks) {

        var excavation = new Excavation();
        hooks.commands(excavation::commands);
        hooks.endTick(excavation::tick);
        hooks.stopped(excavation::stop);
    }

    private void commands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext build,
                          Commands.CommandSelection selection) {

        dispatcher.register(Commands.literal("rtg")
            .then(Commands.literal("excavate").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                    .then(Commands.argument("keep", ResourceArgument.resource(build, Registries.BLOCK))
                        .executes(this::start)))));
    }

    private int start(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {

        var source = context.getSource();
        var player = source.getPlayerOrException();
        if (active != null) {
            source.sendFailure(Component.literal("An excavation is already running."));
            return 0;
        }

        int radius = IntegerArgumentType.getInteger(context, "radius");
        var keep = ResourceArgument.getResource(context, "keep", Registries.BLOCK);
        var job = new Job(player, radius, keep.value());
        if (!job.loaded()) {
            source.sendFailure(Component.literal("Load the entire excavation area or use a smaller radius."));
            return 0;
        }

        active = job;
        source.sendSystemMessage(Component.literal("Excavating " + radius + " blocks around "
            + job.centre.toShortString() + ", keeping " + keep.key().identifier() + ". Stay nearby."));
        return 1;
    }

    private void tick(MinecraftServer server) {

        if (active == null || active.level.getServer() != server) {
            return;
        }

        if (active.player.isRemoved() || active.player.level() != active.level || !active.loaded()) {
            active.report("Excavation stopped because the player or area left the loaded world.");
            active = null;
        }
        else if (active.advance()) {
            active.report("Excavation complete.");
            active = null;
        }
    }

    private void stop(MinecraftServer server) {

        active = null;
    }

    private static final class Job {

        private final ServerPlayer player;
        private final ServerLevel level;
        private final BlockPos centre;
        private final int radius;
        private final Block keep;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private int dx;
        private int dz;
        private int removed;
        private int preserved;

        Job(ServerPlayer player, int radius, Block keep) {

            this.player = player;
            level = player.level();
            centre = player.blockPosition().immutable();
            this.radius = radius;
            this.keep = keep;
            dx = -radius;
            dz = -radius;
        }

        private static int distanceToChunk(int coordinate, int chunk) {

            int start = chunk << 4;
            return coordinate - Math.clamp(coordinate, start, start + 15);
        }

        boolean loaded() {

            int x = centre.getX();
            int z = centre.getZ();
            for (int cx = (x - radius) >> 4; cx <= (x + radius) >> 4; cx++) {
                int nearestX = distanceToChunk(x, cx);
                for (int cz = (z - radius) >> 4; cz <= (z + radius) >> 4; cz++) {
                    int nearestZ = distanceToChunk(z, cz);
                    if (nearestX * nearestX + nearestZ * nearestZ <= radius * radius
                        && level.getChunkSource().getChunkNow(cx, cz) == null) {
                        return false;
                    }
                }
            }

            return true;
        }

        boolean advance() {

            int budget = BLOCKS_PER_TICK;
            while (dx <= radius && budget > 0) {
                int remaining = radius * radius - dx * dx - dz * dz;
                if (remaining >= 0) {
                    int height = (int) Math.sqrt(remaining);
                    int bottom = Math.max(level.getMinY(), centre.getY() - height);
                    int top = Math.min(level.getMaxY(), centre.getY() + height);
                    budget -= Math.max(1, top - bottom + 1);
                    for (int y = top; y >= bottom; y--) {
                        pos.set(centre.getX() + dx, y, centre.getZ() + dz);
                        var state = level.getBlockState(pos);
                        if (state.is(keep)) {
                            preserved++;
                        }
                        else if (!state.isAir() && level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS)) {
                            removed++;
                        }
                    }
                }

                dz++;
                if (dz > radius) {
                    dz = -radius;
                    dx++;
                }
            }

            return dx > radius;
        }

        void report(String message) {

            player.sendSystemMessage(Component.literal(message + " Removed " + removed + " blocks and kept "
                + preserved + " matching " + (preserved == 1 ? "block." : "blocks.")));
        }
    }
}
