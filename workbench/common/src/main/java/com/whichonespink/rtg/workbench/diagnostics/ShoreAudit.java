package com.whichonespink.rtg.workbench.diagnostics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Compares predicted terrain and biome boundaries with loaded shoreline columns.
 *
 * <p>The rtgshoreaudit command samples a grid and a centre transect across several server ticks.
 * It writes CSV observations and groups of dry ocean or river samples under the debug directory.
 * Missing neighbouring chunks are reported as unloaded rather than requested for the audit.</p>
 */
public final class ShoreAudit {

    private static final int RADIUS = 64;
    private static final int STEP = 4;
    private static final int SIDE = 2 * RADIUS / STEP + 1;
    private static final int AREA = SIDE * SIDE;
    private static final int TOTAL = AREA + 2 * RADIUS + 1;
    private static Run active;

    public static void register(WorkbenchServerHooks hooks) {

        hooks.commands(ShoreAudit::register);
        hooks.endTick(ShoreAudit::tick);
        hooks.stopped(ShoreAudit::stop);
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                 CommandBuildContext build, Commands.CommandSelection selection) {

        dispatcher.register(
            Commands.literal("rtgshoreaudit").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("x", IntegerArgumentType.integer(-29999000, 29999000))
                    .then(Commands.argument("z", IntegerArgumentType.integer(-29999000, 29999000))
                        .executes(ShoreAudit::start))));
    }

    private static int start(CommandContext<CommandSourceStack> context) {

        var source = context.getSource();
        var level = source.getLevel();
        if (active != null || level != source.getServer().overworld()
            || !(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)
            || !GenerationIdentity.rtg(generator.generatorSettings())) {
            source.sendFailure(Component.literal("A shore audit requires an RTG Overworld and no other active audit."));
            return 0;
        }

        active = new Run(source, level, generator, IntegerArgumentType.getInteger(context, "x"),
            IntegerArgumentType.getInteger(context, "z"));
        source.sendSystemMessage(Component.literal("Shore audit started. Keep the area loaded until it finishes."));
        return 1;
    }

    private static void stop(MinecraftServer server) {

        active = null;
    }

    private static void tick(MinecraftServer server) {

        if (active == null) {
            return;
        }

        try {
            long sliceStart = System.nanoTime();
            for (int count = 0; count < 4 && active.index < TOTAL; count++) {
                active.sample();
                if (System.nanoTime() - sliceStart >= 4_000_000L) {
                    break;
                }
            }

            if (active.index == TOTAL) {
                active.finish();
                active = null;
            }
        }
        catch (Exception failure) {
            active.source.sendFailure(Component.literal("Shore audit failed: " + failure.getMessage()));
            Rtg.LOGGER.error("Shore audit failed", failure);
            active = null;
        }
    }

    private static final class Run {

        private final CommandSourceStack source;
        private final ServerLevel level;
        private final NoiseBasedChunkGenerator generator;
        private final int centerX;
        private final int centerZ;
        private final String[] flags = new String[AREA];
        private final List<String> rows = new ArrayList<>();
        private int index;
        private int missing;

        Run(CommandSourceStack source, ServerLevel level, NoiseBasedChunkGenerator generator, int x, int z) {

            this.source = source;
            this.level = level;
            this.generator = generator;
            centerX = x;
            centerZ = z;
            rows.add("series,x,z,quart_x,quart_z,nominal_quart,nominal_column,base_top_quart,base_top_column,"
                + "observed_top_y,top_block,biome_at_top,stored_quart_biome,flag");
        }

        private double nominal(int x, int z) {

            var depth = level.getChunkSource().randomState().sampler().depth();
            return 128 + 128 * depth.compute(new DensityFunction.SinglePointContext(x, 128, z));
        }

        private int base(int x, int z) {

            return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level,
                level.getChunkSource().randomState()) - 1;
        }

        private void sample() {

            int i = index++;
            boolean grid = i < AREA;
            int x = centerX - RADIUS + (grid ? i % SIDE * STEP : i - AREA);
            int z = grid ? centerZ - RADIUS + i / SIDE * STEP : centerZ;
            String series = grid ? "grid" : "transect";
            var chunks = level.getChunkSource();
            var chunk = chunks.getChunkNow(x >> 4, z >> 4);

            // Block biome lookup can consult neighbouring quart cells. Never request missing chunks.
            for (int cx = (x - 4) >> 4; cx <= (x + 4) >> 4; cx++) {
                for (int cz = (z - 4) >> 4; cz <= (z + 4) >> 4; cz++) {
                    if (chunks.getChunkNow(cx, cz) == null) {
                        rows.add(series + "," + x + "," + z + ",,,,,,,,,,,unloaded");
                        missing++;
                        return;
                    }
                }
            }

            int qx = QuartPos.toBlock(QuartPos.fromBlock(x));
            int qz = QuartPos.toBlock(QuartPos.fromBlock(z));
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
            var pos = new BlockPos(x, y, z);
            var block = chunk.getBlockState(pos);
            String id = level.getBiome(pos).unwrapKey().orElseThrow().identifier().toString();
            String stored = chunk.getNoiseBiome(x >> 2, y >> 2,
                z >> 2).unwrapKey().orElseThrow().identifier().toString();
            String flag = "";
            boolean ground = block.is(BlockTags.DIRT) || block.is(BlockTags.SAND) || block.is(Blocks.GRAVEL)
                || block.is(Blocks.STONE) || block.is(Blocks.CLAY) || block.is(Blocks.MUDDY_MANGROVE_ROOTS);
            if (ground && block.getFluidState().isEmpty() && chunk.getBlockState(
                pos.above()).getFluidState().isEmpty()) {
                if (id.startsWith("minecraft:") && id.endsWith("ocean")) {
                    flag = "dry_ocean";
                }
                else if (id.equals("minecraft:river") || id.equals("minecraft:frozen_river")) {
                    flag = "dry_river";
                }
            }

            if (grid && !flag.isEmpty()) {
                flags[i] = flag;
            }

            int baseColumn = base(x, z);
            int baseQuart = x == qx && z == qz ? baseColumn : base(qx, qz);
            rows.add(String.format(Locale.ROOT, "%s,%d,%d,%d,%d,%.5f,%.5f,%d,%d,%d,%s,%s,%s,%s", series, x, z,
                qx, qz, nominal(qx, qz), nominal(x, z), baseQuart, baseColumn, y,
                BuiltInRegistries.BLOCK.getKey(block.getBlock()), id, stored, flag));
        }

        private void finish() throws IOException {

            Path dir = Path.of("debug", "rtg-shore-audits");
            Files.createDirectories(dir);
            Path file = Files.createTempFile(dir, level.getSeed() + "_" + centerX + "_" + centerZ + "_", ".csv");
            Files.write(file, rows);
            List<String> groups = new ArrayList<>();
            for (int i = 0; i < AREA; i++) {
                String kind = flags[i];
                if (kind == null) {
                    continue;
                }

                int size = 0;
                ArrayDeque<Integer> queue = new ArrayDeque<>();
                queue.add(i);
                flags[i] = null;
                while (!queue.isEmpty()) {
                    int cell = queue.remove();
                    size++;
                    if (cell % SIDE > 0) {
                        visit(queue, cell - 1, kind);
                    }

                    if (cell % SIDE < SIDE - 1) {
                        visit(queue, cell + 1, kind);
                    }

                    visit(queue, cell - SIDE, kind);
                    visit(queue, cell + SIDE, kind);
                }

                groups.add(kind + " samples=" + size + " first_x=" + (centerX - RADIUS + i % SIDE * STEP)
                    + " first_z=" + (centerZ - RADIUS + i / SIDE * STEP));
            }

            Files.writeString(Path.of(file + ".txt"), "Grid spacing 4; connected by shared side. Unloaded rows: "
                + missing + "/" + TOTAL + System.lineSeparator() + String.join(System.lineSeparator(), groups));
            source.sendSystemMessage(Component.literal("Shore audit: " + groups.size() + " groups, " + missing
                + " unloaded rows. " + file));
        }

        private void visit(ArrayDeque<Integer> queue, int i, String kind) {

            if (i >= 0 && i < AREA && kind.equals(flags[i])) {
                flags[i] = null;
                queue.add(i);
            }
        }
    }
}
