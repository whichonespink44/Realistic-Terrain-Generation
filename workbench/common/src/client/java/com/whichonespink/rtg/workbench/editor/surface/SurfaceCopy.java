package com.whichonespink.rtg.workbench.editor.surface;

import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.TerrestrialSurface;

enum SurfaceCopy {

    ALL("Whole terrestrial surface"), BASE("Top and filler"), MIXES("Surface mixes"),
    COVER("Slope cover"), STRATA("Strata"), ROCK("Rock shading and mixes"), SNOW("Snow cover"),
    INITIAL_SNOW("Initial snowfall");

    final String label;

    SurfaceCopy(String label) {

        this.label = label;
    }

    boolean available(BiomeSurfaceSettings source) {

        return switch (this) {
            case ALL, ROCK, SNOW -> source.treatment() != null;
            default -> true;
        };
    }

    SurfaceBook copy(SurfaceBook book, String source, String destination) {

        if (this == ALL || this == INITIAL_SNOW) {
            book = book.initialSnow(destination, book.initialSnow(source));
            if (this == INITIAL_SNOW) {
                return book;
            }
        }

        var from = book.features(source);
        var to = book.features(destination);
        if (this == ALL || this == BASE) {
            book = book.base(destination, book.base(source));
        }

        if (this == ALL || this == MIXES) {
            book = book.with(destination, TerrestrialSurface.copies(book.rules(source)));
        }

        if (this == ALL || this == COVER) {
            to = to.cover(from.cover());
        }

        if (this == ALL || this == STRATA) {
            to = to.strata(from.strata());
        }

        var treatment = to.treatment();
        if (this == ALL) {
            treatment = from.treatment();
        }

        if (this == ROCK || this == ALL) {
            var rock = from.treatment().rock();
            var copied = rock.mixes(TerrestrialSurface.copies(rock.mixes()));
            treatment = new TerrestrialSurface(treatment.mode(), copied, treatment.snow(),
                from.treatment().rockFirst());
        }

        if (this == SNOW) {
            treatment = treatment.snow(from.treatment().snow());
        }

        return book.features(destination, to.treatment(treatment));
    }
}
