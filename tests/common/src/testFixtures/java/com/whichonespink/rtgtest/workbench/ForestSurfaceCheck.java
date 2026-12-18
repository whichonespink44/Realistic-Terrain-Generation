package com.whichonespink.rtgtest.workbench;

import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceRuntime;

/**
 * Checks a newly generated surface before neighbouring decorations can cover it.
 */
public record ForestSurfaceCheck(MinecraftServer server) implements Supplier<Integer> {

    private static final String BIOME = "minecraft:forest";
    private static final String RULE = "rtg:test/forest_marker";

    public static GenerationSettings withMarker(GenerationSettings settings) {

        var marker = new SurfaceBook.Rule(RULE, true, "minecraft:honeycomb_block", List.of("minecraft:grass_block"),
            40, 6, 0, -1, -1, SurfaceBook.Selection.ABOVE);
        var surface = settings.surface();
        return settings.withSurface(surface.ground(surface.ground().with(BIOME, List.of(marker))));
    }

    @Override
    public Integer get() {

        var level = server.overworld();
        var generator = level.getChunkSource().getGenerator();
        var rules = SurfaceRuntime.book(level, generator).activeRules(BIOME);
        if (rules.size() != 1 || !RULE.equals(rules.getFirst().id())) {
            throw new AssertionError("Forest marker missing from the reopened surface rules");
        }

        var source = generator.getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        var random = new Random(362);
        int candidates = 0;
        for (int i = 0; i < 65000 && candidates < 8; i++) {
            int x = random.nextInt(3072) - 1536;
            int z = random.nextInt(3072) - 1536;
            if (!source.getNoiseBiome(x * 4 + 2, 20, z * 4 + 2, sampler).is(Biomes.FOREST)) {
                continue;
            }

            candidates++;
            var chunk = level.getChunk(x, z, ChunkStatus.SURFACE, true);
            int markers = countMarkers(chunk);
            if (markers > 0) {
                System.out.println("Forest surface check at " + chunk.getPos() + " found " + markers + " markers");
                return markers;
            }
        }

        throw new AssertionError("No Forest markers found in " + candidates + " candidate chunks");
    }

    private static int countMarkers(ChunkAccess chunk) {

        int markers = 0;
        var pos = new BlockPos.MutableBlockPos();
        var origin = chunk.getPos();
        for (int x = origin.getMinBlockX(); x <= origin.getMaxBlockX(); x++) {
            for (int z = origin.getMinBlockZ(); z <= origin.getMaxBlockZ(); z++) {
                for (int y = chunk.getMinY(); y <= chunk.getMaxY(); y++) {
                    if (chunk.getBlockState(pos.set(x, y, z)).is(Blocks.HONEYCOMB_BLOCK)) {
                        markers++;
                    }
                }
            }
        }

        return markers;
    }
}
