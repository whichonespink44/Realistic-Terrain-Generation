package com.whichonespink.rtg.config;

/**
 * Named starting points; the concrete values remain the authority.
 */
public enum GenerationPreset {
    GAMEPLAY_FRIENDLY,
    DIRECTORS_CUT,
    CUSTOM;

    public GenerationPolicies policies() {

        return switch (this) {
            case GAMEPLAY_FRIENDLY -> GenerationPolicies.gameplayFriendly();
            case DIRECTORS_CUT -> GenerationPolicies.directorsCut();
            case CUSTOM -> throw new IllegalStateException("Custom settings require concrete values");
        };
    }

    public GenerationPolicies applyTo(GenerationPolicies current) {

        GenerationPolicies preset = policies();
        return new GenerationPolicies(preset.suppressAzaleaTreeGen(), preset.suppressAzaleaMarker(),
            preset.features(), preset.structures(), preset.exposure(), preset.protectSurfaceFromRavines(),
            current.regionalBiomes());
    }

    public static GenerationPreset identify(GenerationPolicies policies) {

        if (GAMEPLAY_FRIENDLY.applyTo(policies).equals(policies)) {
            return GAMEPLAY_FRIENDLY;
        }

        if (DIRECTORS_CUT.applyTo(policies).equals(policies)) {
            return DIRECTORS_CUT;
        }

        return CUSTOM;
    }
}
