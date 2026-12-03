package com.whichonespink.rtg.biome.placement.upland;

import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.InitialBiomeSelection;
import com.whichonespink.rtg.biome.placement.PlacementTrace;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;

/**
 * Extends supported mountain biome ownership onto eligible faces and enclosed rocky interiors. It first checks
 * local shape and regional mountain support, then searches nearby summit anchors and tests sampled height paths
 * between the face and each possible owner.
 *
 * <p>Strong upper faces can use a wider second search when no nearby owner qualifies. A traversed crest can also
 * become the endpoint if its independent regional choice confirms the required owner. Gentle rocky interiors
 * take a separate enclosure path that requires qualifying summits on all four sides.
 *
 * <p>MountainOwnershipDefinition supplies thresholds. Search layouts, path subdivision and traversal order are
 * fixed here. The regional callback must stop before face and grove continuity corrections. UplandPlacement
 * owns the shared terrain cache and caches the final result. This helper doesn't inspect generated blocks or
 * prove continuous block-level connectivity between samples.
 */
final class MountainContinuation {

    interface RegionLookup {

        BiomeChoice select(Climate.Sampler sampler, int x, int z,
                           BiFunction<Integer, Integer, BiomeChoice> originalAt,
                           BiFunction<Integer, Integer, BiomeChoice> woodlandAt);
    }

    private final MountainOwnershipDefinition OWNERSHIP;
    private final Set<String> ROCKY_INTERIORS;
    private final Set<String> SOFT_FACES;
    private final Set<String> FACES;
    private final Set<String> PEAKS;
    private final String OPEN_SHOULDER;
    private final String TEMPERATE_OWNER;
    private final PlacementCandidate ENCLOSED_INTERIOR;
    private final PlacementTrace trace;
    private final RegionLookup regions;

    MountainContinuation(MountainOwnershipDefinition ownership, Set<String> rockyInteriors,
                         Set<String> softFaces, Set<String> faces, Set<String> peaks,
                         String openShoulder, String temperateOwner, PlacementCandidate enclosedInterior,
                         PlacementTrace trace, RegionLookup regions) {

        OWNERSHIP = ownership;
        ROCKY_INTERIORS = rockyInteriors;
        SOFT_FACES = softFaces;
        FACES = faces;
        PEAKS = peaks;
        OPEN_SHOULDER = openShoulder;
        TEMPERATE_OWNER = temperateOwner;
        ENCLOSED_INTERIOR = enclosedInterior;
        this.trace = trace;
        this.regions = regions;
    }

    boolean eligible(BiomeChoice original) {

        return FACES.contains(original.biome()) || SOFT_FACES.contains(original.biome());
    }

    private boolean tracing(int x, int z) {

        return trace != null && trace.at(x, z);
    }

