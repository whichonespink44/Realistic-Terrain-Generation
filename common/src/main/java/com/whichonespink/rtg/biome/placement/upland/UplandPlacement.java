package com.whichonespink.rtg.biome.placement.upland;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.InitialBiomeSelection;
import com.whichonespink.rtg.biome.placement.PlacementTrace;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementEligibility;
import com.whichonespink.rtg.biome.placement.upland.UplandTerrainQueries.Context;
import com.whichonespink.rtg.biome.placement.upland.UplandTerrainQueries.Shape;

/**
 * Coordinates regional upland selection, mountain ownership and connected grove interiors. Candidate rules
 * combine regional terrain measurements with finer local shape estimates. Neighbour votes can retain supported
 * mountains, replace isolated candidates or defer to surrounding woodland.
 *
 * <p>MountainContinuation extends supported owners onto faces and enclosed interiors. GroveContinuity checks
 * whether the configured grove biome has enough connected support. Both consult regional choices before those
 * continuity corrections, avoiding recursive dependence on final placement. Callers supply initial-biome and
 * woodland-only lookups for the earlier stages.
 *
 * <p>Each instance owns thread-local terrain, regional, column, face and grove-support caches. Switching sampler
 * identity clears them all. Column and face results also check the incoming choice before reuse, while regional
 * and grove keys contain only coordinates. Definitions and callbacks must stay consistent for those caches.
 * Optional traces explain decisions as they're evaluated, not on cache hits.
 */
public final class UplandPlacement {

    private final Set<String> woodlandSources;

    private final String CONNECTED_INTERIOR;
    private final String OPEN_SHOULDER;
    private final String TEMPERATE_OWNER;
    private final PlacementCandidate WARM_FALLBACK;
    private final PlacementEligibility MOUNTAIN_CANDIDATE;
    private final PlacementEligibility WARM_UPLAND;
    private final PlacementCatalogue PEAK_CANDIDATES;
    private final PlacementCatalogue COLD_CANDIDATES;
    private final PlacementCatalogue TEMPERATE_CANDIDATES;

