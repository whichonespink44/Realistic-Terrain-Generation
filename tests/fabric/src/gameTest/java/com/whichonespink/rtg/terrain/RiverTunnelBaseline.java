package com.whichonespink.rtg.terrain;

/**
 * Keeps historical terrain fingerprints available while the river passage is under review.
 */
public final class RiverTunnelBaseline implements AutoCloseable {

    private final String previous = System.getProperty("rtg.disableRiverTunnels");

    public RiverTunnelBaseline() {

        System.setProperty("rtg.disableRiverTunnels", "true");
    }

    @Override
    public void close() {

        if (previous == null) {
            System.clearProperty("rtg.disableRiverTunnels");
        }
        else {
            System.setProperty("rtg.disableRiverTunnels", previous);
        }
    }
}
