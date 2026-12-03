package com.whichonespink.rtg.decoration.feature.submergedlog;


/**
 * Names the log-length range exposed by UnderwaterSettings.
 *
 * <p>The shared underwater size fields populate this view after validation. UnderwaterPlacement currently
 * draws the size from those shared fields and passes it to SubmergedLogs as the segment length.
 *
 * <p>This record doesn't validate independently or control placement depth, material or direction.
 */
public record SubmergedLogSettings(int minLength, int maxLength) {

}
