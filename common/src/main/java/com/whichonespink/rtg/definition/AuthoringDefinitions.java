package com.whichonespink.rtg.definition;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.BrushRegistry;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.surface.RegionalSurfaces;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Adapts the saved generation settings into terrain, surface, region, decoration and colour definition documents.
 *
 * <p>WorldDefinitions uses these documents as a baseline that contributions can change. Resolution rebuilds
 * GenerationSettings, validates supplied values and changed registry references, and preserves the baseline's
 * world creation settings because those aren't editable through this layer.
 *
 * <p>Terrain compilation is reused while the graph inputs stay equal. Unchanged inputs can retain the frozen
 * baseline, except when world creation changes or enabled mountain caves require a runtime compilation.
 */
public final class AuthoringDefinitions implements DefinitionResolver.Normalizer {

    private static final Set<String> DOMAINS = Set.of("terrain", "surface", "regions", "decoration", "colours");
    private final GenerationSettings baseline;
    private final RegistryAccess registries;
    private final Map<DefinitionKey, JsonObject> documents;
    private RegionalBook compiledRegions;
    private SurfaceBook compiledBook;
    private RegionalSurfaces compiledSurfaces;
    private JsonObject compiledGraph;
    private TerrainCompilation compilation;
    private final boolean creationChanged;
    private final boolean protectCaveEntrances;

    public record Resolved(GenerationSettings tuning, TerrainCompilation compilation, RegionalSurfaces surfaces) {

    }

    public AuthoringDefinitions(GenerationSettings baseline, RegistryAccess registries) {

        this(baseline, registries, false, true);
    }

    public AuthoringDefinitions(GenerationSettings baseline, RegistryAccess registries, boolean creationChanged) {

        this(baseline, registries, creationChanged, true);
    }

    public AuthoringDefinitions(GenerationSettings baseline, RegistryAccess registries, boolean creationChanged,
                                boolean protectCaveEntrances) {

        this.baseline = baseline;
        this.registries = registries;
        this.documents = split(baseline);
        this.creationChanged = creationChanged;
        this.protectCaveEntrances = protectCaveEntrances;
    }

    public Map<DefinitionKey, JsonObject> documents() {

        var copy = new TreeMap<DefinitionKey, JsonObject>();
        for (var entry : documents.entrySet()) {
            copy.put(entry.getKey(), entry.getValue().deepCopy());
        }

        return copy;
    }

    public static boolean supported(DefinitionKey key) {

        return key.id().equals("rtg:settings") && key.type().startsWith("rtg:")
            && DOMAINS.contains(key.type().substring(4));
    }

    private static DefinitionKey key(String domain) {

        return new DefinitionKey("rtg:" + domain, "rtg:settings");
    }

    /**
     * Converts a settings snapshot into detached editable documents without resolving a world or compiling terrain.
     */
    public static Map<DefinitionKey, JsonObject> split(GenerationSettings tuning) {

        var terrain = RecipeBook.GSON.toJsonTree(tuning).getAsJsonObject();
        terrain.remove("world");
        var surface = terrain.remove("surface").getAsJsonObject();
        surface.add("oceanFloor", RecipeBook.GSON.toJsonTree(tuning.surface().oceanMaterials()));
        surface.add("undergroundRivers", UndergroundSurfaceDefinitions.document(tuning.world().undergroundRivers()));
        CoastalSurfaceDefinitions.split(terrain, surface);
        var result = new TreeMap<DefinitionKey, JsonObject>();
        result.put(key("surface"), surface);
        result.put(key("regions"), terrain.remove("regions").getAsJsonObject());
        result.put(key("decoration"), terrain.remove("decorations").getAsJsonObject());
        result.put(key("colours"), terrain.remove("colours").getAsJsonObject());
        result.put(key("terrain"), terrain);
        return result;
    }

    private JsonObject document(DefinitionView view, String domain) {

        var value = view.document(key(domain));
        if (value == null) {
            throw new IllegalArgumentException("Missing required " + key(domain));
        }

        return value;
    }

    @Override
    public void normalize(Map<DefinitionKey, JsonObject> definitions) {

        var surface = definitions.get(key("surface"));
        if (surface != null) {
            var terrain = definitions.get(key("terrain"));
            if (terrain != null) {
                CoastalSurfaceDefinitions.split(terrain, surface);
            }
        }
    }

    @Override
    public void prepare(Map<DefinitionKey, JsonObject> definitions, DefinitionEdit edit) {

        if (edit.definition().equals(key("terrain"))) {
            CoastalSurfaceDefinitions.restore(definitions.get(key("terrain")), definitions.get(key("surface")));
        }
    }

