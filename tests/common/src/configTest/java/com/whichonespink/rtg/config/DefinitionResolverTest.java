package com.whichonespink.rtg.config;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.api.definition.DefinitionContributor;
import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionSink;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.InitialBiomeSelection;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitionBuilder;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.config.json5.Json5Document;
import com.whichonespink.rtg.definition.DefinitionLayer;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Checks ordered definition contributions, validation and frozen snapshots.
 *
 * <p>Small fixtures exercise patching, authority order, conflicts, removals and failed batches.
 * The suite also resolves the real placement graph to check integration with typed definitions.
 * Published snapshots must stay isolated from later input mutations.</p>
 */
public final class DefinitionResolverTest {

    private static final DefinitionKey KEY = new DefinitionKey("rtg:surface", "minecraft:forest");
    private static final DefinitionResolver.Origin PACK = new DefinitionResolver.Origin(
        DefinitionResolver.Tier.PACK, 0, "test:pack");

    private DefinitionResolverTest() {

    }

    public static void run() throws IOException {

        partialAndOrderedEdits();
        atomicFailure();
        contributionScope();
        realPlacementGraph();
        placementIsolation();
        decode();
        conflictsAndRemoval();
    }

    private static DefinitionResolver resolver() throws IOException {

        return new DefinitionResolver(Map.of(KEY, json("{surface:{height:4,block:'stone'},colour:'#123456',"
            + "brushes:[{id:'rtg:a',size:2},{id:'rtg:b',size:3}]}")), List.of(DefinitionResolverTest::validate));
    }

    private static void validate(DefinitionView definitions) {

        var document = definitions.document(KEY);
        if (document == null || document.getAsJsonObject("surface").get("height").getAsInt() < 0) {
            throw new IllegalArgumentException("Required surface height must be nonnegative");
        }
    }

