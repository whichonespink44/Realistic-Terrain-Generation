package com.whichonespink.rtg.decoration.feature.fireflybush;

/**
 * Selects surface or hidden placement for the firefly-bush brush.
 *
 * <p>PatchSettings carries this value through its saved burial field. Values from zero through two
 * are accepted, but FireflyBushes currently treats every positive value as the same hidden-placement
 * mode. The value isn't a variable burial depth.
 */
public record FireflyBushSettings(int burial) {

    public FireflyBushSettings {

        if (burial < 0 || burial > 2) {
            throw new IllegalArgumentException("Invalid firefly bush burial");
        }
    }
}
