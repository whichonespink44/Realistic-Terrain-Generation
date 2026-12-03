package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.whichonespink.rtg.biome.placement.definition.PlacementCandidateTest;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogueTest;
import com.whichonespink.rtg.biome.placement.definition.PlacementConditionsTest;
import com.whichonespink.rtg.biome.placement.definition.PlacementJsonTest;
import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.test.CheckReport;

/**
 * Runs the standalone configuration and placement-definition checks.
 *
 * <p>The suite creates fixtures beneath the supplied test directory and exercises parsing,
 * editing, recovery and definition compilation without opening a Minecraft world. Its own checks
 * cover file snapshots, bounded reads, recovery retention and creation-setting ranges.</p>
 */
public final class ConfigFoundationTest {

    private ConfigFoundationTest() {

    }

    public static void main(String[] arguments) throws IOException {

        List<String> groups = new ArrayList<>(List.of(
            "Fixture setup",
            "JSON5 documents",
            "Config drafts",
            "Config editing sessions",
            "Biome editing",
            "Config recovery",
            "Settings loading",
            "Generation presets and world persistence",
            "Colour settings",
            "Colour editing",
            "Definition resolution",
            "Placement definition compilation",
            "Placement definition building",
            "Placement conditions",
            "Placement JSON",
            "Placement candidates",
            "Placement catalogue"));
        if (arguments.length > 1) {
            groups.add("Syntax fixtures");
        }

        groups.addAll(List.of("Creation ranges", "File round trips and backups", "Recovery retention",
            "Changed file detection", "Malformed encoding", "Bounded reads", "Fixture cleanup"));
        CheckReport report = new CheckReport("Config foundation",
            Path.of(System.getProperty("rtg.tests.html", "build/reports/config-foundation/index.html")),
            Path.of(System.getProperty("rtg.tests.xml", "build/test-results/config-foundation/TEST-config.xml")),
            groups);
        try {
            report.start("Fixture setup");
            Path parent = Path.of(arguments[0]);
            Files.createDirectories(parent);
            Path directory = Files.createTempDirectory(parent, "config-");
            report.passed();

            report.start("JSON5 documents");
            Json5DocumentTest.run(directory);
            report.passed();

            report.start("Config drafts");
            ConfigEditDraftTest.run(directory);
            report.passed();

            report.start("Config editing sessions");
            ConfigEditingSessionTest.run(directory);
            report.passed();

            report.start("Biome editing");
            BiomeEditingTest.run(directory);
            report.passed();

            report.start("Config recovery");
            ConfigRecoveryTest.run(directory);
            report.passed();

            report.start("Settings loading");
            SettingsLoaderTest.run(directory);
            report.passed();

            report.start("Generation presets and world persistence");
            GenerationPoliciesTest.run(directory);
            report.passed();

            report.start("Colour settings");
            ColourSettingsTest.run(directory);
            report.passed();

            report.start("Colour editing");
            ColourEditingTest.run(directory);
            report.passed();

            report.start("Definition resolution");
            DefinitionResolverTest.run();
            report.passed();

            report.start("Placement definition compilation");
            PlacementDefinitionCompilerTest.run();
            report.passed();

            report.start("Placement definition building");
            PlacementDefinitionBuilderTest.run();
            report.passed();

            report.start("Placement conditions");
            PlacementConditionsTest.run();
            report.passed();

            report.start("Placement JSON");
            PlacementJsonTest.run();
            report.passed();

            report.start("Placement candidates");
            PlacementCandidateTest.run();
            report.passed();

            report.start("Placement catalogue");
            PlacementCatalogueTest.run();
            report.passed();

            if (arguments.length > 1) {
                report.start("Syntax fixtures");
                Json5DocumentTest.syntaxFixtures(Path.of(arguments[1]));
                report.passed();
            }

            report.start("Creation ranges");
            creationRanges();
            report.passed();

            report.start("File round trips and backups");
            roundTripAndBackup(directory);
            report.passed();

            report.start("Recovery retention");
            recoveryRetention(directory);
            report.passed();

            report.start("Changed file detection");
            changedFile(directory);
            report.passed();

            report.start("Malformed encoding");
            malformedEncoding(directory);
            report.passed();

            report.start("Bounded reads");
            boundedRead(directory);
            report.passed();

            report.start("Fixture cleanup");
            try (var files = Files.walk(directory)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }

            report.passed();
            report.complete();
        }
        catch (IOException | RuntimeException | Error failure) {
            report.failed(failure);
            throw failure;
        }

        System.out.println("Config foundation checks passed");
    }

    private static void creationRanges() {

        check(CreationSettings.defaults().equals(new CreationSettings(1, 1, 0, 1)), "Approved defaults");
        CreationSettings.Range[] ranges = {
            CreationSettings.BIOME_REGION_SIZE, CreationSettings.CONTINENTAL_SIZE,
            CreationSettings.LAND_OCEAN_BALANCE, CreationSettings.RIVER_SPACING
        };
        for (var range : ranges) {
            check(range.accepts(range.minimum()), "Minimum included: " + range.key());
            check(range.accepts(range.maximum()), "Maximum included: " + range.key());
            double[] invalid = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                Math.nextDown(range.minimum()), Math.nextUp(range.maximum())};
            for (double value : invalid) {
                check(!range.accepts(value), "Reject invalid: " + range.key());
                check(range.valueOrDefault(value) == range.defaultValue(), "Default rather than clamp");
            }
        }

