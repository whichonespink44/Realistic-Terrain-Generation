package com.whichonespink.rtg.surface;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.surface.SurfaceBook.Base;
import com.whichonespink.rtg.surface.SurfaceBook.Rule;

/**
 * Immutable plans for one bound source. Group indices follow the eligible region order.
 */
public final class RegionalSurfaces {

    private final Map<String, Plan> plans;
    private final List<String> warnings;

    private RegionalSurfaces(Map<String, Plan> plans, List<String> warnings) {

        this.plans = Map.copyOf(plans);
        this.warnings = List.copyOf(warnings);
    }

    public record Treatment(Base base, List<Rule> mixes, BiomeSurfaceSettings features, InitialSnow initialSnow) {

        public Treatment {

            if (mixes.size() > 32) {
                throw new IllegalArgumentException("Too many surface rules");
            }

            mixes = List.copyOf(mixes);
            if (Boolean.FALSE.equals(base.mixesOnly())) {
                base = new Base(base.top(), base.filler(), base.depth());
            }
        }

        public static Treatment from(SurfaceBook book, String biome) {

            return new Treatment(book.base(biome), book.rules(biome), book.features(biome), book.initialSnow(biome));
        }
    }

    public record Compiled(Treatment treatment, List<Rule> ground, List<Rule> extensions) {

        private Compiled(Treatment treatment) {

            this(treatment, treatment.features().compilesGroundMixes() ? treatment.mixes() : List.of(),
                treatment.features().treatment().mode() == TerrestrialSurface.Mode.EXTEND
                    ? treatment.mixes() : List.of());
        }
    }

    public record Plan(List<Compiled> groups, Map<String, Integer> indices) {

        public Plan {

            groups = List.copyOf(groups);
            indices = Map.copyOf(indices);
        }

        public boolean needsSampling() {

            return groups.size() > 1;
        }

        public Compiled variant(String id) {

            return groups.get(indices.get(id));
        }
    }

    Map<String, Plan> plans() {

        return plans;
    }

    public Plan plan(String biome) {

        return plans.get(biome);
    }

    public List<String> warnings() {

        return warnings;
    }

    public static RegionalSurfaces compile(SurfaceBook book, RegionalBook regions) {

        var biomes = new TreeSet<>(regions.biomes().keySet());
        if (book.variants() != null) {
            biomes.addAll(book.variants().keySet());
        }

        var warnings = new ArrayList<String>();
        var plans = new HashMap<String, Plan>();
        for (String biome : biomes) {
            var base = Treatment.from(book, biome);
            var remaining = new TreeMap<>(book.variants(biome));
            var resolved = new HashMap<String, Treatment>();
            for (var variant : regions.variants(biome)) {
                String id = variant.id();
                var override = remaining.remove(id);
                try {
                    resolved.put(id, override == null ? base : override.resolve(base));
                }
                catch (RuntimeException error) {
                    throw new IllegalArgumentException("rtg:surface " + biome + " variant " + id
                        + ": " + error.getMessage(), error);
                }
            }

            for (String id : remaining.keySet()) {
                warnings.add("rtg:surface " + biome + " references missing rtg:regions variant " + id);
            }

            var groups = new LinkedHashMap<Treatment, Integer>();
            var indices = new HashMap<String, Integer>();
            var compiled = new ArrayList<Compiled>();
            for (var variant : regions.eligible(biome)) {
                var treatment = resolved.get(variant.id());
                Integer index = groups.get(treatment);
                if (index == null) {
                    index = groups.size();
                    groups.put(treatment, index);
                    compiled.add(new Compiled(treatment));
                }

                indices.put(variant.id(), index);
            }

            plans.put(biome, new Plan(compiled, indices));
        }

        return new RegionalSurfaces(plans, warnings);
    }
}
