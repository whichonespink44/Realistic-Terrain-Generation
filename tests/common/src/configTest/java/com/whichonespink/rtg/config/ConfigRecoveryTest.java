package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.config.edit.ConfigEditDraft;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Exercises configuration save failures, rollback and retry behaviour.
 *
 * <p>Injected write failures and concurrent file edits cover failures before and after replacement,
 * including rollback failures. Assertions check both disk contents and retained draft state so a
 * retry doesn't silently lose edits or report an already-written value as a new conflict.</p>
 */
final class ConfigRecoveryTest {

    private static final String WORLD = "// original\n{world_creation:{biome_region_size:1}, unknown:'keep'}";
    private static final String CLIENT = "// client\n{embedScreenshotDebugData:false}";
    private static final ConfigSetting SIZE = ConfigSettings.ALL.getFirst();
    private static final ConfigSetting SCREENSHOT = ConfigSettings.ALL.getLast();

    private ConfigRecoveryTest() {

    }

    static void run(Path directory) throws IOException {

        failedFirstWrite(directory);
        rollbackAndRetry(directory);
        failedRollback(directory);
        concurrentEdit(directory);
        malformedPreflight(directory);
        parentConflicts();
        staleNoOp(directory);
        failureAfterReplacement(directory);
    }

    private static void reset(Path directory) throws IOException {

        Files.writeString(directory.resolve("worldgen.json5"), WORLD);
        Files.writeString(directory.resolve("client.json5"), CLIENT);
    }

    private static ConfigEditingSession edited(Path directory, ConfigEditingSession.Writer writer) throws IOException {

        reset(directory);
        var session = new ConfigEditingSession(directory, true, writer);
        session.setNumber(SIZE, "1.50");
        session.setBoolean(SCREENSHOT, true);
        return session;
    }

    private static void failedFirstWrite(Path directory) throws IOException {

        var fault = new FaultWriter(directory, 1, false, false);
        var session = edited(directory, fault);
        var result = session.save();
        check(!result.successful() && result.savedFiles().isEmpty(), "First write failure reported");
        check(Files.readString(directory.resolve("worldgen.json5")).equals(WORLD), "First file untouched");
        check(Files.readString(directory.resolve("client.json5")).equals(CLIENT), "Second file untouched");
        check(session.isDirty() && session.text(SIZE).equals("1.50"), "Draft and numeric text retained");
        check(session.save().successful(), "Transient first-write failure can be retried");
    }

    private static void rollbackAndRetry(Path directory) throws IOException {

        var session = edited(directory, new FaultWriter(directory, 2, false, false));
        var result = session.save();
        check(!result.successful() && result.savedFiles().isEmpty(), "Rolled-back failure is not success");
        check(result.error().contains("restored"), "Restoration explained: " + result);
        check(Files.readString(directory.resolve("worldgen.json5")).equals(WORLD), "Exact original source restored");
        check(Files.readString(directory.resolve("client.json5")).equals(CLIENT), "Failed file untouched");
        check(session.value(SCREENSHOT).getAsBoolean() && session.isDirty(), "Both edits retained");
        check(session.save().successful() && !session.isDirty(), "Retry saves both drafts");
        check(Files.readString(directory.resolve("worldgen.json5")).contains("1.5"), "Retry installs world edit");
        check(Files.readString(directory.resolve("client.json5")).contains("true"), "Retry installs client edit");
    }

    private static void failedRollback(Path directory) throws IOException {

        var session = edited(directory, new FaultWriter(directory, 2, true, false));
        var result = session.save();
        check(!result.successful() && result.savedFiles().equals(List.of("worldgen")), "Unrestored file identified: " + result);
        check(result.error().contains("recovery copies"), "Recovery location reported");
        boolean backupFound = false;
        try (var files = Files.list(directory.resolve("tmp"))) {
            for (Path file : files.toList()) {
                if (file.getFileName().toString().startsWith("worldgen.json5.backup-")
                    && Files.readString(file).equals(WORLD)) {
                    backupFound = true;
                }
            }
        }

        check(backupFound, "Original recovery copy exists");
        check(session.isDirty(), "Failed rollback retains complete draft");
        var retry = session.save();
        check(retry.successful(), "Retry reconciles already-written file without a false conflict: " + retry);
    }

    private static void concurrentEdit(Path directory) throws IOException {

        var session = edited(directory, new FaultWriter(directory, 2, false, true));
        var result = session.save();
        check(!result.successful(), "Concurrent change stops rollback");
        check(Files.readString(directory.resolve("worldgen.json5")).contains("1.9"),
            "Recovery does not overwrite subsequent external edit");
        var retry = session.save();
        check(retry.conflicts().equals(List.of(SIZE.id())), "Retry asks about changed setting");
        check(Files.readString(directory.resolve("client.json5")).equals(CLIENT), "Retry conflict blocks other writes");
        session.resolve(SIZE.id(), false);
        check(session.save().successful(), "File choice allows pending client edit to save");
    }

