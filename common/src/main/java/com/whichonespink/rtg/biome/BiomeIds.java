package com.whichonespink.rtg.biome;

/**
 * Adds the Minecraft namespace to biome names that don't already have a namespace.
 *
 * <p>Configuration, authoring and placement code use this to turn names such as plains into
 * minecraft:plains while leaving modded IDs intact. It doesn't validate identifier syntax, trim input,
 * change case or check that the biome exists in a registry.
 */
public final class BiomeIds {

    public static String canonical(String id) {

        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    private BiomeIds() {

    }
}
