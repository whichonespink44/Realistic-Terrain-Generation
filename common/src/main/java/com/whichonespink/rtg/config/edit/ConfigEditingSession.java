package com.whichonespink.rtg.config.edit;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.config.ColourSettings;
import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.ConfigSettings;
import com.whichonespink.rtg.config.DecorationRegionSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Owns the shared config draft used across settings screens, including colours and biome exclusions.
 *
 * <p>Numeric input stays available while it's incomplete or invalid. Generation settings are editable only
 * when the session permits local changes. Saving persists configuration but doesn't apply generation
 * changes to a running world.
 *
 * <p>All changed documents are prepared before writing starts. File replacements happen individually, with
 * guarded rollback if a later write fails. This isn't an atomic multi-file transaction. Failed saves retain
 * the drafts, and recovery reports any replacements that couldn't be restored without overwriting newer edits.
 */
public final class ConfigEditingSession {

    private static final List<String> EXCLUDED = List.of("biome_exclusions", "excluded");
    private static final List<String> FALLBACK = List.of("biome_exclusions", "fallback_biome");
    private Set<String> fallbackCandidates;
    private final Path directory;
    private final Writer writer;
    private final boolean generationEditable;
    private final Map<String, ConfigEditDraft> drafts = new LinkedHashMap<>();
    private final Map<String, Prepared> conflictSources = new LinkedHashMap<>();
    private final Map<String, List<String>> colourConflicts = new LinkedHashMap<>();
    private final Map<String, String> numericText = new LinkedHashMap<>();

    public ConfigEditingSession(Path directory, boolean generationEditable) throws IOException {

        this(directory, generationEditable, ConfigFileSnapshot::saveValidated);
    }

    public ConfigEditingSession(Path directory, boolean generationEditable, Writer writer) throws IOException {

        this.directory = directory;
        this.writer = writer;
        this.generationEditable = generationEditable;
        if (generationEditable) {
            drafts.put("worldgen", new ConfigEditDraft(read("worldgen").document()));
        }

        drafts.put("client", new ConfigEditDraft(read("client").document()));
        drafts.put("biome-colours", new ConfigEditDraft(read("biome-colours").document()));
    }

    public GenerationPolicies generation() throws IOException {

        return GenerationPolicies.fromJson(drafts.get("worldgen").values());
    }

    public void generation(GenerationPolicies policies) {

        if (!generationEditable) {
            throw new IllegalStateException("Generation defaults are not editable");
        }

        for (var section : policies.toJson().entrySet()) {
            for (var entry : section.getValue().getAsJsonObject().entrySet()) {
                drafts.get("worldgen").set(List.of(section.getKey(), entry.getKey()), entry.getValue());
            }
        }
    }

    public DecorationRegionSettings regionalDecoration() throws IOException {

        return generation().regionalDecoration();
    }

    public void regionalDecoration(DecorationRegionSettings settings) {

        if (!generationEditable) {
            throw new IllegalStateException("Generation defaults are not editable");
        }

        for (var entry : settings.toJson().entrySet()) {
            drafts.get("worldgen").set(List.of("regional_decoration", entry.getKey()), entry.getValue());
        }
    }

    public JsonObject colours() {

        return drafts.get("biome-colours").values();
    }

    public void setColour(List<String> scope, String field, String value) {

        var path = new ArrayList<>(scope);
        path.add(field);
        drafts.get("biome-colours").set(path, new JsonPrimitive(value));
    }

    public void setGrass(List<String> scope, String field, JsonElement value) {

        var path = new ArrayList<>(scope);
        path.add("grass_variation");
        path.add(field);
        drafts.get("biome-colours").set(path, value);
    }

    public List<String> colourWarnings() {

        var warnings = new ArrayList<String>();
        ColourSettings.decode(colours(), "biome-colours", warnings);
        return warnings;
    }

    public boolean generationEditable() {

        return generationEditable;
    }

    public Set<String> excluded() {

        var result = new LinkedHashSet<String>();
        if (!generationEditable) {
            return result;
        }

        JsonElement value = drafts.get("worldgen").value(EXCLUDED);
        if (value != null && value.isJsonArray()) {
            for (JsonElement entry : value.getAsJsonArray()) {
                if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) {
                    result.add(entry.getAsString());
                }
            }
        }

