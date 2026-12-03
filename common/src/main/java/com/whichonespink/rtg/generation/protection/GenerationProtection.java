package com.whichonespink.rtg.generation.protection;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.WorldGenerationPolicies;

/**
 * Defines which generation calls qualify for RTG's protection policies.
 * Active means a complete-mode RTG biome source. Natural feature calls also require an overworld
 * WorldGenRegion, while natural structure checks use the dimension recorded by the structure scope.
 *
 * <p>The closeable structure scope restores the previous thread-local dimension. This distinguishes normal
 * chunk structure generation from direct placement calls. Individual hooks still apply their own config
 * switches and exposure tests. Disk suppression is selected here by feature ID.
 */
public final class GenerationProtection {

    public static final int MAX_CAVE_Y = 62;
    private static final ThreadLocal<ResourceKey<Level>> STRUCTURE_DIMENSION = new ThreadLocal<>();

    public static boolean natural(WorldGenLevel level, ChunkGenerator generator) {

        return level instanceof WorldGenRegion region && region.getLevel().dimension().equals(Level.OVERWORLD)
            && active(generator);
    }

    public static boolean naturalStructures(ChunkGenerator generator) {

        return Level.OVERWORLD.equals(STRUCTURE_DIMENSION.get()) && active(generator);
    }

    public static StructureScope structures(ResourceKey<Level> dimension) {

        return new StructureScope(dimension);
    }

    public static final class StructureScope implements AutoCloseable {

        private final ResourceKey<Level> previous;

        private StructureScope(ResourceKey<Level> dimension) {

            previous = STRUCTURE_DIMENSION.get();
            STRUCTURE_DIMENSION.set(dimension);
        }

        @Override
        public void close() {

            if (previous == null) {
                STRUCTURE_DIMENSION.remove();
            }
            else {
                STRUCTURE_DIMENSION.set(previous);
            }
        }
    }

    public static boolean active(ChunkGenerator generator) {

        return generator.getBiomeSource() instanceof RtgBiomeSource biomeSource && biomeSource.complete();
    }

    public static boolean suppressFeature(ChunkGenerator generator, Identifier id) {

        return active(generator) && id != null && id.getNamespace().equals("minecraft")
            && switch (id.getPath()) {
            case "disk_sand" -> WorldGenerationPolicies.get(generator).features().suppressSandDisks();
            case "disk_clay" -> WorldGenerationPolicies.get(generator).features().suppressClayDisks();
            case "disk_gravel" -> WorldGenerationPolicies.get(generator).features().suppressGravelDisks();
            default -> false;
        };
    }

    private GenerationProtection() {

    }
}
