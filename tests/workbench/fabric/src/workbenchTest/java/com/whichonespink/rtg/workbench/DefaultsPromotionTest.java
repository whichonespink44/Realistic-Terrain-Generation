package com.whichonespink.rtg.workbench;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.workbench.promotion.DefaultsPromotion;
import com.whichonespink.rtg.workbench.promotion.DefaultsPromotionFailureTest;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;

/**
 * Checks selective promotion and source conflicts in disposable source fixtures.
 */
public final class DefaultsPromotionTest {

    public static void main(String[] arguments) throws Exception {

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path project = Path.of("").toAbsolutePath();
        Path parent = project.resolve("build/promotion-tests");
        Files.createDirectories(parent);
        Path fixture = Files.createTempDirectory(parent, "source-");
        Files.createDirectories(fixture.resolve("workbench/common"));
        Files.createDirectories(fixture.resolve("gradle"));
        Files.writeString(fixture.resolve("settings.gradle"), "// disposable promotion fixture\n");
        Path resources = project.resolve("common/src/main/resources/data/rtg");
        Path sourceSnapshot = resources.resolve("baseline_v1/approved_settings.json");
        byte[] sourceBefore = Files.readAllBytes(sourceSnapshot);
        try (var paths = Files.walk(resources)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                Path output = fixture.resolve(project.relativize(path));
                Files.createDirectories(output.getParent());
                Files.copy(path, output);
            }
        }

        Files.copy(project.resolve("gradle/approved-defaults.json"), fixture.resolve("gradle/approved-defaults.json"),
            StandardCopyOption.REPLACE_EXISTING);
        Path snapshot = fixture.resolve("common/src/main/resources/data/rtg/baseline_v1/approved_settings.json");
        JsonObject baseline = JsonParser.parseString(Files.readString(snapshot)).getAsJsonObject();
        GenerationSettings unchanged = new Gson().fromJson(baseline, GenerationSettings.class);
        var equivalent = DefaultsPromotion.review(fixture, unchanged);
        check(equivalent.changes().isEmpty() && equivalent.missingEntries().isEmpty(),
            "Implicit and explicit defaults compare equally");
        check(DefaultsPromotion.selected(equivalent, Set.of()).equals(baseline),
            "Comparison leaves omitted source defaults untouched");
        var ground = unchanged.surface().ground();
        var variant = SurfaceOverride.empty().with("base.depth", 4);
        var forest = ground.variant("minecraft:forest", "rtg:young_woodland", variant);
        var both = forest.variant("minecraft:grove", unchanged.regions().variants("minecraft:grove").getFirst().id(),
            variant);
        var regional = DefaultsPromotion.review(fixture, unchanged.withSurface(unchanged.surface().ground(both)));
        var selectedForest = DefaultsPromotion.selected(regional, Set.of("minecraft:forest/surfaces"));
        var promoted = new Gson().fromJson(selectedForest, GenerationSettings.class);
        check(promoted.surface().ground().equals(forest), "Surface promotion includes only the chosen biome variants");

        JsonObject surfaceChange = baseline.deepCopy();
        JsonObject frozenBase = surfaceChange.getAsJsonObject("surface").getAsJsonObject("ground")
            .getAsJsonObject("base").getAsJsonObject("minecraft:frozen_peaks");
        String filler = frozenBase.get("filler").getAsString();
        if (filler.equals("minecraft:packed_ice")) {
            frozenBase.addProperty("filler", "minecraft:snow_block");
        }
        else {
            frozenBase.addProperty("filler", "minecraft:packed_ice");
        }

