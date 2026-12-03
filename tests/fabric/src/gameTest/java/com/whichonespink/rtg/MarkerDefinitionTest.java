package com.whichonespink.rtg;

import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.MarkerDefinitions;

/**
 * Checks marker definition patches, material references and numeric bounds.
 *
 * <p>Applies valid and invalid transactions through the definition resolver, then checks that rejected edits leave
 * the accepted marker settings and unrelated defaults intact.
 */
public final class MarkerDefinitionTest {

    public static void run() {

        var resolver = new DefinitionResolver(MarkerDefinitions.documents(), List.of(new MarkerDefinitions()));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:markers");
        var patch = new JsonObject();
        patch.addProperty("block", "minecraft:coarse_dirt");
        patch.addProperty("minimumBlocks", 1);
        patch.addProperty("maximumBlocks", 2);
        patch.addProperty("radius", 1);
        require(resolver.apply(origin, "test:material", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH,
            MarkerDefinitions.KEY, "/azalea", patch, null))), "Valid marker partial edit");
        for (var invalid : List.of(
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, MarkerDefinitions.KEY, "/azalea/block",
                new JsonPrimitive("missing:block"), null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, MarkerDefinitions.KEY, "/azalea/block",
                new JsonPrimitive("minecraft:chest"), null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, MarkerDefinitions.KEY, "/azalea/block",
                new JsonPrimitive("minecraft:water"), null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, MarkerDefinitions.KEY, "/azalea/radius",
                new JsonPrimitive(1.5), null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, MarkerDefinitions.KEY, "/azalea/radius",
                new JsonPrimitive(1000), null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, MarkerDefinitions.KEY, "/azalea/maximumBlocks",
                new JsonPrimitive(0), null))) {
            require(!resolver.apply(origin, "test:invalid_" + invalid.value(), List.of(invalid)),
                "Invalid marker edit rolls back");
        }

        var resolved = MarkerDefinitions.resolve(resolver.freeze().definitions());
        require(resolved.azalea().block().is(Blocks.COARSE_DIRT) && resolved.azalea().maximumBlocks() == 2,
            "Valid settings survive later rejected edits");
        require(resolved.trailRuins().block().is(Blocks.SUSPICIOUS_GRAVEL), "Unrelated markers retain defaults");
        System.out.println("SMOKE PASS: marker definition patches, bounds, references and rollback");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
