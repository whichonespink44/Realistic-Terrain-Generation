package com.whichonespink.rtg.generation;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.GenerationPolicies;

import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * Replaces only controlled test snapshots to exercise policy combinations without restarting a server.
 */
public final class GenerationPolicyFixture {

    private GenerationPolicyFixture() {

    }

    public static void capture(ChunkGenerator generator) {

        if (generator.getBiomeSource() instanceof RtgBiomeSource source) {
            try {
                var field = RtgBiomeSource.class.getDeclaredField("generationPolicies");
                field.setAccessible(true);
                field.set(source, GenerationPolicies.fromDefaults(WorldgenConfig.current()));
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }
        }
    }
}
