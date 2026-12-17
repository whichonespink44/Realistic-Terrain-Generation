package com.whichonespink.rtg.surface;

import com.whichonespink.rtg.surface.water.OceanFloorMaterials;

public record SurfaceSettings(SurfaceBook ground, OceanFloorMaterials oceanFloor) {

    public OceanFloorMaterials oceanMaterials() {

        return oceanFloor == null ? OceanFloorMaterials.defaults() : oceanFloor;
    }

    public SurfaceSettings {

        if (ground == null) {
            ground = SurfaceBook.empty();
        }
    }

    public static SurfaceSettings defaults() {

        return new SurfaceSettings(SurfaceBook.empty(), null);
    }

    public SurfaceSettings ground(SurfaceBook value) {

        return new SurfaceSettings(value, oceanFloor);
    }
}
