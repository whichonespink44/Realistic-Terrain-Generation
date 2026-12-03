package com.whichonespink.rtg;

import java.nio.file.Files;

import com.whichonespink.rtg.generation.GenerationPolicyFixture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.CaveFeatures;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.RootSystemFeature;
import net.minecraft.world.level.levelgen.feature.configurations.RootSystemConfiguration;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Checks exposed rooted-dirt suppression at the native azalea write site.
 *
 * <p>Runs every tree and marker switch combination against covered and uncovered ground, including the next random
 * value. The fixture restores the config file and reloads it after the checks.
 */
public final class AzaleaAirTest {

    public static void run(MinecraftServer server, WorldGenRegion region) throws Exception {

        var path = FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5");
        String saved = Files.readString(path);
        var level = server.overworld();
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
            .getOrThrow(CaveFeatures.ROOTED_AZALEA_TREE).value();
        var roots = (RootSystemConfiguration) feature.config();

        // Exercise the native write site intercepted by the mixin, with deterministic exposed/covered ground.
        var place = RootSystemFeature.class.getDeclaredMethod("placeRootedDirt", WorldGenLevel.class,
            RootSystemConfiguration.class, RandomSource.class, int.class, int.class, BlockPos.MutableBlockPos.class);
        place.setAccessible(true);
        Long expectedRandom = null;
        try {
            for (boolean treeOff : new boolean[]{false, true}) {
                for (boolean markerOff : new boolean[]{false, true}) {
                    Files.writeString(path, "{features:{suppress_azalea_tree_gen:" + treeOff
                        + ",suppress_azalea_marker:" + markerOff + "}}");
                    WorldgenConfig.load();
                    GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
                    for (int x = 48; x <= 63; x++) {
                        for (int z = 48; z <= 63; z++) {
                            level.setBlock(new BlockPos(x, 200, z), Blocks.STONE.defaultBlockState(), 2);
                            level.setBlock(new BlockPos(x, 201, z), x < 56 ? Blocks.AIR.defaultBlockState()
                                : Blocks.STONE.defaultBlockState(), 2);
                        }
                    }

                    var random = RandomSource.create(591);
                    place.invoke(null, region, roots, random, 56, 56, new BlockPos.MutableBlockPos(56, 200, 56));
                    long nextRandom = random.nextLong();
                    if (expectedRandom == null) {
                        expectedRandom = nextRandom;
                    }

                    require(nextRandom == expectedRandom, "Root write suppression preserves RNG consumption");
                    int exposed = 0;
                    int buried = 0;
                    for (int x = 48; x <= 63; x++) {
                        for (int z = 48; z <= 63; z++) {
                            if (region.getBlockState(new BlockPos(x, 200, z)).is(Blocks.ROOTED_DIRT)) {
                                if (x < 56) {
                                    exposed++;
                                }
                                else {
                                    buried++;
                                }
                            }
                        }
                    }

                    require(buried > 0, "Covered root replacements survive every switch combination");
                    require((exposed == 0) == (treeOff && markerOff),
                        "Only both enabled switches suppress roots below air");
                    System.out.println("AZALEA AIR PASS treeOff=" + treeOff + " markerOff=" + markerOff
                        + " exposed=" + exposed + " buried=" + buried);
                }
            }
        }
        finally {
            Files.writeString(path, saved);
            WorldgenConfig.load();
            GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
        }
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