    public Resolved resolve(DefinitionView view) {

        try {
            var terrain = document(view, "terrain");
            var surface = document(view, "surface");
            var underground = UndergroundSurfaceDefinitions.resolve(surface, baseline.world().undergroundRivers());
            CoastalSurfaceDefinitions.restore(terrain, surface);
            if (baseline.surface().oceanFloor() == null && surface.has("oceanFloor")
                && surface.get("oceanFloor").equals(documents.get(key("surface")).get("oceanFloor"))) {
                surface.remove("oceanFloor");
            }

            terrain.add("surface", surface);
            terrain.add("regions", document(view, "regions"));
            terrain.add("decorations", document(view, "decoration"));
            terrain.add("colours", document(view, "colours"));

            // Only the underground surface palette is editable; other world values retain their baseline.
            terrain.add("world", RecipeBook.GSON.toJsonTree(baseline.world().withUndergroundRivers(underground)));
            var tuning = RecipeBook.GSON.fromJson(terrain, GenerationSettings.class);
            tuning.surface().oceanMaterials().validate();
            var normalized = split(tuning);
            var suppliedDocuments = new TreeMap<DefinitionKey, JsonObject>();
            for (String domain : DOMAINS) {
                suppliedDocuments.put(key(domain), document(view, domain));
            }

            normalize(suppliedDocuments);
            for (String domain : DOMAINS) {
                var supplied = suppliedDocuments.get(key(domain));
                validateShape(supplied, normalized.get(key(domain)), domain);
                validateReferences(normalized.get(key(domain)), documents.get(key(domain)), domain, "");
            }

            for (var entry : tuning.decorations().biomes().entrySet()) {
                var original = baseline.decorations().recipe(entry.getKey());
                validateBrushes(entry.getValue().brushes(), original.brushes());
                for (var variant : entry.getValue().variants()) {
                    validateBrushes(variant.brushes(), original.brushesFor(variant.id()));
                }
            }

            var book = tuning.surface().ground();
            if (!book.equals(compiledBook) || !tuning.regions().equals(compiledRegions)) {
                var surfaces = RegionalSurfaces.compile(book, tuning.regions());
                validateOverrides(book, tuning.regions());
                compiledSurfaces = surfaces;
                compiledBook = book;
                compiledRegions = tuning.regions();
            }

            var graph = graph(normalized, book);

            if (!graph.equals(compiledGraph)) {
                var prepared = TerrainCompilation.compile(registries, tuning, protectCaveEntrances);
                compilation = prepared;
                compiledGraph = graph;
            }

            return new Resolved(tuning, compilation, compiledSurfaces);
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalArgumentException("Invalid authoring definitions: " + exception.getMessage(), exception);
        }
    }

    private void validateBrushes(List<Brush> brushes, List<Brush> original) {

        for (var brush : brushes) {
            if (BrushRegistry.get(brush.type()) == null && brush.custom() == null) {
                throw new IllegalArgumentException("Unknown decoration brush " + brush.type());
            }

            if (brush.custom() != null) {
                brush.custom().validate(registries);
            }

            if (!original.contains(brush)) {
                validateBrush(brush);
            }
        }
    }

    private static void validateBrush(Brush brush) {

        validateShape(brush.settings(), brush.normalizedSettings(), "brush/" + brush.id());
    }

    private void validateOverrides(SurfaceBook book, RegionalBook regions) {

        if (book.variants() == null) {
            return;
        }

        for (String biome : book.variants().keySet()) {
            for (var variant : regions.variants(biome)) {
                var override = book.variants(biome).get(variant.id());
                if (override == null) {
                    continue;
                }

                for (var entry : override.settings().entrySet()) {
                    if (entry.getValue().active()) {
                        String key = entry.getKey();
                        String path = "surface/ground/variants/" + biome + "/" + variant.id() + "/";
                        validateReferences(entry.getValue().value(), null, path + key.replace('.', '/'),
                            key.substring(key.lastIndexOf('.') + 1));
                    }
                }
            }
        }
    }

