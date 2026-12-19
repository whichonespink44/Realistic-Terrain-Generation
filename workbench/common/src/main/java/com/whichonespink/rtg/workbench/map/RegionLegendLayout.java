package com.whichonespink.rtg.workbench.map;

record RegionLegendLayout(int firstY, int pitch, int rows, boolean compact, boolean heading) {

    static RegionLegendLayout fit(int top, int footer) {

        int available = footer - top;
        boolean compact = available < 140;
        boolean heading = available >= 74;
        int firstY = top + 96;
        int pitch = 22;
        if (compact) {
            firstY = top + (heading ? 62 : 48);
            pitch = 12;
        }

        int rows = Math.max(0, (footer - firstY) / pitch);
        return new RegionLegendLayout(firstY, pitch, rows, compact, heading);
    }

    int pages(int count) {

        return Math.max(1, Math.ceilDiv(count, Math.max(1, rows)));
    }
}
