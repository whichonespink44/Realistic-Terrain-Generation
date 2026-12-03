package com.whichonespink.rtg.biome.placement;

/**
 * A biome candidate passed between placement stages, with its geographic family and the reason it was chosen.
 * The family guides later refinements and the reason supports diagnostics. The biome name hasn't been resolved
 * to a registry entry here. Registry lookup and exclusions belong to the biome source.
 */
public record BiomeChoice(String biome, String family, String reason) {

    public String familyName() {

        return switch (family) {
            case "L" -> "Gentle lowlands";
            case "U" -> "Rolling uplands";
            case "H" -> "Rugged hills";
            case "M" -> "Mountain ranges";
            case "P" -> "Plateaus and mesas";
            case "D" -> "Arid lowlands";
            case "W" -> "Wetlands";
            case "R" -> "River valleys";
            case "C" -> "Coastal margins";
            case "S" -> "Ocean shelves";
            case "O" -> "Deep ocean basins";
            case "I" -> "Offshore islands";
            case "V" -> "Underground";
            default -> throw new IllegalArgumentException(family);
        };
    }
}
