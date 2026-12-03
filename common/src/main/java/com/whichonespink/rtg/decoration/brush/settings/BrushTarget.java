package com.whichonespink.rtg.decoration.brush.settings;

/**
 * Selects the source of a brush's placement anchors.
 *
 * <p>BIOME uses surface columns sampled within the chunk. Bank targets use sites prepared by the water
 * surface painter, with lush and sandy variants adding substrate checks through BrushPlacementRules.
 *
 * <p>Labels and next support authoring controls. The enum names are also part of the saved distribution
 * data, so their spelling isn't just a display choice.
 */
public enum BrushTarget {

    BIOME("Normal biome"), BANKS("River banks"), LUSH_BANKS("Lush river banks"), SANDY_BANKS("Sandy river banks");
    public final String label;

    BrushTarget(String label) {

        this.label = label;
    }

    public BrushTarget next() {

        return values()[(ordinal() + 1) % values().length];
    }
}
