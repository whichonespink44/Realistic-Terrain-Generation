package com.whichonespink.rtg.generation.protection;

import java.util.Optional;

import com.mojang.datafixers.util.Either;

import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;
import net.minecraft.world.level.levelgen.structure.structures.OceanRuinStructure;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalStructure;
import net.minecraft.world.level.levelgen.structure.structures.ShipwreckStructure;

import com.whichonespink.rtg.config.WorldGenerationPolicies;

/**
 * Filters natural overworld structure candidates according to RTG's exposure settings.
 * Ruined portals and mineshafts use the height limit, while shipwrecks and ocean ruins use sampled open
 * water. Beached shipwrecks are rejected directly when their suppression policy is enabled.
 *
 * <p>Only targeted candidates are assembled for inspection. Accepted candidates reuse the same pieces
 * builder so templates, rotations and random draws aren't selected a second time. Untargeted structures
 * and calls outside the natural structure scope retain the original candidate.
 */
public final class StructurePlacementPolicy {

    private StructurePlacementPolicy() {

    }

    public static Optional<Structure.GenerationStub> filter(Structure structure, Structure.GenerationContext context,
                                                            Optional<Structure.GenerationStub> candidate) {

        if (!GenerationProtection.naturalStructures(context.chunkGenerator()) || candidate.isEmpty()) {
            return candidate;
        }

        var policy = WorldGenerationPolicies.get(context.chunkGenerator()).structures();
        boolean portal = structure instanceof RuinedPortalStructure && policy.suppressExposedRuinedPortals();
        boolean mineshaft = structure instanceof MineshaftStructure && policy.suppressExposedMineshafts();
        boolean wreck = structure instanceof ShipwreckStructure && policy.suppressExposedShipwrecks();
        boolean ruin = structure instanceof OceanRuinStructure && policy.suppressExposedOceanRuins();
        if (!portal && !mineshaft && !wreck && !ruin) {
            return candidate;
        }

        if (wreck && ((ShipwreckStructure) structure).isBeached) {
            return Optional.empty();
        }

        var stub = candidate.orElseThrow();
        var builder = stub.getPiecesBuilder();
        var pieces = builder.build().pieces();
        boolean accepted = !pieces.isEmpty();
        if (accepted) {
            if (wreck || ruin) {
                accepted = new StructureExposure(context).openWater(pieces);
            }
            else {
                accepted = StructureExposure.belowHeightLimit(pieces);
            }
        }

        if (accepted) {

            // Assembly is single-use: preserve selected templates, rotations and random consumption.
            return Optional.of(new Structure.GenerationStub(stub.position(), Either.right(builder)));
        }
        else {
            return Optional.empty();
        }
    }
}
