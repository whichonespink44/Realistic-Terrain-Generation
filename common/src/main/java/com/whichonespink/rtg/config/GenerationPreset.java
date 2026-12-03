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

    public static GenerationPreset identify(GenerationPolicies policies) {

        if (GenerationPolicies.gameplayFriendly().equals(policies)) {
            return GAMEPLAY_FRIENDLY;
        }

        if (GenerationPolicies.directorsCut().equals(policies)) {
            return DIRECTORS_CUT;
        }

        return CUSTOM;
    }
}
