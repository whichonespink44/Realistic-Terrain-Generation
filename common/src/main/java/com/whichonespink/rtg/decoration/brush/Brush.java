package com.whichonespink.rtg.decoration.brush;

import java.lang.reflect.Type;
import java.util.Objects;
import java.util.UUID;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.JsonAdapter;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.api.decoration.CustomDecoration;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.custom.CustomDecorationRegistry;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Stores one recipe brush's identity, distribution and feature-specific settings.
 *
 * <p>The JSON payload is copied on input and output, preserving fields even when the brush type isn't known.
 * Registered built-in settings are decoded once at construction. CustomDecorationRegistry separately prepares
 * any custom implementation, and the JSON adapter routes loading through the same constructor validation.
 *
 * <p>Editing methods return new brushes. Equality compares saved data rather than prepared runtime objects.
 * The brush describes placement, while the executor and registered placer carry it out.
 */
@JsonAdapter(Brush.Adapter.class)
public final class Brush {

    private final String id;
    private final String name;
    private final String type;
    private final boolean enabled;
    private final BrushDistribution distribution;
    private final JsonObject settings;
    private final Object preparedSettings;
    private final transient CustomDecoration custom;

    public Brush(String id, String name, String type, boolean enabled, BrushDistribution distribution,
                 JsonObject settings) {

        if (id == null || id.isBlank() || name == null || name.isBlank() || name.length() > 80 || type == null) {
            throw new IllegalArgumentException("Invalid brush identity");
        }

        Identifier.parse(type);
        distribution = distribution == null ? new BrushDistribution(2, 64, 0) : distribution;
        settings = settings == null ? new JsonObject() : settings.deepCopy();
        this.id = id;
        this.name = name;
        this.type = type;
        this.enabled = enabled;
        this.distribution = distribution;
        this.settings = settings;

        // Immutable brushes decode once. Edits construct a new brush and fresh typed settings.
        preparedSettings = prepare(type, settings);
        custom = CustomDecorationRegistry.prepare(type, settings);
    }

    private static Object prepare(String type, JsonObject settings) {

        BrushRegistry.Entry entry = BrushRegistry.entry(type);
        if (entry == null) {
            return null;
        }

        return entry.decode(settings);
    }

    public JsonElement normalizedSettings() {

        BrushRegistry.Entry entry = BrushRegistry.entry(type);
        if (entry == null) {
            return settings();
        }

        return RecipeBook.GSON.toJsonTree(settings(entry.settingsType()));
    }

    public <T> T settings(Class<T> kind) {

        if (kind.isInstance(preparedSettings)) {
            return kind.cast(preparedSettings);
        }

        return RecipeBook.GSON.fromJson(settings, kind);
    }

    public Brush withSettings(Object value) {

        return new Brush(id, name, type, enabled, distribution, RecipeBook.GSON.toJsonTree(value).getAsJsonObject());
    }

    public CustomDecoration custom() {

        return custom;
    }

    public String id() {

        return id;
    }

    public String name() {

        return name;
    }

    public String type() {

        return type;
    }

    public boolean enabled() {

        return enabled;
    }

    public BrushDistribution distribution() {

        return distribution;
    }

    public JsonObject settings() {

        return settings.deepCopy();
    }

    @Override
    public boolean equals(Object other) {

        if (this == other) {
            return true;
        }

        return other instanceof Brush brush && enabled == brush.enabled && id.equals(brush.id)
            && name.equals(brush.name) && type.equals(brush.type) && distribution.equals(brush.distribution)
            && settings.equals(brush.settings);
    }

    @Override
    public int hashCode() {

        return Objects.hash(id, name, type, enabled, distribution, settings);
    }

    // Keep the saved schema unchanged and always run validation when loading JSON.
    private record Payload(String id, String name, String type, boolean enabled, BrushDistribution distribution,
                           JsonObject settings) {

    }

    public static final class Adapter implements JsonSerializer<Brush>, JsonDeserializer<Brush> {

        @Override
        public JsonElement serialize(Brush brush, Type type, JsonSerializationContext context) {

            return context.serialize(new Payload(brush.id, brush.name, brush.type, brush.enabled,
                brush.distribution, brush.settings));
        }

        @Override
        public Brush deserialize(JsonElement json, Type type, JsonDeserializationContext context) {

            Payload data = context.deserialize(json, Payload.class);
            return new Brush(data.id, data.name, data.type, data.enabled, data.distribution, data.settings);
        }
    }

    public Brush(String id, String name, String type, boolean enabled, JsonObject settings) {

        this(id, name, type, enabled, new BrushDistribution(2, 64, 0), settings);
    }

    public Brush filters(PlacementFilter value) {

        return new Brush(id, name, type, enabled,
            new BrushDistribution(attempts(), patchScale(), patchStrength(), target(), value), settings);
    }

    public BrushTarget target() {

        return distribution.target();
    }

    public Brush target(BrushTarget target) {

        return new Brush(id, name, type, enabled,
            new BrushDistribution(attempts(), patchScale(), patchStrength(), target, distribution.filters()), settings);
    }

    public Brush distribution(BrushDistribution value) {

        return new Brush(id, name, type, enabled,
            new BrushDistribution(value.attempts(), value.patchScale(), value.patchStrength(), target(),
                distribution.filters()), settings);
    }

    public double attempts() {

        return distribution.attempts();
    }

    public double patchScale() {

        return distribution.patchScale();
    }

    public double patchStrength() {

        return distribution.patchStrength();
    }

    public Brush enabled(boolean v) {

        return new Brush(id, name, type, v, distribution, settings);
    }

    public Brush rename(String v) {

        return new Brush(id, v, type, enabled, distribution, settings);
    }

    public Brush duplicate() {

        return new Brush(UUID.randomUUID().toString(), name.substring(0, Math.min(73, name.length())) + " copy",
            type, enabled, distribution, settings);
    }

}
