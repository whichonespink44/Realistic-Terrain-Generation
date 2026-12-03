package com.whichonespink.rtg.workbench.nursery;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Builds and records repeatable tree specimens in the dedicated flat nursery world.
 *
 * <p>On startup it reuses an existing report or generates specimens from the applied nursery
 * settings, preparing the required habitat and recording failures individually. The report retains
 * each specimen's seed, position and generation result for inspection.</p>
 *
 * <p>Nursery lifecycle hooks set stable viewing conditions and position first-time visitors.
 * Normal RTG worlds don't run this specimen setup.</p>
 */
public final class TreeNursery {

    public record Specimen(int number, int x, int y, int z, int height, long seed, boolean success, String reason,
                           int blocks) {

    }

    public record Report(NurserySettings settings, List<Specimen> specimens) {

    }

    private static final JsonDocumentFile<Report> REPORT = new JsonDocumentFile<>(Report.class, 65536);
    public static volatile Report current;

    public static boolean isWorld(ServerLevel level) {

        return level != null && level.getChunkSource().getGenerator() instanceof FlatLevelSource
            && level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream().anyMatch(
            h -> h.unwrapKey().map(k -> k.identifier().equals(Rtg.id("tree_nursery"))).orElse(false));
    }

    public static void register(WorkbenchServerHooks hooks) {

        hooks.started(TreeNursery::started);
        hooks.stopped(TreeNursery::stopped);
        hooks.playerJoined(TreeNursery::joined);
    }

    private static void started(MinecraftServer server) {

        var level = server.overworld();
        if (!isWorld(level)) {
            return;
        }

        try {
            var root = server.getWorldPath(LevelResource.ROOT);
            var path = root.resolve("rtg-workbench/nursery-results.json");
            var tuning = NurseryStore.applied(root, level.getSeed());
            for (String command : List.of("gamerule minecraft:advance_time false", "time set minecraft:noon",
                "gamerule minecraft:advance_weather false", "weather clear")) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    command);
            }

            if (Files.exists(path)) {
                current = REPORT.read(path);
                return;
            }

            NurseryStore.install(root, tuning);
            var specimens = new ArrayList<Specimen>();
            for (int i = 0; i < NurserySettings.COUNT; i++) {
                var p = new BlockPos(8 + i * tuning.effectiveSpacing(), 64, 8);
                for (int cx = Math.floorDiv(p.getX() - tuning.radius(), 16); cx <= Math.floorDiv(
                    p.getX() + tuning.radius(), 16); cx++) {
                    for (int cz = Math.floorDiv(p.getZ() - tuning.radius(), 16); cz <= Math.floorDiv(
                        p.getZ() + tuning.radius(), 16); cz++) {
                        level.getChunk(cx, cz);
                    }
                }

                prepareHabitat(level, p, tuning.tree());
                int height = tuning.height(level.getSeed(), i);
                long seed = tuning.specimenSeed(level.getSeed(), i);
                TreeType.Result result;
                try {
                    result = tuning.tree().generateNursery(level, p, tuning.palette(), height, tuning.trunkShare(),
                        new Random(seed), tuning.leavesEnabled(), tuning.slender());
                }
                catch (Exception e) {
                    Rtg.LOGGER.error("Nursery specimen {} failed", i + 1, e);
                    result = new TreeType.Result(false, e.getClass().getSimpleName(), 0);
                }

                specimens.add(
                    new Specimen(i + 1, p.getX(), p.getY(), p.getZ(), height, seed, result.success(), result.reason(),
                        result.blocks()));
                level.setBlock(new BlockPos(p.getX(), 63, 26), BuiltInRegistries.BLOCK.getValue(
                    Identifier.withDefaultNamespace(
                        result.success() ? "light_blue_concrete" : "red_concrete")).defaultBlockState(), 2);
            }

            current = new Report(tuning, List.copyOf(specimens));
            REPORT.write(path, current);
            Rtg.LOGGER.info("Nursery {}: {}/20 generated", tuning.tree(),
                specimens.stream().filter(Specimen::success).count());
        }
        catch (Exception e) {
            throw new IllegalStateException("Cannot prepare Tree Nursery", e);
        }
    }

    private static void stopped(MinecraftServer server) {

        if (isWorld(server.overworld())) {
            current = null;
        }
    }

    private static void joined(ServerPlayer player) {

        if (!isWorld(player.level()) || player.entityTags().contains("rtg_nursery_visited")) {
            return;
        }

        player.addTag("rtg_nursery_visited");
        player.setGameMode(GameType.CREATIVE);
        view(player, 0);
    }

    public static void prepareHabitat(ServerLevel level, BlockPos origin, TreeType tree) {

        if (tree == TreeType.SALIX_MYRTILLOIDES) {

            // A shallow corner pool is within the legacy water search, clear of the buttress roots.
            for (int x = 2; x <= 3; x++) {
                for (int z = 2; z <= 3; z++) {
                    level.setBlock(origin.offset(x, -2, z), Blocks.DIRT.defaultBlockState(), 2);
                    level.setBlock(origin.offset(x, -1, z), Blocks.WATER.defaultBlockState(), 2);
                }
            }
        }
    }

    public static void view(ServerPlayer player, int slot) {

        if (!isWorld(player.level()) || current == null) {
            return;
        }

        var specimen = current.specimens().get(Math.clamp(slot, 0, current.specimens().size() - 1));
        double eye = specimen.y() + Math.max(6, specimen.height() * .6);
        player.teleportTo(player.level(), specimen.x() + .5, eye,
            Math.max(40.5, specimen.z() + current.settings().radius() + 18.5), Set.of(), 180, 18, false);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
    }

    private TreeNursery() {

    }
}
