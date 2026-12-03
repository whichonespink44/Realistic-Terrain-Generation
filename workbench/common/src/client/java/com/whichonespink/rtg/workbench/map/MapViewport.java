package com.whichonespink.rtg.workbench.map;

/**
 * Holds a bounded map centre and span in block coordinates.
 *
 * <p>Panning changes the view centre, and zooming keeps the chosen point anchored where possible.
 * Bounds keep the view inside the supported world area. These operations don't move the player.</p>
 */
public record MapViewport(int x, int z, int span) {

    public MapViewport {

        span = Math.clamp(span, 1000, 16000);
        int limit = 29_999_984 - span / 2;
        x = Math.clamp(x, -limit, limit);
        z = Math.clamp(z, -limit, limit);
    }

    public MapViewport pan(int dx, int dz) {

        return new MapViewport(x + dx, z + dz, span);
    }

    public MapViewport zoom(boolean in, double fx, double fz) {

        int next = Math.clamp(in ? span / 2 : span * 2, 1000, 16000);
        double anchorX = x + (fx - .5) * span, anchorZ = z + (fz - .5) * span;
        return new MapViewport((int) Math.round(anchorX - (fx - .5) * next), (int) Math.round(anchorZ - (fz - .5) * next), next);
    }
}