    private static void malformedPreflight(Path directory) throws IOException {

        var fault = new FaultWriter(directory, -1, false, false);
        var session = edited(directory, fault);
        Files.writeString(directory.resolve("client.json5"), "{broken:");
        check(!session.save().successful() && fault.calls == 0, "Malformed second file prevents all writes");
        try {
            session.discard();
            throw new AssertionError("Discard silently accepted malformed file");
        }
        catch (IOException expected) {
            check(session.isDirty() && session.text(SIZE).equals("1.50"), "Failed discard leaves entire draft intact");
        }

        Files.writeString(directory.resolve("client.json5"), CLIENT);
        check(session.save().successful(), "Repair allows original draft to save");
    }

    private static void parentConflicts() throws IOException {

        List<String> path = List.of("world_creation", "biome_region_size");
        var draft = new ConfigEditDraft(Json5Document.parse(WORLD));
        draft.set(path, new JsonPrimitive(1.5));
        var replaced = Json5Document.parse("{world_creation:false, untouched:'keep'}");
        check(!draft.prepare(replaced).canSave(), "Replaced section is a conflict");
        try {
            draft.resolve(path, replaced, true);
            throw new AssertionError("Non-object section replaced silently");
        }
        catch (IOException expected) {
            check(expected.getMessage().contains("Repair"), "Actionable section-repair message");
            check(draft.isDirty(), "Unresolved section retains draft");
        }

        draft.resolve(path, replaced, false);
        check(!draft.isDirty() && draft.prepare(replaced).document().text().equals(replaced.text()),
            "File choice preserves replacement section");
        draft = new ConfigEditDraft(Json5Document.parse(WORLD));
        draft.set(path, new JsonPrimitive(1.5));
        var deleted = Json5Document.parse("{untouched:'keep'}");
        check(!draft.prepare(deleted).canSave(), "Deleted section needs confirmation");
        draft.resolve(path, deleted, true);
        var merge = draft.prepare(deleted);
        check(merge.canSave() && merge.document().text().contains("untouched:'keep'"),
            "Explicit draft choice recreates deleted parent without losing other content");
    }

    private static void staleNoOp(Path directory) throws IOException {

        Path file = directory.resolve("stale-no-op.json5");
        Files.writeString(file, "{}");
        var snapshot = ConfigFileSnapshot.read(file);
        Files.writeString(file, "{changed:true}");
        try {
            snapshot.saveValidated("{}");
            throw new AssertionError("Stale no-op reported success");
        }
        catch (IOException expected) {
            check(Files.readString(file).contains("changed"), "No-op checks current bytes");
        }
    }

    private static void failureAfterReplacement(Path directory) throws IOException {

        var session = edited(directory, new AfterReplacementWriter());
        var result = session.save();
        check(!result.successful() && result.savedFiles().isEmpty(), "Post-replacement failure rolled back: " + result);
        check(Files.readString(directory.resolve("worldgen.json5")).equals(WORLD), "First replacement restored");
        check(Files.readString(directory.resolve("client.json5")).equals(CLIENT), "Failing replacement restored too");
        check(session.isDirty(), "Post-replacement failure retains drafts");
        var retry = session.save();
        check(retry.successful(), "Post-replacement failure can be retried: " + retry);
    }

    private static final class AfterReplacementWriter implements ConfigEditingSession.Writer {

        private int calls;

        @Override
        public boolean write(ConfigFileSnapshot snapshot, String text) throws IOException {

            boolean written = snapshot.saveValidated(text);
            calls++;
            if (calls == 2) {
                throw new IOException("Injected failure after replacement");
            }

            return written;
        }
    }

    private static final class FaultWriter implements ConfigEditingSession.Writer {

        private final Path directory;
        private final int failAt;
        private final boolean failRecovery;
        private final boolean externalEdit;
        private int calls;

        private FaultWriter(Path directory, int failAt, boolean failRecovery, boolean externalEdit) {

            this.directory = directory;
            this.failAt = failAt;
            this.failRecovery = failRecovery;
            this.externalEdit = externalEdit;
        }

        @Override
        public boolean write(ConfigFileSnapshot snapshot, String text) throws IOException {

            calls++;
            if (calls == failAt) {
                if (externalEdit) {
                    Files.writeString(directory.resolve("worldgen.json5"), WORLD.replace(":1}", ":1.9}"));
                }

                throw new IOException("Injected write failure: " + snapshot.path().getFileName());
            }

            if (failRecovery && calls == failAt + 1) {
                throw new IOException("Injected recovery failure");
            }

            return snapshot.saveValidated(text);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
