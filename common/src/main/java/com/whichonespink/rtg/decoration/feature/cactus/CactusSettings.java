package com.whichonespink.rtg.decoration.feature.cactus;

import net.minecraft.resources.Identifier;

/**
 * Controls optional substrate conversion for cactus patches.
 *
 * <p>BrushOptions supplies these values to the cactus planner. The replacement soil is restricted to
 * sand or red sand, with red sand used when no identifier is supplied. Enabling conversion doesn't
 * bypass the planner's clearance and ground checks.
 */
public record CactusSettings(boolean convertSoil, String soil) {

    public CactusSettings {

        soil = soil == null ? "minecraft:red_sand" : soil;
        Identifier.parse(soil);
        if (!soil.equals("minecraft:sand") && !soil.equals("minecraft:red_sand")) {
            throw new IllegalArgumentException("Cactus soil must be sand");
        }
    }
}