    BiomeChoice apply(UplandTerrainQueries.Cache terrain, Climate.Sampler s, int x, int z, BiomeChoice original,
                      BiFunction<Integer, Integer, BiomeChoice> originalAt,
                      BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        var face = OWNERSHIP.face;
        var support = OWNERSHIP.support;
        var upper = OWNERSHIP.upper;
        var connection = OWNERSHIP.connection;
        var enclosure = OWNERSHIP.enclosure;
        var land = UplandTerrainQueries.shape(terrain, s, x, z);
        if (tracing(x, z)) {
            trace.add("supporting_face_eligibility", "shape", land, "height_gte_100",
                land.height() >= face.minimumHeight(), "slope_gte_0.45", land.slope() >= face.ordinarySlope(),
                "relief_gte_32", land.relief() >= face.ordinaryRelief());
        }

        if (land.height() < face.minimumHeight()) {
            return original;
        }

        boolean softFace = SOFT_FACES.contains(original.biome());

        // Reject ordinary gentle woodland/shoulders before regional or summit work.
        boolean highMeadow = original.biome().equals(OPEN_SHOULDER) && land.height() >= face.highMeadowHeight();
        double softSlope;
        if (highMeadow) {
            softSlope = face.highMeadowSlope();
        }
        else if (original.biome().equals(OPEN_SHOULDER)) {
            softSlope = face.meadowSlope();
        }
        else {
            softSlope = face.woodlandSlope();
        }

        double softRelief = highMeadow ? face.highMeadowRelief() : face.softRelief();
        if (softFace && (land.slope() < softSlope || land.relief() < softRelief)) {
            return original;
        }

        boolean ordinaryFace = land.slope() >= face.ordinarySlope() && land.relief() >= face.ordinaryRelief();

        // Interpolated shape can understate a narrow face. Marginal terrain still needs regional support
        // and a qualifying summit connection before it can receive mountain ownership.
        boolean rockyInterior = ROCKY_INTERIORS.contains(original.biome()) && land.height() > face.rockyInteriorHeight();
        if (!ordinaryFace && !rockyInterior && (land.height() <= support.height() || land.slope() < face.marginalSlope() || land.relief() < face.marginalRelief())) {
            return original;
        }

        var c = UplandTerrainQueries.context(terrain, s, x, z);
        boolean supportedFace = (land.height() > support.height() && c.core() > support.strongCore() && c.footprint() > support.strongFootprint()) && c.height() > support.height();
        rockyInterior = rockyInterior && (land.height() > support.height() && c.core() > support.strongCore() && c.footprint() > support.strongFootprint()) && c.height() > support.height() && !InitialBiomeSelection.coldRegion(
            c.temperature());
        boolean interiorOnly = !ordinaryFace && (land.slope() < face.marginalSlope() || land.relief() < face.marginalRelief());
        if (tracing(x, z)) {
            trace.add("supporting_face_support_exception", "ordinary_face", ordinaryFace, "strong_high_support",
                supportedFace, "accepted", ordinaryFace || supportedFace);
        }

        if (!ordinaryFace && !supportedFace) {
            return original;
        }

        if (interiorOnly && !rockyInterior) {
            return original;
        }

        if (tracing(x, z)) {
            trace.add("supporting_face_mountain_influence", "value", c.mountain(), "gte_0.12",
                c.mountain() >= support.minimumMountain());
        }

        if (c.mountain() < support.minimumMountain()) {
            return original;
        }

        if (softFace) {
            boolean eligible = land.slope() >= softSlope && land.relief() >= softRelief && c.mountain() >= support.softMountain() && c.core() > support.softCore() && c.footprint() > support.softFootprint() && !InitialBiomeSelection.coldRegion(
                c.temperature());
            if (tracing(x, z)) {
                trace.add("soft_supporting_face_gate", "eligible", eligible, "shape", land, "context", c);
            }

            if (!eligible) {
                return original;
            }

            if (highMeadow && (land.slope() < face.meadowSlope() || land.relief() < face.softRelief()) && (c.core() <= support.exceptionCore() || c.footprint() <= support.exceptionFootprint())) {
                return original;
            }
        }

        int gx = Math.floorDiv(x + 64, 128) * 128, gz = Math.floorDiv(z + 64, 128) * 128;
        BiomeChoice best = null;
        double nearest = Double.POSITIVE_INFINITY;
        int enclosingSides = 0, interiorSummits = 0;

        // Only strongly supported upper faces can search the eight farther anchors when no nearby owner wins.
        // Anchors use regional decisions before face-continuity correction.
        boolean upperFace = !interiorOnly && land.height() >= upper.height() && land.slope() >= upper.slope() && land.relief() >= (highMeadow ? face.highMeadowRelief() : face.softRelief())
            && c.core() > support.exceptionCore() && c.footprint() > support.exceptionFootprint() && !InitialBiomeSelection.coldRegion(
            c.temperature());
        for (int pass = 0; pass < (upperFace ? 2 : 1); pass++) {
            if (pass == 1 && best != null) {
                break;
            }

            int anchorSpacing = pass == 0 ? 128 : 256;
            if (tracing(x, z) && pass == 1) {
                trace.add("extended_upper_face_search", "shape", land, "context", c, "anchor_spacing", anchorSpacing);
            }

            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (pass == 1 && dx == 0 && dz == 0) {
                        continue;
                    }

                    int ax = gx + dx * anchorSpacing, az = gz + dz * anchorSpacing;
                    double distance = (double) (ax - x) * (ax - x) + (double) (az - z) * (az - z);
                    if (!interiorOnly && distance >= nearest) {
                        if (tracing(x, z)) {
                            trace.add("summit_probe", "x", ax, "z", az, "outcome", "farther_than_accepted_summit");
                        }

                        continue;
                    }

                    var summit = UplandTerrainQueries.shape(terrain, s, ax, az);
                    if (summit.height() < land.height() - connection.nearbyDrop() || summit.height() < support.height()) {
                        if (tracing(x, z)) {
                            trace.add("summit_probe", "x", ax, "z", az, "shape", summit, "outcome", "too_low");
                        }

                        continue;
                    }

                    if (pass == 1 && summit.height() < land.height() + connection.extendedRise()) {
                        continue;
                    }

                    var owner = regions.select(s, ax, az, originalAt, woodlandAt);
                    if (!PEAKS.contains(owner.biome())) {
                        if (tracing(x, z)) {
                            trace.add("summit_probe", "x", ax, "z", az, "owner", owner, "outcome",
                                "not_supported_peaks");
                        }

                        continue;
                    }

                    if ((softFace || pass == 1) && !owner.biome().equals(TEMPERATE_OWNER)) {
                        continue;
                    }

                    // The endpoint uses the same tolerance as its path.
                    // A supporting face rises towards its summit. Do not jump across a valley
                    // onto a neighbouring hill merely because a peak is geographically close.
                    boolean rising = true;
                    double previous = land.height(), highest = land.height();
                    int crestX = x, crestZ = z;
                    double dropTolerance = pass == 0 ? connection.nearbyDrop() : connection.extendedDrop();

                    // Wider paths compare drops with the highest sample and retain a floor relative to the starting face.
                    // Subdivision keeps their sample spacing at most 64 blocks.
                    int segments = pass == 0 ? 4 : Math.max(4, (int) Math.ceil(Math.sqrt(distance) / 64));
                    for (int step = 1; step < segments; step++) {
                        var part = UplandTerrainQueries.shape(terrain, s, x + (ax - x) * step / segments, z + (az - z) * step / segments);
                        boolean pathPass = part.height() >= (pass == 0 ? previous : highest) - dropTolerance
                            && (pass == 0 || part.height() >= land.height() - connection.nearbyDrop());
                        if (tracing(x, z)) {
                            trace.add("uphill_probe", "summit_x", ax, "summit_z", az, "step", step, "height",
                                part.height(), "previous_height", previous, "drop_tolerance", dropTolerance,
                                "highest_height", highest, "extended_search", pass == 1, "pass", pathPass);
                        }

                        if (!pathPass) {
                            rising = false;
                            break;
                        }

                        previous = part.height();
                        if (part.height() > highest) {
                            highest = part.height();
                            crestX = x + (ax - x) * step / segments;
                            crestZ = z + (az - z) * step / segments;
                        }
                    }

                    boolean connected = rising && summit.height() >= (pass == 0 ? previous : highest) - dropTolerance;
                    if (tracing(x, z)) {
                        trace.add("summit_probe", "x", ax, "z", az, "shape", summit, "owner", owner, "extended_search",
                            pass == 1, "outcome", connected ? "accepted" : "uphill_connection_failed");
                    }

                    // A coarse anchor can sit beyond the summit. A traversed crest can replace it only when
                    // its independent regional vote confirms the temperate owner. Nearby rocky faces
                    // use their own rise threshold, while upper faces use the extended-rise threshold.
                    boolean nearbyRockyCrest = pass == 0 && ROCKY_INTERIORS.contains(original.biome())
                        && land.height() >= support.height() && land.slope() >= upper.nearbyCrestSlope() && land.relief() >= upper.nearbyCrestRelief()
                        && c.core() > upper.nearbyCrestCore() && c.footprint() > upper.nearbyCrestFootprint() && !InitialBiomeSelection.coldRegion(
                        c.temperature());
                    if (!connected && ((upperFace && highest >= land.height() + connection.extendedRise())
                        || (nearbyRockyCrest && highest >= land.height() + connection.nearbyCrestRise()))) {
                        var crestOwner = regions.select(s, crestX, crestZ, originalAt, woodlandAt);
                        boolean crestAccepted = crestOwner.biome().equals(TEMPERATE_OWNER);
                        if (tracing(x, z)) {
                            trace.add("uphill_crest_anchor", "x", crestX, "z", crestZ, "height", highest, "owner",
                                crestOwner, "accepted", crestAccepted);
                        }

                        if (crestAccepted) {
                            connected = true;
                            owner = crestOwner;
                            distance = (double) (crestX - x) * (crestX - x) + (double) (crestZ - z) * (crestZ - z);
                        }
                    }

                    if (!connected) {
                        continue;
                    }

                    if (interiorOnly) {
                        if (!owner.biome().equals(TEMPERATE_OWNER)) {
                            continue;
                        }

                        interiorSummits++;
                        if (ax <= x - enclosure.sideOffset()) {
                            enclosingSides |= 1;
                        }

                        if (ax >= x + enclosure.sideOffset()) {
                            enclosingSides |= 2;
                        }

                        if (az <= z - enclosure.sideOffset()) {
                            enclosingSides |= 4;
                        }

                        if (az >= z + enclosure.sideOffset()) {
                            enclosingSides |= 8;
                        }
                    }

                    if (distance < nearest) {
                        best = owner;
                        nearest = distance;
                    }
                }
            }
        }

        if (interiorOnly) {
            boolean enclosed = best != null && interiorSummits >= enclosure.minimumSummits() && enclosingSides == 15;
            if (tracing(x, z)) {
                trace.add("rocky_interior_enclosure", "summits", interiorSummits, "side_mask", enclosingSides,
                    "accepted", enclosed);
            }

            return enclosed ? choice(ENCLOSED_INTERIOR.runtimeBiome(), ENCLOSED_INTERIOR.family(),
                "High rocky interior enclosed by supported Stony Peaks") : original;
        }

        return best == null ? original : choice(best.biome(), "M",
            "Steep supporting face of nearby supported mountain");
    }

    private static BiomeChoice choice(String biome, String family, String reason) {

        return new BiomeChoice(biome, family, reason);
    }
}
