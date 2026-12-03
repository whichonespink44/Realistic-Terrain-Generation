package com.whichonespink.rtg.workbench.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import com.whichonespink.pinklib.io.AtomicFileWriter;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Copies saved authoring files into the project's local settings recovery directory.
 *
 * <p>Only recognised authoring profiles are mirrored, with loader and BOP files kept in their
 * own profile directory. Object keys are sorted for stable diffs, while array order is kept.
 * The mirror isn't read as a source of runtime settings.</p>
 *
 * <p>A mirror failure is reported after the local settings file has already been saved.</p>
 */
public final class WorkbenchSettingsMirror {

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static void saved(Path source) throws IOException {

        if (!RtgPlatform.isDevelopmentEnvironment()) {
            return;
        }

        Path game = RtgPlatform.getGameDir().toAbsolutePath().normalize();
        Path mirror = mirrorRoot(game);
        if (mirror == null) {
            return;
        }

        Path root = RtgPlatform.getConfigDir().resolve("rtg/workbench").toAbsolutePath().normalize();
        Path input = source.toAbsolutePath().normalize();
        if (!input.startsWith(root)) {
            return;
        }

        try {
            copy(input, mirror, root.relativize(input));
        }
        catch (IOException | JsonParseException e) {
            throw new IOException("Local settings saved, but recovery mirror failed: " + e.getMessage(), e);
        }
    }

    static Path mirrorRoot(Path game) {

        Path project = game.getParent();
        String profile = game.getFileName().toString();

        // Only mirror authoring profiles, not tests or packaged installations.
        boolean authoring = profile.equals("run") || profile.equals("run-bop")
            || profile.equals("run-fabric-workbench") || profile.equals("run-neoforge-workbench")
            || profile.equals("run-forge-workbench");
        if (!authoring || project == null
            || !Files.isRegularFile(project.resolve("build.gradle"))
            || !Files.isRegularFile(project.resolve("workbench/common/build.gradle"))) {
            return null;
        }

        Path mirror = project.resolve("workbench-settings");
        if (profile.equals("run-bop")) {
            mirror = mirror.resolve("profiles/bop");
        }

        if (profile.endsWith("-workbench")) {
            mirror = mirror.resolve("profiles").resolve(profile);
        }

        return mirror;
    }

    public static synchronized void copy(Path source, Path mirrorRoot, Path relative) throws IOException {

        String name = relative.toString().replace('\\', '/');
        if (!name.matches("(?:view\\.json|(?:terrain|nursery|waypoints)/-?[0-9]+\\.json)")) {
            throw new IOException("Not a mirrorable Workbench settings file: " + name);
        }

        Path root = mirrorRoot.toAbsolutePath().normalize();
        Path target = root.resolve(relative).normalize();
        if (!target.startsWith(root)) {
            throw new IOException("Mirror path escaped its root");
        }

        for (Path p = target; p != null; p = p.getParent()) {
            if (Files.isSymbolicLink(p)) {
                throw new IOException("Linked mirror paths are not supported");
            }
        }

        if (Files.size(source) > 8 * 1024 * 1024) {
            throw new IOException("Settings file exceeds mirror size limit");
        }

        String text = JSON.toJson(sorted(JsonParser.parseString(Files.readString(source)))) + "\n";
        if (Files.isRegularFile(target) && Files.readString(target).equals(text)) {
            return;
        }

        AtomicFileWriter.writeUtf8(target, text);
    }

    private static JsonElement sorted(JsonElement value) {

        if (value.isJsonObject()) {
            var result = new JsonObject();
            for (String key : new TreeSet<>(value.getAsJsonObject().keySet())) {
                result.add(key, sorted(value.getAsJsonObject().get(key)));
            }

            return result;
        }

        if (value.isJsonArray()) {
            var result = new JsonArray();
            for (JsonElement item : value.getAsJsonArray()) {
                result.add(sorted(item));
            }

            return result;
        }

        return value;
    }

    private WorkbenchSettingsMirror() {

    }
}
