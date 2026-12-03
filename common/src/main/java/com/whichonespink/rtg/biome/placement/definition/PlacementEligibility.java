package com.whichonespink.rtg.biome.placement.definition;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonParser;

/**
 * A reusable yes-or-no gate for placement rules, such as whether a site can host a river or wetland.
 * It uses the same compiled conditions and stage inputs as catalogue selection, but doesn't choose a biome.
 *
 * <p>Parsing validates the definition's version, ID and condition format. Runtime checks evaluate conditions
 * in order and stop at the first failure. An empty condition list accepts the site.
 */
public final class PlacementEligibility {

    private final PlacementConditions.Condition[] conditions;

    private PlacementEligibility(PlacementConditions.Condition[] conditions) {

        this.conditions = conditions;
    }

    public boolean matches(PlacementContext context) {

        return PlacementConditions.all(conditions, context);
    }

    public static PlacementEligibility parse(Reader reader) {

        var root = JsonParser.parseReader(reader).getAsJsonObject();
        PlacementJson.fields(root, "version", "id", "when");
        if (root.get("version").getAsDouble() != 1) {
            throw new IllegalArgumentException("Unsupported eligibility version");
        }

        PlacementJson.id(root.get("id").getAsString());
        return new PlacementEligibility(PlacementConditions.conditions(root));
    }

    public static PlacementEligibility load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, PlacementEligibility.class);
        }

        try (var stream = PlacementEligibility.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing eligibility resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid eligibility definition " + resource, exception);
        }
    }
}
