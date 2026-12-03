package com.whichonespink.rtg.workbench.map;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.Minecraft;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;

/**
 * Identifies the surface map or a horizontal underground biome slice.
 *
 * <p>Underground heights are aligned to the four-block biome grid and bounded to the supported
 * Overworld range. The slice also supplies cache identity, display colours and teleport height.</p>
 *
 * <p>A biome assignment doesn't say whether the sampled block is air or rock. Underground
 * colours therefore show biome regions rather than traversable cave space.</p>
 */
public record MapSlice(boolean underground, int y) {

    public static final MapSlice SURFACE = new MapSlice(false, 320);
    public static final int MIN_Y = -64;
    public static final int MAX_Y = 60;

    public MapSlice {

        if (underground && (y < MIN_Y || y > MAX_Y || Math.floorMod(y, 4) != 0)) {
            throw new IllegalArgumentException("Underground slice must use a quart-aligned Overworld height");
        }
    }

    public static MapSlice underground(int y) {

        return new MapSlice(true, Math.clamp(Math.floorDiv(y, 4) * 4, MIN_Y, MAX_Y));
    }

    public String cacheSuffix() {

        if (underground) {
            return ":underground-v1:" + y;
        }

        return "";
    }

    public int teleportY() {

        if (underground) {
            return y;
        }

        return 300;
    }

    public static Set<String> caves() {

        return caveCatalogue();
    }

    private static Set<String> caveCatalogue() {

        var result = new HashSet<>(Set.of("lush_caves", "dripstone_caves", "deep_dark", "sulfur_caves"));
        result.addAll(variants());
        return Set.copyOf(result);
    }

    private static Set<String> variants() {

        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null && server.overworld().getChunkSource().getGenerator().getBiomeSource()
            instanceof RtgBiomeSource source) {
            return source.placementDefinitions().definition("biome_relationships", BiomeRelationships.class)
                .group("underground_variants");
        }

        return BiomeRelationships.defaults().group("underground_variants");
    }

    public int colour(BiomeMapData map, int x, int z, MapTerrain.View view) {

        if (!underground) {
            return MapTerrain.colour(map, x, z, view);
        }

        return biomeColour(map.biome(x, z));
    }

    public int biomeColour(String biome) {

        if (!underground) {
            return BiomeMapData.colour(biome);
        }

        if (biome.equals("rtg:unmapped")) {
            return 0xFF161C19;
        }

        // Surface relief shading would imply cave geometry that this map does not measure.
        return switch (biome) {
            case "lush_caves" -> 0xFF69B657;
            case "dripstone_caves" -> 0xFFBE936C;
            case "deep_dark" -> 0xFF358D9A;
            case "sulfur_caves" -> 0xFFE1CA53;
            case "biomesoplenty:glowing_grotto" -> 0xFF9EE7C1;
            case "biomesoplenty:spider_nest" -> 0xFFD4B6DF;
            default -> otherColour(biome);
        };
    }

    private static int otherColour(String biome) {

        if (variants().contains(biome)) {
            return BiomeMapData.colour(biome);
        }

        return MapTerrain.shade(BiomeMapData.colour(biome), .22);
    }
}
