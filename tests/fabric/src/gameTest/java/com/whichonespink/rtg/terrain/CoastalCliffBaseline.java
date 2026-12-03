package com.whichonespink.rtg.terrain;

/**
 * Keeps historical terrain fingerprints available while the coastal profile is under review.
 */
public final class CoastalCliffBaseline implements AutoCloseable {

    private final String previous = System.getProperty("rtg.disableCoastalCliffs");

    public CoastalCliffBaseline() {

        System.setProperty("rtg.disableCoastalCliffs", "true");
    }

    @Override
    public void close() {

        if (previous == null) {
            System.clearProperty("rtg.disableCoastalCliffs");
        }
        else {
            System.setProperty("rtg.disableCoastalCliffs", previous);
        }
    }
}
