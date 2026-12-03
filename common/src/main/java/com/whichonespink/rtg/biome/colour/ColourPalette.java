package com.whichonespink.rtg.biome.colour;


/**
 * Resolves the authored palette together with server and local colour preferences.
 *
 * <p>Layer precedence is checked before scope. Any explicit local rule wins over the server layer, even when
 * the local rule is global and the server rule names a biome. Within each override layer, biome rules win
 * over mod and global defaults.
 *
 * <p>Native choices return a null colour for the caller to preserve. Global choices use the strongest explicit
 * global preference, and standard-water rules preserve water that has a different native colour. Grass
 * variation merges individual properties from the baseline through server and local overrides.
 */
public record ColourPalette(BiomeColourSettings baseline, ColourOverrides server, ColourOverrides local) {

    public BiomeColourSettings.Resolved resolve(String biome, BiomeColourSettings.Field field, int nativeWater) {

        String rule = local.rule(biome, field);
        String source = "Local / " + local.source(biome, field);
        if (rule == null) {
            rule = server.rule(biome, field);
            source = "Server / " + server.source(biome, field);
        }

        if (rule == null) {
            return baseline.resolve(biome, field, nativeWater);
        }

        if (rule.startsWith("#")) {
            return new BiomeColourSettings.Resolved(Integer.parseInt(rule.substring(1), 16), source);
        }

        if (rule.equals("NATIVE") || (rule.equals("STANDARD_WATER")
            && (nativeWater & 0xffffff) != BiomeColourSettings.STANDARD_WATER)) {
            return new BiomeColourSettings.Resolved(null, source + " / Native biome");
        }

        // GLOBAL and standard native water use the strongest explicit global preference.
        String global = local.global().colours().get(field.key());
        if (global == null) {
            global = server.global().colours().get(field.key());
        }

        if (global == null) {
            global = baseline.global().get(field.key());
        }

        Integer rgb = null;
        if (global != null && global.startsWith("#")) {
            rgb = Integer.parseInt(global.substring(1), 16);
        }

        return new BiomeColourSettings.Resolved(rgb, source + " / Global");
    }

    public BiomeColourSettings.Resolved resolveGlobal(BiomeColourSettings.Field field) {

        String value = local.global().colours().get(field.key());
        String source = "Local / Global defaults";
        if (value == null) {
            value = server.global().colours().get(field.key());
            source = "Server / Global defaults";
        }

        if (value == null) {
            value = baseline.global().get(field.key());
            source = "Palette / Global defaults";
        }

        Integer rgb = null;
        if (value != null && value.startsWith("#")) {
            rgb = Integer.parseInt(value.substring(1), 16);
        }

        return new BiomeColourSettings.Resolved(rgb, source);
    }

    public GrassVariation grass(String biome) {

        var inherited = baseline.grassVariation().get(biome);
        return local.grass(biome, server.grass(biome, inherited));
    }
}
