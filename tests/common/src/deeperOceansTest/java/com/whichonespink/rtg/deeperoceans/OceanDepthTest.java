package com.whichonespink.rtg.deeperoceans;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.api.definition.DefinitionContributor;
import com.whichonespink.rtg.api.definition.DefinitionSink;
import com.whichonespink.rtg.definition.DefinitionLayer;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.DefinitionSnapshot;
import com.whichonespink.rtg.definition.WorldAddonSettings;
import com.whichonespink.rtg.test.CheckReport;

/**
 * Checks the addon's creation-only contract and definition layering without opening player saves.
 */
public final class OceanDepthTest {

    private static final String ID = "rtg_deeper_oceans";

    public static void main(String[] args) throws Exception {

        Path root = Path.of(args[0]);
        Path output = Path.of(args[1]);
        var report = new CheckReport("Deeper Oceans", output.resolve("index.html"), output.resolve("TEST-depth.xml"),
            List.of("World lifecycle", "Definition parity and precedence", "Settings validation"));
        try {
            report.start("World lifecycle");
            lifecycle(output);
            report.passed();
            report.start("Definition parity and precedence");
            definitions(root);
            report.passed();
            report.start("Settings validation");
            validation();
            report.passed();
            report.complete();
        }
        catch (Throwable exception) {
            report.failed(exception);
            throw exception;
        }
    }

    private static JsonObject defaults() {

        return OceanDepthSettings.defaults().json();
    }

    private static JsonObject forbiddenDefaults() {

        throw new AssertionError("An existing world must not read instance defaults");
    }

    private static void lifecycle(Path output) throws Exception {

        Path old = output.resolve("old-world");
        check(WorldAddonSettings.load(old, ID, false, Map.of(), OceanDepthTest::forbiddenDefaults) == null,
            "Old worlds don't opt in");
        check(!Files.exists(old), "No file created for an old world");
        Path first = output.resolve("first");
        var chosen = new OceanDepthSettings(1, -5, 3).json();
        var saved = WorldAddonSettings.load(first, ID, true, Map.of(ID, chosen.toString()),
            OceanDepthTest::forbiddenDefaults);
        check(saved.equals(chosen), "Explicit creation choices beat instance defaults");
        saved.addProperty("oceanDepth", 50);
        check(WorldAddonSettings.load(first, ID, false, Map.of(), OceanDepthTest::forbiddenDefaults).equals(chosen),
            "Reopen retains an independent saved copy");
        Path second = output.resolve("second");
        check(WorldAddonSettings.load(second, ID, true, Map.of(), OceanDepthTest::defaults).equals(defaults()),
            "Dedicated creation captures defaults independently");
        check(WorldAddonSettings.hasSavedChoices(first), "Removed addons still require baseline recompilation");
        check(!WorldAddonSettings.hasSavedChoices(old), "Unmodified worlds keep their existing compilation path");
        check(WorldAddonSettings.load(first, ID, false, Map.of(), OceanDepthTest::forbiddenDefaults).equals(chosen),
            "Reinstallation restores choices without changing defaults");
        Files.writeString(first.resolve("rtg/addons/" + ID + ".json"), "null");
        boolean rejected = false;
        try {
            WorldAddonSettings.load(first, ID, false, Map.of(), OceanDepthTest::forbiddenDefaults);
        }
        catch (Exception exception) {
            rejected = true;
        }

        check(rejected, "Malformed saved choices don't silently reset");
    }

    private static void definitions(Path root) throws Exception {

        JsonObject approved = JsonParser.parseString(Files.readString(root.resolve(
            "common/src/main/resources/data/rtg/baseline_v1/approved_settings.json"))).getAsJsonObject();
        var coast = approved.getAsJsonObject("coast");
        check(coast.get("oceanFloor").getAsDouble() == 27 && coast.get("shelfHeight").getAsDouble() == 49,
            "Baseline changed. Review addon limits and pack parity");
        var documents = Map.of(OceanDepthDefinitions.TERRAIN, approved);
        var baseline = new DefinitionSnapshot(documents);
        var addon = new DefinitionResolver(documents, List.of());
        addon.contributors(Map.of(ID + ":world_definitions", new Contribution(defaults(), baseline)));
        var layer = DefinitionLayer.decode(JsonParser.parseString(Files.readString(root.resolve(
            "examples/deeper-oceans/pack/data/rtg_deeper_oceans/rtg/definitions/depth.json"))).getAsJsonObject(), "pack");
        check(layer.warnings().isEmpty() && layer.transactions().size() == 1, "Valid pack schema");
        var pack = new DefinitionResolver(documents, List.of());
        for (var transaction : layer.transactions()) {
            check(pack.apply(new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "pack"),
                transaction.id(), transaction.edits()), "Pack transaction accepted");
        }

        var addonResult = addon.freeze();
        var packResult = pack.freeze();
        check(addonResult.warnings().isEmpty(), "Addon transaction accepted");
        check(addonResult.definitions().document(OceanDepthDefinitions.TERRAIN)
            .equals(packResult.definitions().document(OceanDepthDefinitions.TERRAIN)), "Default addon/pack parity");
        var changed = approved.deepCopy();
        changed.getAsJsonObject("coast").addProperty("oceanFloor", 10.0);
        changed.getAsJsonObject("coast").addProperty("shelfHeight", 40.0);
        check(changed.equals(addonResult.definitions().document(OceanDepthDefinitions.TERRAIN)),
            "Only the two coast values change");
        var both = new DefinitionResolver(documents, List.of());
        both.contributors(Map.of(ID + ":world_definitions",
            new Contribution(new OceanDepthSettings(1, -5, -5).json(), baseline)));
        for (var transaction : layer.transactions()) {
            check(both.apply(new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "pack"),
                transaction.id(), transaction.edits()), "Pack override accepted");
        }

        check(both.freeze().definitions().document(OceanDepthDefinitions.TERRAIN).equals(changed), "Pack wins");
        var removed = new DefinitionResolver(documents, List.of()).freeze();
        check(removed.definitions().document(OceanDepthDefinitions.TERRAIN).equals(approved),
            "Absent addon resolves unchanged baseline");
        var reopened = new DefinitionResolver(documents, List.of());
        reopened.contributors(Map.of(ID + ":world_definitions", new Contribution(defaults(), baseline)));
        check(reopened.freeze().definitions().document(OceanDepthDefinitions.TERRAIN).equals(changed),
            "Reopen never accumulates adjustment");
    }

    private static void validation() {

        check(OceanDepthSettings.read(defaults()).equals(OceanDepthSettings.defaults()), "Round trip");
        check(OceanDepthSettings.label(0).equals("Normal RTG depth"), "Normal label");
        check(OceanDepthSettings.label(-1).equals("1 block shallower"), "Shallower label");
        check(OceanDepthSettings.label(17).equals("17 blocks deeper"), "Deeper label");
        for (int[] values : new int[][]{{1, -24, 9}, {1, 58, 9}, {1, 17, -14}, {1, 17, 36}, {2, 17, 9}}) {
            boolean rejected = false;
            try {
                new OceanDepthSettings(values[0], values[1], values[2]);
            }
            catch (IllegalArgumentException exception) {
                rejected = true;
            }

            check(rejected, "Depth bounds and schema version");
        }
    }

    private record Contribution(JsonObject settings, DefinitionSnapshot baseline) implements DefinitionContributor {

        @Override
        public void contribute(DefinitionSink sink) {

            new OceanDepthDefinitions().contribute(settings, baseline, sink);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private OceanDepthTest() {

    }
}