        surfaceChange.getAsJsonObject("surface").getAsJsonObject("ground").getAsJsonObject("features")
            .getAsJsonObject("minecraft:frozen_peaks").getAsJsonObject("treatment").getAsJsonObject("rock")
            .addProperty("enabled", false);
        var surfaceReview = DefaultsPromotion.review(fixture,
            new Gson().fromJson(surfaceChange, GenerationSettings.class));
        check(surfaceReview.changes().size() == 1
                && surfaceReview.changes().getFirst().id().equals("minecraft:frozen_peaks/surfaces")
                && surfaceReview.changes().getFirst().paths().size() == 2,
            "Biome base and rock settings share one surface group");
        check(DefaultsPromotion.selected(surfaceReview, Set.of("minecraft:frozen_peaks/surfaces"))
            .equals(surfaceChange), "Biome surface selection includes only its changed settings");

        JsonObject initialChange = baseline.deepCopy();
        var initial = initialChange.getAsJsonObject("surface").getAsJsonObject("ground").getAsJsonObject("initialSnow");
        initial.getAsJsonObject("minecraft:grove").addProperty("mode", "DISABLED");
        var groveOnly = initialChange.deepCopy();
        initial.getAsJsonObject("minecraft:frozen_peaks").addProperty("mode", "VANILLA");
        var initialReview = DefaultsPromotion.review(fixture,
            new Gson().fromJson(initialChange, GenerationSettings.class));
        check(DefaultsPromotion.selected(initialReview, Set.of("minecraft:grove/surfaces")).equals(groveOnly),
            "Initial snowfall can be promoted for one biome");

        JsonObject snowChange = baseline.deepCopy();
        JsonObject snow = snowChange.getAsJsonObject("surface").getAsJsonObject("ground").getAsJsonObject(
            "steppedSnow");
        snow.addProperty("minecraft:snowy_slopes", false);
        JsonObject slopesOnly = snowChange.deepCopy();
        snow.addProperty("minecraft:snowy_plains", false);
        var snowReview = DefaultsPromotion.review(fixture, new Gson().fromJson(snowChange, GenerationSettings.class));
        check(DefaultsPromotion.selected(snowReview, Set.of("minecraft:snowy_slopes/surfaces")).equals(slopesOnly),
            "Snowy Slopes stepped snow can be promoted independently of Snowy Plains");

        JsonObject applied = baseline.deepCopy();
        JsonObject recipes = applied.getAsJsonObject("decorations").getAsJsonObject("biomes");
        recipes.getAsJsonObject("minecraft:windswept_savanna").addProperty("suppressAll", true);
        recipes.getAsJsonObject("minecraft:desert").addProperty("suppressAll", true);
        applied.getAsJsonObject("colours").getAsJsonObject("global").addProperty("water", "#FF00FF");
        GenerationSettings settings = new Gson().fromJson(applied, GenerationSettings.class);
        var review = DefaultsPromotion.review(fixture, settings);
        Set<String> selection = Set.of("minecraft:windswept_savanna/decorations");
        JsonObject selected = DefaultsPromotion.selected(review, selection);
        check(selected.get("colours").equals(baseline.get("colours")), "Unselected water remains unchanged");
        check(selected.getAsJsonObject("decorations").getAsJsonObject("biomes").get("minecraft:desert")
                .equals(baseline.getAsJsonObject("decorations").getAsJsonObject("biomes").get("minecraft:desert")),
            "Unselected desert remains unchanged");
        boolean rejected = false;
        try {
            DefaultsPromotion.selected(review, Set.of("unknown"));
        }
        catch (java.io.IOException expected) {
            rejected = true;
        }

        check(rejected, "Unknown selections rejected");
        String originalSnapshot = Files.readString(snapshot);
        Files.writeString(snapshot, originalSnapshot + "\n");
        rejected = false;
        try {
            DefaultsPromotion.promote(review, selection, settings);
        }
        catch (java.io.IOException expected) {
            rejected = true;
        }