    private static void partialAndOrderedEdits() throws IOException {

        var resolver = resolver();
        var patch = json("{surface:{height:9}}");
        var edit = new DefinitionEdit(DefinitionEdit.Action.PATCH, KEY, "", patch, null);
        patch.getAsJsonObject("surface").addProperty("height", 100);
        check(resolver.apply(PACK, "test:partial", List.of(edit)), "Partial patch accepted");
        check(resolver.apply(PACK, "test:insert", List.of(new DefinitionEdit(DefinitionEdit.Action.ADD, KEY,
            "/brushes/@rtg:c", json("{id:'rtg:c',size:4}"), "rtg:b"))), "Ordered insertion");
        check(resolver.apply(PACK, "test:member", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH, KEY,
            "/brushes/@rtg:c", json("{size:7}"), null))), "Entry patch");
        check(resolver.apply(new DefinitionResolver.Origin(DefinitionResolver.Tier.CONFIG, 0, "test:config"),
            "test:priority", List.of(new DefinitionEdit(DefinitionEdit.Action.REPLACE, KEY,
                "/surface/height", new JsonPrimitive(12), null))), "Config wins");
        var result = resolver.freeze();
        var document = result.definitions().document(KEY);
        check(document.getAsJsonObject("surface").get("height").getAsInt() == 12, "Authority order");
        check(document.getAsJsonObject("surface").get("block").getAsString().equals("stone"), "Sibling preserved");
        check(document.get("colour").getAsString().equals("#123456"), "Other definition field preserved");
        var brushes = document.getAsJsonArray("brushes");
        check(brushes.get(1).getAsJsonObject().get("id").getAsString().equals("rtg:c"), "Stable ordering");
        check(brushes.get(1).getAsJsonObject().get("size").getAsInt() == 7, "Entry patch applied");
        document.remove("surface");
        check(result.definitions().document(KEY).has("surface"), "Snapshots defensively copy JSON");
        check(result.accepted().size() == 4 && result.warnings().isEmpty(), "Provenance retained");
        try {
            resolver.freeze();
            throw new AssertionError("Frozen builder reused");
        }
        catch (IllegalStateException expected) {
            check(expected.getMessage().contains("frozen"), "Freeze diagnostic");
        }

        check(resolver().freeze().definitions().document(KEY).getAsJsonObject("surface").get("height").getAsInt()
            == 4, "Independent session baseline");
    }

    private static void atomicFailure() throws IOException {

        var resolver = resolver();
        check(!resolver.apply(PACK, "test:invalid", List.of(
                new DefinitionEdit(DefinitionEdit.Action.REPLACE, KEY, "/colour", new JsonPrimitive("changed"), null),
                new DefinitionEdit(DefinitionEdit.Action.REPLACE, KEY, "/surface/height", new JsonPrimitive(-1), null))),
            "Whole transaction rejected by graph validator");
        String[] paths = {"/brushes/0", "/brushes/@missing", "/bad~2escape", "/brushes/@rtg:a/id"};
        for (int index = 0; index < paths.length; index++) {
            check(!resolver.apply(PACK, "test:path_" + index, List.of(new DefinitionEdit(
                    DefinitionEdit.Action.REPLACE, KEY, paths[index], new JsonPrimitive("bad"), null))),
                "Invalid or identity-changing path rejected");
        }

        check(!resolver.apply(PACK, "test:null", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH, KEY,
            "", json("{colour:null}"), null))), "Null does not silently remove");
        check(!resolver.apply(PACK, "test:array", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH, KEY,
            "", json("{brushes:[]}"), null))), "Lists require explicit replacement");
        var result = resolver.freeze();
        check(result.definitions().document(KEY).get("colour").getAsString().equals("#123456"), "Atomic rollback");
        check(result.warnings().size() == 7 && result.accepted().isEmpty(), "Invalid operations explained");
    }

    private static final class Provider implements DefinitionContributor {

        DefinitionSink retained;
        private final int height;

        Provider(int height) {

            this.height = height;
        }

        @Override
        public void contribute(DefinitionSink definitions) {

            retained = definitions;
            definitions.submit("test:height", List.of(new DefinitionEdit(DefinitionEdit.Action.REPLACE, KEY,
                "/surface/height", new JsonPrimitive(height), null)));
        }
    }

    private static void contributionScope() throws IOException {

        var first = new Provider(7);
        var last = new Provider(8);
        var resolver = resolver();
        resolver.contributors(Map.of("z:provider", last, "a:provider", first));
        try {
            first.retained.submit("test:late", List.of());
            throw new AssertionError("Retained contribution sink accepted");
        }
        catch (IllegalStateException expected) {
            check(expected.getMessage().contains("scope"), "Expired scope diagnostic");
        }

        check(resolver.freeze().definitions().document(KEY).getAsJsonObject("surface").get("height").getAsInt()
            == 8, "Provider order deterministic");
    }

    private static boolean absent(String mod) {

        return false;
    }

    private static void realPlacementGraph() throws IOException {

        var builder = new PlacementDefinitionBuilder(DefinitionResolverTest::absent);
        var resolver = new DefinitionResolver(builder.documents(), List.of(PlacementDefinitions::compile));
        var pristine = resolver.freeze();
        check(PlacementDefinitions.compile(pristine.definitions()).fingerprint().equals(builder.build().fingerprint()),
            "Foundation leaves bundled placement unchanged");
        builder = new PlacementDefinitionBuilder(DefinitionResolverTest::absent);
        resolver = new DefinitionResolver(builder.documents(), List.of(PlacementDefinitions::compile));
        var key = new DefinitionKey("rtg:placement", "rtg:woodland_hosts");
        check(resolver.apply(PACK, "test:woodland", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH, key,
            "/groups/@rtg:woodland~1steep_hosts", json("{priority:101}"), null))), "Real placement group patch");
        check(!resolver.apply(PACK, "test:references", List.of(new DefinitionEdit(DefinitionEdit.Action.REPLACE,
            new DefinitionKey("rtg:placement", "rtg:biome_relationships"), "/groups/catalogue",
            json("{list:[]}").get("list"), null))), "Dangling placement references rejected");
        var result = resolver.freeze();
        check(result.accepted().size() == 1 && result.warnings().size() == 1,
            "Placement rollback preserves prior edit");
        PlacementDefinitions.compile(result.definitions());
    }

    private static void placementIsolation() throws IOException {

        var baseline = new PlacementDefinitionBuilder(DefinitionResolverTest::absent).build();
        var resolver = new DefinitionResolver(baseline.documents(), List.of(PlacementDefinitions::compile));
        var key = new DefinitionKey("rtg:placement", "rtg:ocean_shelves");
        var candidates = json("{entries:[{biome:'minecraft:warm_ocean',family:'S',priority:0,when:[]}]}")
            .get("entries");
        check(resolver.apply(PACK, "test:warm", List.of(new DefinitionEdit(DefinitionEdit.Action.REPLACE,
            key, "/groups/@rtg:ocean_shelves/candidates", candidates, null))), "World-specific ocean rule");
        var changed = PlacementDefinitions.compile(resolver.freeze().definitions());
        var original = new InitialBiomeSelection(baseline);
        var modified = new InitialBiomeSelection(changed);
        var signals = new TerrainSignals(-.5, 0, -.7, 0, .3, .5, 0);
        for (int pass = 0; pass < 100; pass++) {
            check(original.choose(signals, 50, 320).biome().equals("frozen_ocean"), "Baseline remains frozen");
            check(modified.choose(signals, 50, 320).biome().equals("warm_ocean"), "Changed world uses its rule");
        }

        check(!baseline.fingerprint().equals(changed.fingerprint()), "Map cache identifies definition changes");
        var detached = changed.documents();
        detached.get(key).addProperty("version", 99);
        check(changed.documents().get(key).get("version").getAsInt() == 1, "Published documents are detached");
    }

    private static void conflictsAndRemoval() throws IOException {

        var resolver = resolver();
        var extra = new DefinitionKey("rtg:surface", "test:extra");
        var add = new DefinitionEdit(DefinitionEdit.Action.ADD, extra, "", json("{value:1}"), null);
        check(resolver.apply(PACK, "test:add", List.of(add)), "Add definition");
        check(!resolver.apply(PACK, "test:duplicate", List.of(add)), "Duplicate add requires explicit replacement");
        check(!resolver.apply(PACK, "test:add", List.of(add)), "Transaction id cannot be reused");
        check(resolver.apply(PACK, "test:remove", List.of(
            new DefinitionEdit(DefinitionEdit.Action.REMOVE, extra, "", null, null))), "Explicit removal");
        check(resolver.apply(PACK, "test:nullable", List.of(new DefinitionEdit(DefinitionEdit.Action.REPLACE,
            KEY, "/colour", JsonNull.INSTANCE, null))), "Explicit nullable replacement");
        try {
            resolver.apply(new DefinitionResolver.Origin(DefinitionResolver.Tier.MOD, 0, "test:late"),
                "test:late", List.of(add));
            throw new AssertionError("Out-of-order layer accepted");
        }
        catch (IllegalStateException expected) {
            check(expected.getMessage().contains("priority"), "Priority diagnostic");
        }

        var result = resolver.freeze();
        check(result.definitions().document(extra) == null, "Removed definition absent");
        check(result.definitions().document(KEY).get("colour").isJsonNull(), "Null is a value, not removal");
    }

    private static void decode() throws IOException {

        var layer = DefinitionLayer.decode(json("{version:1,transactions:[{id:'test:bad',edits:[]},"
            + "{id:'test:valid',edits:[{action:'patch',type:'rtg:surface',definition:'minecraft:forest',"
            + "path:'',value:{colour:'#abcdef'}}]}]}"), "pack/resource.json");
        check(layer.transactions().size() == 1 && layer.warnings().size() == 1, "Bad transaction isolated on decode");
        var resolver = resolver();
        for (var transaction : layer.transactions()) {
            check(resolver.apply(PACK, transaction.id(), transaction.edits()), "Shared document/API edit semantics");
        }

        check(resolver.freeze().definitions().document(KEY).get("colour").getAsString().equals("#abcdef"),
            "Decoded layer resolves");
    }

    private static JsonObject json(String source) throws IOException {

        return Json5Document.parse(source).values();
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
