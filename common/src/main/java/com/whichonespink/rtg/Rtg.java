package com.whichonespink.rtg;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.compat.terrablender.TerraBlenderSurfaces;
import com.whichonespink.rtg.config.network.GenerationProtocol;
import com.whichonespink.rtg.decoration.custom.CustomDecorationRegistry;
import com.whichonespink.rtg.decoration.feature.iceberg.Icebergs;
import com.whichonespink.rtg.decoration.recipe.RecipeRegistry;
import com.whichonespink.rtg.generation.GenerationRuntime;
import com.whichonespink.rtg.region.RegionalRegistry;
import com.whichonespink.rtg.surface.SurfaceRuntime;

/**
 * Initializes RTG's common registrations and startup configuration on both client and dedicated server.
 *
 * <p>This entry point establishes the custom decoration registry, worldgen settings and placement baseline,
 * then registers terrain, surface, decoration and colour runtime support. The individual systems own their
 * generation behaviour and lifecycle hooks. Client-only screens and assets have separate entry points.
 */
public final class Rtg {

    public static final String NAMESPACE = "rtg";

    public static final Logger LOGGER = LoggerFactory.getLogger(NAMESPACE);

    public static Identifier id(String path) {

        return Identifier.fromNamespaceAndPath(NAMESPACE, path);
    }

    public static void initialize() {

        CustomDecorationRegistry.initialize();
        WorldgenConfig.load();
        PlacementDefinitions.baseline();
        TerraBlenderSurfaces.register();
        GenerationRuntime.register();
        Icebergs.register();
        RegionalRegistry.register();
        RecipeRegistry.register();
        SurfaceRuntime.register();
        GrassColourRuntime.register();
        GenerationProtocol.register();
        boolean temporaryWrappers = !Boolean.getBoolean("rtg.disableDensityGraphMapping")
            && !Boolean.getBoolean("rtg.disableDensityWrapperCache")
            && !Boolean.getBoolean("rtg.disableTemporaryDensityWrappers");
        LOGGER.info("Temporary density wrapper tables: {}", temporaryWrappers);
        LOGGER.info("RTG native world preset ready");
    }
}