        check(rejected, "Source conflict rejected before writes");
        Files.writeString(snapshot, originalSnapshot);
        review = DefaultsPromotion.review(fixture, settings);
        var result = DefaultsPromotion.promote(review, selection, settings);
        check(result.backup() != null && Files.exists(result.backup().resolve("complete.txt")),
            "Recovery backup completed");
        JsonObject installed = JsonParser.parseString(Files.readString(snapshot)).getAsJsonObject();
        check(installed.equals(selected), "Only selected settings installed");
        var again = DefaultsPromotion.review(fixture, settings);
        for (DefaultsPromotion.Change change : again.changes()) {
            check(!change.id().equals("minecraft:windswept_savanna/decorations"), "Promoted selection is unchanged");
        }

        allCategories(project, parent);
        check(Arrays.equals(sourceBefore, Files.readAllBytes(sourceSnapshot)), "Real source remains untouched");
        System.out.println(
            "PASS selective promotion, source conflict, recovery backup and repeat comparison: " + fixture);
    }

    private static void allCategories(Path project, Path parent) throws Exception {

        Path fixture = copyFixture(project, parent);
        String snapshotName = "common/src/main/resources/data/rtg/baseline_v1/approved_settings.json";
        JsonObject input = JsonParser.parseString(Files.readString(fixture.resolve(snapshotName))).getAsJsonObject();
        input.addProperty("elevation", 0.05);
        input.getAsJsonObject("world").addProperty("climateBreadth", 1.1);
        input.getAsJsonObject("surface").getAsJsonObject("ground").getAsJsonObject("water")
            .getAsJsonObject("beds").addProperty("enabled", false);
        input.getAsJsonObject("surface").getAsJsonObject("ground").getAsJsonObject("features")
            .getAsJsonObject("minecraft:stony_peaks").getAsJsonObject("treatment").getAsJsonObject("rock")
            .addProperty("enabled", false);
        input.getAsJsonObject("surface").getAsJsonObject("ground").getAsJsonObject("biomes")
            .remove("minecraft:windswept_forest");
        input.getAsJsonObject("decorations").getAsJsonObject("biomes").remove("minecraft:desert");
        input.getAsJsonObject("colours").getAsJsonObject("global").addProperty("water", "#FF00FF");
        input.getAsJsonObject("colours").getAsJsonObject("biomes").remove("terrestria:volcanic_island");
        JsonObject variations = input.getAsJsonObject("colours").getAsJsonObject("grassVariation")
            .getAsJsonObject("biomes");
        JsonObject variation = variations.entrySet().iterator().next().getValue().getAsJsonObject().deepCopy();
        variation.addProperty("strength", 0.1);
        variations.add("terrestria:volcanic_island", variation);
        GenerationSettings settings = new Gson().fromJson(input, GenerationSettings.class);
        var review = DefaultsPromotion.review(fixture, settings);
        Set<String> all = new LinkedHashSet<>(DefaultsPromotion.changedSelections(review));
        check(all.containsAll(Set.of("global/terrain", "global/world", "global/surfaces", "global/colours",
                "minecraft:stony_peaks/surfaces", "terrestria:volcanic_island/colours")),
            "Actual terrain, world, surface and colour changes are selectable");
        check(review.missingEntries().size() == 3, "Missing biome entries are separated from edits");
        JsonObject withoutRemovals = DefaultsPromotion.selected(review, all);
        check(withoutRemovals.getAsJsonObject("decorations").getAsJsonObject("biomes").has("minecraft:desert"),
            "Select all changes preserves missing recipes");
        check(withoutRemovals.getAsJsonObject("colours").getAsJsonObject("biomes").has("terrestria:volcanic_island"),
            "A changed category preserves a missing entry in the same category");
        for (var missing : review.missingEntries()) {
            check(!all.contains(missing.id()), "Bulk selection excludes missing entries");
            all.add(missing.id());
        }

        JsonObject selected = DefaultsPromotion.selected(review, all);
        check(new Gson().toJsonTree(new Gson().fromJson(selected, GenerationSettings.class))
            .equals(new Gson().toJsonTree(settings)), "Explicit removals plus edits reproduce applied settings");
        boolean rejected = false;
        try {
            DefaultsPromotion.promote(review, all, settings.withElevation(0.1));
        }
        catch (java.io.IOException expected) {
            rejected = true;
        }

        check(rejected, "Applied-setting drift is rejected");
        check(DefaultsPromotion.promote(review, Set.of(), settings).files().isEmpty(), "Empty selection is a no-op");
        DefaultsPromotionFailureTest.run(fixture, settings, all);
        long started = System.nanoTime();
        var result = DefaultsPromotion.promote(review, all, settings);
        System.out.println("Select all promotion: " + (System.nanoTime() - started) / 1_000_000 + " ms");
        check(DefaultsPromotion.review(fixture, settings).changes().isEmpty(), "All promoted groups become unchanged");
        verifyManifest(fixture);
        JsonObject installed = JsonParser.parseString(
            Files.readString(fixture.resolve(snapshotName))).getAsJsonObject();
        Path features = fixture.resolve("common/src/main/resources/data/rtg/worldgen/configured_feature/baseline_v1");
        check(JsonParser.parseString(Files.readString(features.resolve("decoration_recipe.json")))
            .getAsJsonObject().get("config").equals(installed.get("decorations")), "Recipe codec agrees with snapshot");
        check(JsonParser.parseString(Files.readString(features.resolve("surface_rules.json")))
                .getAsJsonObject().get("config").equals(installed.getAsJsonObject("surface").get("ground")),
            "Surface codec agrees with snapshot");
        sourceEditing(project, parent);
        System.out.println("PASS all categories, removals, inheritance, drift and explicit source Apply");
    }

    private static void sourceEditing(Path project, Path parent) throws Exception {

        Path fixture = copyFixture(project, parent);
        Path snapshot = fixture.resolve("common/src/main/resources/data/rtg/baseline_v1/approved_settings.json");
        byte[] before = Files.readAllBytes(snapshot);
        long seed = 47291;
        GenerationSettings initial = GenerationSettingsStore.open(seed, fixture);
        JsonObject edited = new Gson().toJsonTree(initial).getAsJsonObject();
        edited.getAsJsonObject("colours").getAsJsonObject("global").addProperty("water", "#FF00FF");
        JsonObject frozen = edited.getAsJsonObject("surface").getAsJsonObject("ground")
            .getAsJsonObject("base").getAsJsonObject("minecraft:frozen_peaks");
        String filler = frozen.get("filler").getAsString();
        if (filler.equals("minecraft:packed_ice")) {
            frozen.addProperty("filler", "minecraft:snow_block");
        }
        else {
            frozen.addProperty("filler", "minecraft:packed_ice");
        }

        Path noise = fixture.resolve(
            "common/src/main/resources/data/rtg/worldgen/noise_settings/baseline_v1/terrain.json");
        JsonObject noiseBefore = JsonParser.parseString(Files.readString(noise)).getAsJsonObject();
        GenerationSettings next = new Gson().fromJson(edited, GenerationSettings.class);
        String biome = "minecraft:forest";
        String id = next.regions().variants(biome).getFirst().id();
        var base = Treatment.from(next.surface().ground(), biome);
        var overrides = SurfaceOverride.empty().with("base.depth", 4).with("mixes", List.of())
            .active("mixes", false, base).paused(true);
        var book = next.surface().ground().variant(biome, id, overrides);
        next = next.withSurface(next.surface().ground(book));
        GenerationSettingsStore.save(seed, next);
        check(Arrays.equals(before, Files.readAllBytes(snapshot)), "Editing does not write source files");
        check(GenerationSettingsStore.changed(seed, next), "Unapplied edits are detected");
        GenerationSettingsStore.discard(seed);
        check(new Gson().toJsonTree(GenerationSettingsStore.open(seed, fixture)).equals(new Gson().toJsonTree(initial)),
            "Discard reloads source defaults without reusing edits");
        GenerationSettingsStore.save(seed, next);
        var result = GenerationSettingsStore.apply(seed, next);
        check(!result.files().isEmpty() && !GenerationSettingsStore.changed(seed, next),
            "Apply writes defaults and clears unapplied state");
        verifyManifest(fixture);
        JsonObject noiseAfter = JsonParser.parseString(Files.readString(noise)).getAsJsonObject();
        check(noiseBefore.get("noise_router").equals(noiseAfter.get("noise_router")),
            "Surface edits preserve the shipped density router");
        check(!noiseBefore.get("surface_rule").equals(noiseAfter.get("surface_rule")),
            "Surface edits update the generated surface rule");
        JsonObject installed = JsonParser.parseString(Files.readString(snapshot)).getAsJsonObject();
        check(
            installed.getAsJsonObject("colours").getAsJsonObject("global").get("water").getAsString().equals("#FF00FF"),
            "Apply installs the edited water colour");
        check(installed.get("decorations").equals(JsonParser.parseString(new String(before, StandardCharsets.UTF_8))
            .getAsJsonObject().get("decorations")), "Apply preserves unrelated source recipes");
        GenerationSettingsStore.save(seed, initial);
        check(GenerationSettingsStore.changed(seed, initial), "Edits after Apply are unsaved");
        GenerationSettingsStore.discard(seed);
        var reopened = GenerationSettingsStore.open(seed, fixture);
        check(overrides.equals(reopened.surface().ground().variants(biome).get(id)),
            "Apply and reopen retain master inheritance and individual switches");
        check(new Gson().toJsonTree(reopened).equals(new Gson().toJsonTree(next)),
            "Discard after Apply retains the saved defaults");
        check(!GenerationSettingsStore.changed(seed, reopened), "Reopening saved defaults does not prompt to Apply");
        var external = DefaultsPromotion.review(fixture, initial);
        DefaultsPromotion.promote(external, DefaultsPromotion.changedSelections(external), initial);
        byte[] externalBytes = Files.readAllBytes(snapshot);
        boolean rejected = false;
        try {
            GenerationSettingsStore.apply(seed, next);
        }
        catch (java.io.IOException expected) {
            rejected = true;
        }

        check(rejected && Arrays.equals(externalBytes, Files.readAllBytes(snapshot)),
            "External source edits stop Apply without overwriting them");
        GenerationSettingsStore.discard(seed);
    }

    private static Path copyFixture(Path project, Path parent) throws Exception {

        Path target = Files.createTempDirectory(parent, "source-");
        Files.createDirectories(target.resolve("workbench/common"));
        Files.createDirectories(target.resolve("gradle"));
        Files.writeString(target.resolve("settings.gradle"), "// disposable promotion fixture\n");
        Path resources = project.resolve("common/src/main/resources/data/rtg");
        Path sourceSnapshot = resources.resolve("baseline_v1/approved_settings.json");
        byte[] sourceBefore = Files.readAllBytes(sourceSnapshot);
        try (var paths = Files.walk(resources)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                Path output = target.resolve(project.relativize(path));
                Files.createDirectories(output.getParent());
                Files.copy(path, output);
            }
        }

        Files.copy(project.resolve("gradle/approved-defaults.json"), target.resolve("gradle/approved-defaults.json"));
        return target;
    }

    private static void verifyManifest(Path project) throws Exception {

        JsonObject hashes = JsonParser.parseString(Files.readString(project.resolve("gradle/approved-defaults.json")))
            .getAsJsonObject().getAsJsonObject("files");
        for (String name : hashes.keySet()) {
            byte[] bytes = Files.readString(project.resolve(name)).replace("\r\n", "\n").getBytes(
                StandardCharsets.UTF_8);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            check(hash.equals(hashes.get(name).getAsString()), "Approved checksum matches: " + name);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private DefaultsPromotionTest() {

    }
}
