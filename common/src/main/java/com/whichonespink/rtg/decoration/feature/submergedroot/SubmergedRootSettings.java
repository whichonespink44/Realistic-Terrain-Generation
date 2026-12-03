package com.whichonespink.rtg.decoration.feature.submergedroot;


/**
 * Names the root-run length range exposed by UnderwaterSettings.
 *
 * <p>The shared underwater size fields populate this view after validation. UnderwaterPlacement currently
 * samples those shared fields and passes the resulting length to SubmergedRoots.
 *
 * <p>This record doesn't validate independently or specify root material, water depth or bank proximity.
 */
public record SubmergedRootSettings(int minLength, int maxLength) {

}