        return result;
    }

    public void fallbackCandidates(Set<String> candidates) {

        fallbackCandidates = Set.copyOf(candidates);
    }

    public String fallback() {

        if (!generationEditable) {
            return "";
        }

        JsonElement value = drafts.get("worldgen").value(FALLBACK);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String id = canonical(value.getAsString());
            if (fallbackCandidates == null || fallbackCandidates.contains(id)) {
                return id;
            }
        }

        return "minecraft:plains";
    }

    public boolean allowed(String biome) {

        if (canonical(biome).equals(fallback())) {
            return true;
        }

        for (String id : excluded()) {
            if (canonical(id).equals(canonical(biome))) {
                return false;
            }
        }

        return true;
    }

    public void setAllowed(String biome, boolean allowed) {

        if (!generationEditable || (!allowed && canonical(biome).equals(fallback()))) {
            throw new IllegalArgumentException("Cannot exclude the fallback or edit server settings");
        }

        JsonElement existing = drafts.get("worldgen").value(EXCLUDED);
        var values = new JsonArray();
        if (existing != null && !existing.isJsonArray()) {
            throw new IllegalStateException("The exclusions value must be an array; reset the section to repair it");
        }

        if (existing != null) {
            for (JsonElement entry : existing.getAsJsonArray()) {
                if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()
                    || !canonical(entry.getAsString()).equals(canonical(biome))) {
                    values.add(entry.deepCopy());
                }
            }
        }

        if (!allowed) {
            values.add(canonical(biome));
        }

        drafts.get("worldgen").setBiomeSet(EXCLUDED, values);
    }

    public void setFallback(String biome) {

        if (!generationEditable) {
            throw new IllegalStateException("Server-controlled setting");
        }

        if (fallbackCandidates != null && !fallbackCandidates.contains(canonical(biome))) {
            throw new IllegalArgumentException("Fallback must be a supported non-cave Overworld biome");
        }

        setAllowed(biome, true);
        drafts.get("worldgen").set(FALLBACK, new JsonPrimitive(canonical(biome)));
    }

    public void resetSection(String section) {

        if ((section.equals("generation") || section.equals("world")) && !generationEditable) {
            throw new IllegalStateException("Server-controlled settings");
        }

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.category().equals(section)) {
                reset(setting);
            }
        }

        if (section.equals("generation")) {
            regionalDecoration(DecorationRegionSettings.defaults());
            drafts.get("worldgen").setBiomeSet(EXCLUDED, new JsonArray());
            drafts.get("worldgen").set(FALLBACK, new JsonPrimitive("minecraft:plains"));
        }
    }

    private static String canonical(String id) {

        return id.contains(":") ? id : "minecraft:" + id;
    }

    public boolean editable(ConfigSetting setting) {

        return setting.file().equals("client") || generationEditable;
    }

    public JsonElement value(ConfigSetting setting) {

        if (!editable(setting)) {
            return null;
        }

        return drafts.get(setting.file()).value(setting.path());
    }

    public String text(ConfigSetting setting) {

        if (numericText.containsKey(setting.id())) {
            return numericText.get(setting.id());
        }

        JsonElement value = value(setting);
        if (value == null) {
            return setting.defaultValue().getAsString();
        }

        if (value.isJsonPrimitive()) {
            return value.getAsString();
        }

        return value.toString();
    }

    public void setNumber(ConfigSetting setting, String text) {

        requireEditable(setting);
        numericText.put(setting.id(), text);
        try {
            var value = new JsonPrimitive(Double.parseDouble(text));
            if (setting.accepts(value)) {
                drafts.get(setting.file()).set(setting.path(), value);
            }
        }
        catch (NumberFormatException ignored) {

            // Incomplete text remains in the session for correction.
        }
    }

    public void setBoolean(ConfigSetting setting, boolean displayedValue) {

        requireEditable(setting);
        drafts.get(setting.file()).set(setting.path(), new JsonPrimitive(displayedValue != setting.inverted()));
    }

    public void reset(ConfigSetting setting) {

        requireEditable(setting);
        numericText.remove(setting.id());
        drafts.get(setting.file()).set(setting.path(), setting.defaultValue());
    }

    public boolean valid(ConfigSetting setting) {

        if (!editable(setting)) {
            return true;
        }

        if (setting.numeric() && numericText.containsKey(setting.id())) {
            try {
                return setting.accepts(new JsonPrimitive(Double.parseDouble(numericText.get(setting.id()))));
            }
            catch (NumberFormatException ignored) {
                return false;
            }
        }

        JsonElement value = value(setting);
        return value == null || setting.accepts(value);
    }

    public ConfigSetting firstInvalid() {

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (!valid(setting)) {
                return setting;
            }
        }

        return null;
    }

    public List<Change> changes() {

        var result = new ArrayList<Change>();
        for (var entry : drafts.entrySet()) {
            for (var change : entry.getValue().changes()) {
                result.add(new Change(entry.getKey(), change.path(), change.before(), change.after()));
            }
        }

        return List.copyOf(result);
    }

    public record Change(String file, List<String> path, JsonElement before, JsonElement after) {

    }

    public boolean isDirty() {

        for (ConfigEditDraft draft : drafts.values()) {
            if (draft.isDirty()) {
                return true;
            }
        }

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (numericText.containsKey(setting.id()) && !valid(setting)) {
                return true;
            }
        }

        return false;
    }

    public SaveResult save() {

        if (firstInvalid() != null || !colourWarnings().isEmpty()) {
            return new SaveResult(List.of(), List.of(), "Invalid setting values");
        }

        conflictSources.clear();
        colourConflicts.clear();
        var prepared = new LinkedHashMap<String, Prepared>();
        var conflicts = new ArrayList<String>();
        var saved = new ArrayList<String>();
        String attempted = null;
        try {

            // Prepare every changed document before replacing any file.
            for (var entry : drafts.entrySet()) {
                if (!entry.getValue().isDirty()) {
                    continue;
                }

                Prepared current = read(entry.getKey());
                ConfigEditDraft.Merge merge = entry.getValue().prepare(current.document());
                for (List<String> path : merge.conflicts()) {
                    String id = entry.getKey() + "." + String.join(".", path);
                    conflicts.add(id);
                    conflictSources.put(id, current);
                    if (entry.getKey().equals("biome-colours")) {
                        colourConflicts.put(id, path);
                    }
                }

                prepared.put(entry.getKey(), new Prepared(current.snapshot(), merge.document()));
            }

            if (!conflicts.isEmpty()) {
                return new SaveResult(List.of(), conflicts, "");
            }

            for (var entry : prepared.entrySet()) {
                attempted = entry.getKey();
                if (writer.write(entry.getValue().snapshot(), entry.getValue().document().text())) {
                    saved.add(entry.getKey());
                }
            }

            for (var entry : prepared.entrySet()) {
                drafts.get(entry.getKey()).acceptSaved(entry.getValue().document());
            }

            numericText.clear();
            return new SaveResult(new ArrayList<>(prepared.keySet()), List.of(), "");
        }
        catch (IOException exception) {

            // A write can be reported as failed after the replacement reached disk.
            if (attempted != null && !saved.contains(attempted)) {
                Prepared change = prepared.get(attempted);
                try {
                    String actual = ConfigFileSnapshot.read(change.snapshot().path()).text();
                    if (actual.equals(change.document().text())
                        && !actual.equals(change.snapshot().text())) {
                        saved.add(attempted);
                    }
                }
                catch (IOException inspectionFailure) {
                    exception.addSuppressed(inspectionFailure);
                }
            }

            var remaining = new ArrayList<>(saved);
            var failures = new ArrayList<String>();
            for (int index = saved.size() - 1; index >= 0; index--) {
                String file = saved.get(index);
                Prepared change = prepared.get(file);
                try {

                    // Compare against our exact replacement, never against a later editor's revision.
                    ConfigFileSnapshot installed = ConfigFileSnapshot.expecting(change.snapshot().path(),
                        change.document().text());
                    if (change.snapshot().exists()) {
                        writer.write(installed, change.snapshot().text());
                    }
                    else {
                        installed.removeValidated();
                    }

                    remaining.remove(file);
                }
                catch (IOException recoveryFailure) {
                    failures.add(file + ": " + recoveryFailure.getMessage());
                }
            }

            String message = exception.getMessage() + " Unsaved drafts retained.";
            if (!saved.isEmpty() && remaining.isEmpty()) {
                message += " Earlier writes were restored.";
            }

            if (!failures.isEmpty()) {
                message += " Could not restore " + String.join("; ", failures)
                    + ". Original recovery copies remain in " + directory.resolve("tmp") + ".";
            }

            return new SaveResult(remaining, List.of(), message);
        }
    }

    public String conflictDraftValue(String id) {

        if (colourConflicts.containsKey(id)) {
            return String.valueOf(drafts.get("biome-colours").value(colourConflicts.get(id)));
        }

        List<String> special = specialPath(id);
        if (special != null && generationEditable) {
            return String.valueOf(drafts.get("worldgen").value(special));
        }

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.id().equals(id)) {
                return String.valueOf(value(setting));
            }
        }

        return "";
    }

    public String conflictValue(String id) {

        Prepared source = conflictSources.get(id);
        if (source == null) {
            return "";
        }

        if (colourConflicts.containsKey(id)) {
            return String.valueOf(new ConfigEditDraft(source.document()).value(colourConflicts.get(id)));
        }

        List<String> special = specialPath(id);
        if (special != null) {
            JsonElement value = new ConfigEditDraft(source.document()).value(special);
            return String.valueOf(value);
        }

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.id().equals(id)) {
                JsonElement value = new ConfigEditDraft(source.document()).value(setting.path());
                if (value == null) {
                    return "(missing)";
                }

                return value.toString();
            }
        }

        return "";
    }

    private static List<String> specialPath(String id) {

        for (String field : List.of("size", "blending", "biomes")) {
            if (id.equals("worldgen.regional_decoration." + field)) {
                return List.of("regional_decoration", field);
            }
        }

        if (id.equals("worldgen.biome_exclusions.excluded")) {
            return EXCLUDED;
        }

        if (id.equals("worldgen.biome_exclusions.fallback_biome")) {
            return FALLBACK;
        }

        return null;
    }

    public void resolve(String id, boolean keepDraft) throws IOException {

        if (colourConflicts.containsKey(id)) {
            Prepared expected = conflictSources.get(id);
            Prepared current = read("biome-colours");
            if (expected == null || !expected.document().text().equals(current.document().text())) {
                throw new IOException("File changed again. Save again to review the current conflict.");
            }

            drafts.get("biome-colours").resolve(colourConflicts.remove(id), current.document(), keepDraft);
            conflictSources.remove(id);
            return;
        }

        List<String> special = specialPath(id);
        if (special != null && generationEditable) {
            Prepared expected = conflictSources.get(id);
            Prepared current = read("worldgen");
            if (expected == null || !expected.document().text().equals(current.document().text())) {
                throw new IOException("File changed again. Save again to review the current conflict.");
            }

            drafts.get("worldgen").resolve(special, current.document(), keepDraft);
            conflictSources.remove(id);
            return;
        }

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.id().equals(id)) {
                requireEditable(setting);
                Prepared expected = conflictSources.get(id);
                Prepared current = read(setting.file());
                if (expected == null || !expected.document().text().equals(current.document().text())) {
                    throw new IOException("File changed again. Save again to review the current conflict.");
                }

                drafts.get(setting.file()).resolve(setting.path(), current.document(), keepDraft);
                conflictSources.remove(id);
                if (!keepDraft) {
                    numericText.remove(id);
                }

                return;
            }
        }

        throw new IllegalArgumentException("Unknown setting: " + id);
    }

    public void discard() throws IOException {

        var current = new LinkedHashMap<String, Prepared>();
        for (String file : drafts.keySet()) {
            current.put(file, read(file));
        }

        for (var entry : current.entrySet()) {
            drafts.get(entry.getKey()).acceptSaved(entry.getValue().document());
        }

        numericText.clear();
    }

    private Prepared read(String file) throws IOException {

        ConfigFileSnapshot snapshot = ConfigFileSnapshot.read(directory.resolve(file + ".json5"));
        if (!snapshot.exists() && file.equals("biome-colours")) {
            return new Prepared(snapshot, Json5Document.parse("{global: {}, namespaces: {}, biomes: {}}"));
        }

        if (!snapshot.exists()) {
            throw new IOException("Configuration file is missing: " + snapshot.path());
        }

        return new Prepared(snapshot, Json5Document.parse(snapshot.text()));
    }

    private void requireEditable(ConfigSetting setting) {

        if (!editable(setting)) {
            throw new IllegalStateException("Server-controlled setting: " + setting.id());
        }
    }

    @FunctionalInterface
    public interface Writer {

        boolean write(ConfigFileSnapshot snapshot, String text) throws IOException;
    }

    private record Prepared(ConfigFileSnapshot snapshot, Json5Document document) {

    }

    public record SaveResult(List<String> savedFiles, List<String> conflicts, String error) {

        public SaveResult {

            savedFiles = List.copyOf(savedFiles);
            conflicts = List.copyOf(conflicts);
        }

        public boolean successful() {

            return conflicts.isEmpty() && error.isEmpty();
        }
    }
}
