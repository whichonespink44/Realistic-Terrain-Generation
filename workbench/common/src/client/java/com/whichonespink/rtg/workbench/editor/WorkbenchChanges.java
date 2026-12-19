package com.whichonespink.rtg.workbench.editor;

import java.util.Comparator;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.generation.settings.GenerationSettings;

record WorkbenchChanges(String biome, WorkbenchSection section, String variant) {

    WorkbenchChanges(String biome, WorkbenchSection section) {

        this(biome, section, "");
    }


    static Set<WorkbenchChanges> between(GenerationSettings saved, GenerationSettings draft) {

        var result = new TreeSet<>(
            Comparator.comparing(WorkbenchChanges::biome).thenComparing(WorkbenchChanges::variant).thenComparing(
                WorkbenchChanges::section));
        var gson = new Gson();
        compare(result, gson.toJsonTree(saved).getAsJsonObject(), gson.toJsonTree(draft).getAsJsonObject(), "", "");
        return result;
    }

    private static void compare(Set<WorkbenchChanges> result, JsonObject before, JsonObject after, String path,
                                String biome) {

        var keys = new TreeSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String key : keys) {
            var a = before.get(key);
            var b = after.get(key);
            if (Objects.equals(a, b)) {
                continue;
            }

            String scope = biome;
            String field = path + "/" + key;
            if (biomeMap(path)) {
                scope = key.replaceFirst("^minecraft:", "");
                field = path + "/*";
            }

            if (field.equals("/surface/ground/variants/*") || field.equals("/decorations/biomes/*/variants")) {
                var left = variants(a);
                var right = variants(b);
                var ids = new TreeSet<>(left.keySet());
                ids.addAll(right.keySet());
                for (String id : ids) {
                    if (!Objects.equals(left.get(id), right.get(id))) {
                        result.add(new WorkbenchChanges(scope, destination(field, scope), id));
                    }
                }
            }
            else if (group(field)) {
                var left = a == null ? new JsonObject() : a.getAsJsonObject();
                var right = b == null ? new JsonObject() : b.getAsJsonObject();
                compare(result, left, right, field, scope);
            }
            else {
                result.add(new WorkbenchChanges(scope, destination(field, scope)));
            }
        }
    }

    private static JsonObject variants(JsonElement element) {

        if (element == null) {
            return new JsonObject();
        }

        if (element.isJsonObject()) {
            return element.getAsJsonObject();
        }

        var result = new JsonObject();
        for (var entry : element.getAsJsonArray()) {
            result.add(entry.getAsJsonObject().get("id").getAsString(), entry);
        }

        return result;
    }

    private static boolean biomeMap(String path) {

        return path.endsWith("/biomes") || switch (path) {
            case "/surface/ground/base", "/surface/ground/steppedSnow", "/surface/ground/features",
                 "/surface/ground/initialSnow", "/surface/ground/variants", "/surface/ground/water/overrides",
                 "/surface/ground/water/bedOverrides", "/surface/ground/water/policies" -> true;
            default -> false;
        };
    }

    private static boolean group(String path) {

        return biomeMap(path) || switch (path) {
            case "/surface", "/surface/ground", "/surface/ground/water", "/surface/ground/patchScale",
                 "/decorations", "/decorations/biomes/*", "/regions", "/colours", "/colours/grassVariation" -> true;
            default -> false;
        };
    }

    private static WorkbenchSection destination(String path, String scope) {

        if (path.equals("/surface/ground/patchScale/biomes/*")) {
            return WorkbenchSection.REGIONS;
        }

        if (path.startsWith("/surface/")) {
            return scope.isEmpty() ? WorkbenchSection.MOUNTAINS : WorkbenchSection.SURFACE;
        }

        if (path.startsWith("/colours/")) {
            return scope.isEmpty() ? WorkbenchSection.GLOBAL_COLOURS : WorkbenchSection.COLOURS;
        }

        if (path.startsWith("/regions/")) {
            return WorkbenchSection.REGIONS;
        }

        if (path.startsWith("/decorations/")) {
            return switch (path.substring(path.lastIndexOf('/') + 1)) {
                case "depositLimits" -> WorkbenchSection.DEPOSITS;
                case "suppressVanilla", "suppressAll", "overrides" -> WorkbenchSection.INHERITED;
                default -> WorkbenchSection.DECORATIONS;
            };
        }

        return switch (path) {
            case "/simplex" -> WorkbenchSection.SIMPLEX;
            case "/world" -> WorkbenchSection.WORLD;
            default -> WorkbenchSection.TERRAIN;
        };
    }
}