        try {
            new CreationSettings(1, 1, 0, Double.NaN);
            throw new AssertionError("Invalid resolved setting accepted");
        }
        catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("river_spacing"), "Diagnostic identifies setting");
        }
    }

    private static void roundTripAndBackup(Path directory) throws IOException {

        Path path = directory.resolve("round-trip.json5");
        var missing = ConfigFileSnapshot.read(path);
        check(!missing.exists(), "Missing config");
        String original = "// custom comment\r\n{unrecognised: 'keep me', value: 0x10,}\r\n";
        check(missing.saveValidated(original), "Create file");
        var loaded = ConfigFileSnapshot.read(path);
        check(loaded.text().equals(original), "Exact text preserved");
        check(!loaded.saveValidated(original), "Unchanged file is not rewritten");
        try (var files = Files.list(directory.resolve("tmp"))) {
            check(files.filter(ConfigFoundationTest::roundTripBackup).count() == 0, "No backup for unchanged file");
        }

        String edited = original + "// added guidance\n";
        check(loaded.saveValidated(edited), "Update file");
        check(Files.readString(path).equals(edited), "Replacement installed");
        int backups = 0;
        try (var files = Files.list(directory.resolve("tmp"))) {
            for (Path file : files.toList()) {
                if (roundTripBackup(file)) {
                    backups++;
                    check(Files.readString(file).equals(original), "Original bytes backed up");
                }

                check(!file.getFileName().toString().endsWith(".pending"), "No pending file left");
            }
        }

        check(backups == 1, "One recovery copy");
        try (var files = Files.list(directory)) {
            check(files.noneMatch(ConfigFoundationTest::roundTripBackup),
                "Recovery copies stay out of the config folder");
        }
    }

    private static void recoveryRetention(Path directory) throws IOException {

        Path path = directory.resolve("retention.json5");
        Files.writeString(path, "{revision: 8}");
        Path temporary = directory.resolve("tmp");
        for (int index = 0; index < 8; index++) {
            Path copy = temporary.resolve("retention.json5.backup-" + index + ".bak");
            Files.writeString(copy, "{revision: " + index + "}");
            Files.setLastModifiedTime(copy, FileTime.fromMillis(1000L + index));
        }

        Path unrelated = temporary.resolve("other.json5.backup-0.bak");
        Path note = temporary.resolve("retention.json5.backup-notes.bak");
        Files.writeString(unrelated, "other config");
        Files.writeString(note, "not a generated recovery copy");
        var stale = ConfigFileSnapshot.read(path);
        Files.writeString(path, "{revision: 9}");
        try {
            stale.saveValidated("{revision: 10}");
            throw new AssertionError("Stale save accepted");
        }
        catch (IOException expected) {
            check(Files.exists(temporary.resolve("retention.json5.backup-0.bak")), "Failed save does not prune");
        }

        ConfigFileSnapshot.read(path).saveValidated("{revision: 10}");
        var revisions = new HashSet<String>();
        try (var files = Files.list(temporary)) {
            for (Path file : files.toList()) {
                if (file.getFileName().toString().matches("retention\\.json5\\.backup-[0-9]+\\.bak")) {
                    revisions.add(Files.readString(file));
                }
            }
        }

        check(revisions.equals(Set.of("{revision: 4}", "{revision: 5}", "{revision: 6}",
            "{revision: 7}", "{revision: 9}")), "Keep the latest five recovery revisions");
        check(Files.readString(unrelated).equals("other config"), "Other config recovery copies are untouched");
        check(Files.readString(note).equals("not a generated recovery copy"), "Unrelated tmp files are untouched");
        check(Files.readString(path).equals("{revision: 10}"), "Retention preserves the saved config");
    }

    private static void changedFile(Path directory) throws IOException {

        Path path = directory.resolve("edited.json5");
        Files.writeString(path, "{}");
        var loaded = ConfigFileSnapshot.read(path);
        Files.writeString(path, "{user: true}");
        try {
            loaded.saveValidated("{default: true}");
            throw new AssertionError("Concurrent edit overwritten");
        }
        catch (IOException expected) {
            check(Files.readString(path).equals("{user: true}"), "User edit retained");
        }

        Path appeared = directory.resolve("appeared.json5");
        var missing = ConfigFileSnapshot.read(appeared);
        Files.writeString(appeared, "{user: true}");
        try {
            missing.saveValidated("{}");
            throw new AssertionError("New user file overwritten");
        }
        catch (IOException expected) {
            check(Files.readString(appeared).equals("{user: true}"), "New user file retained");
        }
    }

    private static void malformedEncoding(Path directory) throws IOException {

        Path path = directory.resolve("invalid-encoding.json5");
        byte[] original = {(byte) 0xc3, (byte) 0x28};
        Files.write(path, original);
        try {
            ConfigFileSnapshot.read(path).text();
            throw new AssertionError("Malformed UTF-8 accepted");
        }
        catch (IOException expected) {
            check(Arrays.equals(original, Files.readAllBytes(path)), "Malformed bytes retained");
        }
    }

    private static void boundedRead(Path directory) throws IOException {

        Path path = directory.resolve("oversized.json5");
        Files.write(path, new byte[8 * 1024 * 1024 + 1]);
        try {
            ConfigFileSnapshot.read(path);
            throw new AssertionError("Oversized config accepted");
        }
        catch (IOException expected) {
            check(Files.size(path) == 8 * 1024 * 1024 + 1, "Oversized input retained");
        }
    }

    private static boolean roundTripBackup(Path file) {

        return file.getFileName().toString().startsWith("round-trip.json5.backup-");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