    /**
     * Exposes existing regional and local shape samples to candidate rules without further sampling.
     */
    private record CandidateContext(Context regional, Shape land) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> regional.temperature();
                case HUMIDITY -> regional.humidity();
                case SLOPE -> regional.slope();
                case REGIONAL_HEIGHT -> regional.height();
                case EXPOSURE -> regional.exposure();
                case SPECIES -> regional.species();
                case MOUNTAIN_CORE -> regional.core();
                case MOUNTAIN_FOOTPRINT -> regional.footprint();
                case REGIONAL_RELIEF -> regional.relief();
                case PROMINENCE -> regional.prominence();
                case LOCAL_HEIGHT -> land.height();
                case LOCAL_SLOPE -> land.slope();
                case COLD_REGION_MEMBERSHIP -> InitialBiomeSelection.coldRegion(regional.temperature()) ? 1 : 0;
                default -> throw new IllegalArgumentException("Unavailable upland candidate signal: " + signal);
            };
        }
    }

    private final UplandContinuityDefinition CONTINUITY;
    public final Set<String> ELIGIBLE;
    private final Set<String> FACES;
    private final Set<String> PEAKS;
    private static final int VOTE_SPACING = 64;
    private final PlacementTrace trace;
    private final MountainContinuation mountainContinuation;
    private final GroveContinuity groveContinuity;

    public UplandPlacement() {

        this(null);
    }

    public UplandPlacement(PlacementTrace trace) {

        this(PlacementDefinitions.baseline(), trace);
    }

    public UplandPlacement(PlacementDefinitions definitions, PlacementTrace trace) {

        this.trace = trace;
        CONNECTED_INTERIOR = definitions.definition("biome_relationships", BiomeRelationships.class).role(
            "connected_interior");
        OPEN_SHOULDER = definitions.definition("biome_relationships", BiomeRelationships.class).role("open_shoulder");
        TEMPERATE_OWNER = definitions.definition("biome_relationships", BiomeRelationships.class).role(
            "temperate_mountain_owner");
        WARM_FALLBACK = definitions.definition("biome_relationships", BiomeRelationships.class).replacement(
            "warm_rejected_peak");
        var interiorFallback = definitions.definition("biome_relationships", BiomeRelationships.class).replacement(
            "connected_interior_fallback");
        var enclosedInterior = definitions.definition("biome_relationships", BiomeRelationships.class).replacement(
            "enclosed_rocky_interior");
        MOUNTAIN_CANDIDATE = definitions.definition("upland_mountain_suitability", PlacementEligibility.class);
        WARM_UPLAND = definitions.definition("upland_warm_eligibility", PlacementEligibility.class);
        PEAK_CANDIDATES = definitions.definition("upland_peaks", PlacementCatalogue.class);
        COLD_CANDIDATES = definitions.definition("upland_cold", PlacementCatalogue.class);
        TEMPERATE_CANDIDATES = definitions.definition("upland_temperate", PlacementCatalogue.class);
        CONTINUITY = definitions.definition("upland_continuity", UplandContinuityDefinition.class);
        var ownership = definitions.definition("mountain_ownership", MountainOwnershipDefinition.class);
        ELIGIBLE = definitions.definition("biome_relationships", BiomeRelationships.class).group("upland_sources");
        var rockyInteriors = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "rocky_interiors");
        FACES = definitions.definition("biome_relationships", BiomeRelationships.class).group("mountain_faces");
        var softFaces = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "soft_mountain_faces");
        PEAKS = definitions.definition("biome_relationships", BiomeRelationships.class).group("mountain_owners");
        woodlandSources = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "woodland_sources");
        mountainContinuation = new MountainContinuation(ownership, rockyInteriors, softFaces, FACES, PEAKS,
            OPEN_SHOULDER, TEMPERATE_OWNER, enclosedInterior, trace, this::region);
        groveContinuity = new GroveContinuity(CONNECTED_INTERIOR, interiorFallback, ELIGIBLE, woodlandSources,
            CONTINUITY.cherry.minimumConnectedSamples(), this::region);
    }

    private boolean tracing(int x, int z) {

        return trace != null && trace.at(x, z);
    }

    private static final class Cache {

        Climate.Sampler sampler;
        final UplandTerrainQueries.Cache terrain = new UplandTerrainQueries.Cache();
        final HashMap<Long, Saved> columns = new HashMap<>();
        final HashMap<Long, Saved> faces = new HashMap<>();
        final HashMap<Long, BiomeChoice> regions = new HashMap<>();
        final HashMap<Long, Boolean> interiors = new HashMap<>();
    }

    private record Saved(BiomeChoice original, BiomeChoice result) {

    }

    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private Cache cache(Climate.Sampler s) {

        var c = local.get();
        if (c.sampler != s) {
            c.terrain.clear();
            c.columns.clear();
            c.faces.clear();
            c.regions.clear();
            c.interiors.clear();
            c.sampler = s;
        }

        return c;
    }

    public boolean volcanicCore(Climate.Sampler sampler, int x, int z) {

        var region = UplandTerrainQueries.node(cache(sampler).terrain, sampler, x, z);
        return region.temperature() > 0.08 && region.height() > 128 && region.core() > 0.13
            && region.footprint() >= 0.4 && region.relief() > 42;
    }

    private Context context(Climate.Sampler s, int x, int z) {

        return UplandTerrainQueries.context(cache(s).terrain, s, x, z);
    }

    private Shape shape(Climate.Sampler s, int x, int z) {

        return UplandTerrainQueries.shape(cache(s).terrain, s, x, z);
    }

    private boolean strongLocalMountain(Context c, Shape land) {

        return land.height() > CONTINUITY.strong.height()
            && c.core() > CONTINUITY.strong.core()
            && c.footprint() > CONTINUITY.strong.footprint();
    }

    private BiomeChoice candidate(Climate.Sampler s, int x, int z, BiomeChoice original) {

        var c = context(s, x, z);
        var land = shape(s, x, z);
        boolean cold = InitialBiomeSelection.coldRegion(c.temperature());

        // Local height requires strong regional support so isolated knolls cannot seed peaks.
        boolean localMountainHeight = strongLocalMountain(c, land);
        boolean core = c.core() > .15;
        boolean footprint = c.footprint() > .35;
        boolean height = c.height() > 155 || localMountainHeight;
        boolean relief = c.relief() > 70;
        boolean prominence = c.prominence() > 35;
        if (tracing(x, z)) {
            trace.add("regional_qualification", "context", c, "local_shape", land,
                "core_gt_0.15", core, "footprint_gt_0.35", footprint, "regional_height_gt_155", c.height() > 155,
                "supported_local_height", localMountainHeight, "height_qualified", height,
                "relief_gt_70", relief, "prominence_gt_35", prominence, "cold", cold);
        }

        var signals = new CandidateContext(c, land);
        if (MOUNTAIN_CANDIDATE.matches(signals)) {
            var selected = PEAK_CANDIDATES.select(signals);
            return choice(selected.runtimeBiome(), selected.family(),
                "Substantial regional mountain and supporting terrain");
        }

        return lesserUpland(c, land, original);
    }

    private BiomeChoice lesserUpland(Context c, Shape land, BiomeChoice original) {

        var signals = new CandidateContext(c, land);
        if (InitialBiomeSelection.coldRegion(c.temperature())) {
            var selected = COLD_CANDIDATES.select(signals);
            return choice(selected.runtimeBiome(), selected.family(), "Cold regional upland shelter/exposure");
        }

        if (WARM_UPLAND.matches(signals)) {

            // Warm terrain keeps its original host unless that host is an unsupported peak.
            if (PEAKS.contains(original.biome())) {
                return choice(WARM_FALLBACK.runtimeBiome(), WARM_FALLBACK.family(),
                    "Warm upland without a substantial mountain interior");
            }
            else {
                return original;
            }
        }

        var selected = TEMPERATE_CANDIDATES.select(signals);
        if (selected.family().equals("U")) {
            return choice(selected.runtimeBiome(), selected.family(), "Regional host on suitable upland shoulders");
        }
        else {
            return choice(selected.runtimeBiome(), selected.family(), "Coherent exposed rugged country");
        }
    }

    public BiomeChoice apply(Climate.Sampler s, int x, int z, BiomeChoice original,
                             BiFunction<Integer, Integer, BiomeChoice> originalAt,
                             BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        if (!ELIGIBLE.contains(original.biome())) {
            return original;
        }

        var cache = cache(s);
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var saved = cache.columns.get(key);
        if (saved != null && saved.original.equals(original)) {
            return saved.result;
        }

        var result = resolveRegion(s, x, z, original, originalAt, woodlandAt);
        if (result.biome().equals(CONNECTED_INTERIOR)) {
            result = groveContinuity.apply(cache.interiors, s, x, z, result, originalAt, woodlandAt);
        }

        if (tracing(x, z)) {
            trace.add("upland_result", "choice", result);
        }

        if (cache.columns.size() >= 8192) {
            cache.columns.clear();
        }

        cache.columns.put(key, new Saved(original, result));
        return result;
    }

    /**
     * Extends supported mountain ownership onto connected faces and enclosed rocky interiors.
     * Reuses regional decisions and terrain samples without querying final placement.
     */
    public BiomeChoice continueMountain(Climate.Sampler s, int x, int z, BiomeChoice original,
                                        BiFunction<Integer, Integer, BiomeChoice> originalAt,
                                        BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        if (!mountainContinuation.eligible(original)) {
            return original;
        }

        var cache = cache(s);
        long key = key(x, z);
        var saved = cache.faces.get(key);
        if (saved != null && saved.original.equals(original)) {
            return saved.result;
        }

        var result = mountainContinuation.apply(cache.terrain, s, x, z, original, originalAt, woodlandAt);
        if (tracing(x, z)) {
            trace.add("supporting_face_result", "choice", result);
        }

        if (cache.faces.size() >= 8192) {
            cache.faces.clear();
        }

        cache.faces.put(key, new Saved(original, result));
        return result;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private BiomeChoice region(Climate.Sampler s, int x, int z,
                               BiFunction<Integer, Integer, BiomeChoice> originalAt,
                               BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        var cache = cache(s);
        long key = key(x, z);
        var old = cache.regions.get(key);
        if (old != null) {
            return old;
        }

        var base = originalAt.apply(x, z);
        BiomeChoice result;
        if (ELIGIBLE.contains(base.biome())) {
            result = resolveRegion(s, x, z, base, originalAt, woodlandAt);
        }
        else if (woodlandSources.contains(base.biome())) {
            result = woodlandAt.apply(x, z);
        }
        else {
            result = base;
        }

        if (cache.regions.size() >= 8192) {
            cache.regions.clear();
        }

        cache.regions.put(key, result);
        return result;
    }

    private BiomeChoice resolveRegion(Climate.Sampler s, int x, int z, BiomeChoice original,
                                      BiFunction<Integer, Integer, BiomeChoice> originalAt,
                                      BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        // Raw neighbour decisions only: never recurse through final placement or load chunks.
        var centre = candidate(s, x, z, original);
        var votes = new LinkedHashMap<String, Integer>();
        var choices = new HashMap<String, BiomeChoice>();
        var woodlandPoints = new ArrayList<int[]>();
        int support = 0;
        if (tracing(x, z)) {
            trace.add("centre_candidate", "choice", centre);
        }

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int xx = x + dx * VOTE_SPACING;
                int zz = z + dz * VOTE_SPACING;
                var base = dx == 0 && dz == 0 ? original : originalAt.apply(xx, zz);
                if (ELIGIBLE.contains(base.biome())) {
                    support++;
                    var c = dx == 0 && dz == 0 ? centre : candidate(s, xx, zz, base);
                    if (tracing(x, z)) {
                        trace.add("vote_sample", "x", xx, "z", zz, "initial", base, "candidate", c);
                    }

                    votes.merge(c.biome(), 1, Integer::sum);
                    choices.put(c.biome(), c);
                }
                else if (woodlandSources.contains(base.biome())) {
                    if (tracing(x, z)) {
                        trace.add("vote_sample", "x", xx, "z", zz, "initial", base, "outcome", "woodland_support_only");
                    }

                    woodlandPoints.add(new int[]{xx, zz});
                }
                else if (tracing(x, z)) {
                    trace.add("vote_sample", "x", xx, "z", zz, "initial", base, "outcome", "outside_upland_vote");
                }
            }
        }

        if (tracing(x, z)) {
            trace.add("votes", "spacing_blocks", VOTE_SPACING, "counts", votes, "eligible_support", support);
        }

        // Weak local eligibility must not seed satellite groves inside established woodland.
        if (support < CONTINUITY.woodland.minimumUplandSupport()) {
            var woods = new LinkedHashMap<String, Integer>();
            var woodChoices = new HashMap<String, BiomeChoice>();
            for (var p : woodlandPoints) {
                var c = woodlandAt.apply(p[0], p[1]);
                woods.merge(c.biome(), 1, Integer::sum);
                woodChoices.put(c.biome(), c);
            }

            for (var entry : woods.entrySet()) {
                if (entry.getValue() >= CONTINUITY.woodland.minimumWoodlandVotes()) {
                    return woodChoices.get(entry.getKey());
                }
            }
        }

        // Count peak variants together so climate boundaries do not split mountain support.
        int peakVotes = 0;
        for (var e : votes.entrySet()) {
            if (PEAKS.contains(e.getKey())) {
                peakVotes += e.getValue();
            }
        }

        // Established mountains can retain quieter shoulders using the same nine candidates.
        if (tracing(x, z)) {
            trace.add("interior_promotion_gate", "centre_is_face", FACES.contains(centre.biome()), "peak_votes",
                peakVotes, "normal_required_peak_votes", CONTINUITY.promotion.ordinaryPeakVotes(),
                "strong_support_required_peak_votes", CONTINUITY.promotion.minimumPeakVotes());
        }

        if (FACES.contains(centre.biome()) && peakVotes >= CONTINUITY.promotion.minimumPeakVotes()) {
            var c = context(s, x, z);
            var land = shape(s, x, z);

            // Weaker majorities need stronger terrain support. Both height guards exclude low valleys.
            boolean majoritySupported = peakVotes >= CONTINUITY.promotion.ordinaryPeakVotes() || strongLocalMountain(c,
                land);
            if (tracing(x, z)) {
                trace.add("interior_promotion_checks", "majority_supported", majoritySupported, "strong_support",
                    strongLocalMountain(c, land), "core_gt_0.15", c.core() > CONTINUITY.promotion.core(),
                    "footprint_gt_0.35", c.footprint() > CONTINUITY.promotion.footprint(), "regional_height_gt_155",
                    c.height() > CONTINUITY.promotion.height(), "local_height_gt_155",
                    land.height() > CONTINUITY.promotion.height());
            }

            if (majoritySupported
                && c.core() > CONTINUITY.promotion.core()
                && c.footprint() > CONTINUITY.promotion.footprint()
                && c.height() > CONTINUITY.promotion.height()
                && land.height() > CONTINUITY.promotion.height()) {
                var owner = PEAK_CANDIDATES.select(new CandidateContext(c, land));
                return choice(owner.runtimeBiome(), owner.family(),
                    "Supported mountain interior retains regional ownership");
            }
        }

        // Woodland abstentions do not count against a qualified face's participating majority.
        if (centre.biome().equals(
            TEMPERATE_OWNER) && peakVotes == CONTINUITY.participating.peakVotes() && peakVotes * 2 > support) {
            var c = context(s, x, z);
            var land = shape(s, x, z);
            boolean retain = c.core() > CONTINUITY.participating.core()
                && c.footprint() > CONTINUITY.participating.footprint()
                && land.height() > CONTINUITY.participating.height()
                && land.slope() >= CONTINUITY.participating.slope()
                && land.relief() >= CONTINUITY.participating.relief();
            if (tracing(x, z)) {
                trace.add("participating_peak_majority", "peak_votes", peakVotes, "participating_votes", support,
                    "retain", retain);
            }

            if (retain) {
                return choice(centre.biome(), "M", "Qualified steep mountain retains participating vote majority");
            }
        }

        // A narrow loss to rugged uplands can retain a peak with strong steep-face support.
        if (PEAKS.contains(centre.biome()) && peakVotes == CONTINUITY.narrow.peakVotes()) {
            int faceVotes = 0;
            for (var e : votes.entrySet()) {
                if (FACES.contains(e.getKey())) {
                    faceVotes += e.getValue();
                }
            }

            if (tracing(x, z)) {
                trace.add("narrow_vote_opposition", "face_votes", faceVotes, "required_face_votes",
                    CONTINUITY.narrow.faceVotes());
            }

            if (faceVotes == CONTINUITY.narrow.faceVotes()) {
                var c = context(s, x, z);
                var land = shape(s, x, z);
                if (tracing(x, z)) {
                    trace.add("narrow_vote_retention_checks", "core_gt_0.20", c.core() > CONTINUITY.narrow.core(),
                        "footprint_gt_0.40", c.footprint() > CONTINUITY.narrow.footprint(), "height_gt_155",
                        land.height() > CONTINUITY.narrow.height(), "slope_gte_0.45",
                        land.slope() >= CONTINUITY.narrow.slope(), "relief_gte_32",
                        land.relief() >= CONTINUITY.narrow.relief());
                }

                if (c.core() > CONTINUITY.narrow.core()
                    && c.footprint() > CONTINUITY.narrow.footprint()
                    && land.height() > CONTINUITY.narrow.height()
                    && land.slope() >= CONTINUITY.narrow.slope()
                    && land.relief() >= CONTINUITY.narrow.relief()) {
                    return choice(centre.biome(), "M", "Strong mountain face retained across a narrow upland vote");
                }
            }
        }

        if (tracing(x, z)) {
            trace.add("peak_minority_rejection_gate", "centre_is_peaks", PEAKS.contains(centre.biome()), "peak_votes",
                peakVotes, "reject",
                PEAKS.contains(centre.biome()) && peakVotes < CONTINUITY.minority.minimumPeakVotes());
        }

        if (PEAKS.contains(centre.biome()) && peakVotes < CONTINUITY.minority.minimumPeakVotes()) {
            var land = shape(s, x, z);
            String winner = null;
            int best = 0;
            for (var e : votes.entrySet()) {
                if (PEAKS.contains(e.getKey()) || e.getKey().equals(
                    CONNECTED_INTERIOR) && land.slope() > CONTINUITY.minority.maximumCherrySlope()
                    || e.getKey().equals(OPEN_SHOULDER) && land.slope() > CONTINUITY.minority.maximumMeadowSlope()) {
                    continue;
                }

                if (e.getValue() > best) {
                    best = e.getValue();
                    winner = e.getKey();
                }
            }

            return winner == null ? lesserUpland(context(s, x, z), land, original) : choices.get(winner);
        }

        // Absorb weak minority candidates while respecting the grove and open-shoulder slope limits.
        if (tracing(x, z)) {
            trace.add("minority_absorption_gate", "centre_votes", votes.getOrDefault(centre.biome(), 0), "eligible",
                votes.getOrDefault(centre.biome(), 0) < CONTINUITY.minority.minimumCentreVotes(),
                "required_winner_votes", CONTINUITY.minority.minimumWinnerVotes());
        }

        if (votes.getOrDefault(centre.biome(), 0) < CONTINUITY.minority.minimumCentreVotes()) {
            var land = shape(s, x, z);
            for (var e : votes.entrySet()) {
                if (e.getValue() >= CONTINUITY.minority.minimumWinnerVotes()) {
                    if (e.getKey().equals(
                        CONNECTED_INTERIOR) && land.slope() > CONTINUITY.minority.maximumCherrySlope()) {
                        continue;
                    }

                    if (e.getKey().equals(OPEN_SHOULDER) && land.slope() > CONTINUITY.minority.maximumMeadowSlope()) {
                        continue;
                    }

                    return choices.get(e.getKey());
                }
            }
        }

        return centre;
    }

    private static BiomeChoice choice(String biome, String family, String reason) {

        return new BiomeChoice(biome, family, reason);
    }
}