    private void validateReferences(JsonElement value, JsonElement previous, String path, String field) {

        if (value.equals(previous) || path.equals("surface/ground/variants")) {
            return;
        }

        if (value.isJsonObject()) {
            boolean biomeMap = Set.of("surface/ground/biomes",
                    "surface/ground/base", "surface/ground/features", "surface/ground/steppedSnow",
                    "surface/ground/initialSnow", "surface/ground/water/overrides",
                    "surface/ground/water/policies", "surface/ground/water/bedOverrides", "decoration/biomes",
                    "regions/biomes")
                .contains(path);
            for (var entry : value.getAsJsonObject().entrySet()) {
                var old = previous != null && previous.isJsonObject()
                    ? previous.getAsJsonObject().get(entry.getKey()) : null;
                if (biomeMap && !entry.getValue().equals(old)
                    && registries.lookupOrThrow(Registries.BIOME).get(
                    ResourceKey.create(Registries.BIOME,
                        Identifier.parse(entry.getKey()))).isEmpty()) {
                    throw new IllegalArgumentException("Unknown biome " + entry.getKey() + " at " + path);
                }

                if (path.endsWith("/treatment/rock/dark")) {
                    if (!BuiltInRegistries.BLOCK.containsKey(Identifier.parse(entry.getKey()))) {
                        throw new IllegalArgumentException("Unknown rock " + entry.getKey() + " at " + path);
                    }

                    validateReferences(entry.getValue(), old, path + "/" + entry.getKey(), "block");
                }
                else {
                    validateReferences(entry.getValue(), old, path + "/" + entry.getKey(), entry.getKey());
                }
            }
        }
        else if (value.isJsonArray()) {
            for (var child : value.getAsJsonArray()) {
                validateReferences(child, null, path, field);
            }
        }
        else if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
            && (Set.of("block", "top", "filler", "woodBlock", "foliageBlock", "materials", "ground").contains(field)
            || (field.equals("blocks") && (path.startsWith("surface/ground/initialSnow/")
            || path.endsWith("/initialSnow/blocks")))
            || path.endsWith("/treatment/rock/base"))) {
            String id = value.getAsString();
            if (id.isEmpty()) {
                return;
            }

            if (id.startsWith("#") && field.equals("ground")) {
                var tag = TagKey.create(Registries.BLOCK,
                    Identifier.parse(id.substring(1)));
                if (registries.lookupOrThrow(Registries.BLOCK).get(tag).isEmpty()) {
                    throw new IllegalArgumentException("Unknown block tag " + id + " at " + path);
                }
            }
            else if (!BuiltInRegistries.BLOCK.containsKey(
                Identifier.parse(id))) {
                throw new IllegalArgumentException("Unknown block " + id + " at " + path);
            }
        }
    }

    private static JsonObject graph(Map<DefinitionKey, JsonObject> documents, SurfaceBook book) {

        var result = documents.get(key("terrain")).deepCopy();
        var surface = documents.get(key("surface"));
        result.add("oceanFloor", surface.get("oceanFloor"));
        result.add("coastalCliffs", surface.get("coastalCliffs"));
        var ground = surface.getAsJsonObject("ground");
        result.add("base", ground.get("base"));
        result.add("features", ground.get("features"));

        // Mixes painted later can change without rebuilding the terrain graph.
        var mixes = new JsonObject();
        var biomes = ground.getAsJsonObject("biomes");
        for (var entry : book.features().entrySet()) {
            if (entry.getValue().compilesGroundMixes() && biomes.has(entry.getKey())) {
                mixes.add(entry.getKey(), biomes.get(entry.getKey()));
            }
        }

        result.add("mixes", mixes);
        return result;
    }

    private static void validateShape(JsonElement supplied, JsonElement normalized, String path) {

        if (supplied == null || supplied.isJsonNull()) {
            throw new IllegalArgumentException("Null definition value at " + path);
        }

        if (normalized == null || supplied.isJsonObject() != normalized.isJsonObject()
            || supplied.isJsonArray() != normalized.isJsonArray()) {
            throw new IllegalArgumentException("Unknown field or wrong value type at " + path);
        }

        if (supplied.isJsonObject()) {
            for (var entry : supplied.getAsJsonObject().entrySet()) {
                validateShape(entry.getValue(), normalized.getAsJsonObject().get(entry.getKey()),
                    path + "/" + entry.getKey());
            }
        }
        else if (supplied.isJsonArray()) {
            if (supplied.getAsJsonArray().size() != normalized.getAsJsonArray().size()) {
                throw new IllegalArgumentException("Invalid list at " + path);
            }

            for (int index = 0; index < supplied.getAsJsonArray().size(); index++) {
                validateShape(supplied.getAsJsonArray().get(index), normalized.getAsJsonArray().get(index),
                    path + "/" + index);
            }
        }
        else if (supplied.getAsJsonPrimitive().isNumber()
            && (!Double.isFinite(supplied.getAsDouble()) || supplied.getAsDouble() != normalized.getAsDouble())) {
            throw new IllegalArgumentException("Invalid or truncated number at " + path);
        }
        else if (normalized.isJsonNull()
            || supplied.getAsJsonPrimitive().isBoolean() != normalized.getAsJsonPrimitive().isBoolean()
            || supplied.getAsJsonPrimitive().isNumber() != normalized.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Wrong value type at " + path);
        }
    }

    @Override
    public void validate(DefinitionView view) {

        resolve(view);
    }
}
