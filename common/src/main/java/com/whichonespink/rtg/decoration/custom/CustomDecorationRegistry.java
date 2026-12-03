package com.whichonespink.rtg.decoration.custom;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.api.decoration.CustomDecoration;
import com.whichonespink.rtg.api.decoration.DecorationContributor;
import com.whichonespink.rtg.api.decoration.DecorationFactory;
import com.whichonespink.rtg.api.decoration.DecorationRegistrar;
import com.whichonespink.rtg.decoration.brush.BrushRegistry;
import com.whichonespink.rtg.platform.RtgContributors;

/**
 * Loads custom decoration types and prepares their recipe instances.
 *
 * <p>Initialization visits contributors in mod-id order and publishes an immutable type map only
 * after all registrations succeed. Each provider gets a thread-bound registrar limited to its own
 * namespace. Prepared decorations belong to decoded brushes rather than this process-wide registry.
 *
 * <p>Preparation decodes a copy of the supplied settings, then checks the encoded result for discarded
 * fields or list entries before calling the factory. Unknown types return null so brush decoding can
 * distinguish custom registrations from other brush types.
 */
public final class CustomDecorationRegistry {

    private interface Type {

        CustomDecoration prepare(JsonObject settings);
    }

    private record Typed<T>(Codec<T> codec, DecorationFactory<T> factory) implements Type {

        @Override
        public CustomDecoration prepare(JsonObject settings) {

            T value = codec.parse(JsonOps.INSTANCE, settings).getOrThrow();
            var normalized = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
            requireFields(settings, normalized);
            return Objects.requireNonNull(factory.prepare(value), "Decoration factory returned null");
        }
    }

    private static void requireFields(JsonElement supplied, JsonElement normalized) {

        if (supplied.isJsonObject()) {
            if (!normalized.isJsonObject()) {
                throw new IllegalArgumentException("Custom settings must encode as an object");
            }

            for (var entry : supplied.getAsJsonObject().entrySet()) {
                var known = normalized.getAsJsonObject().get(entry.getKey());
                if (known == null) {
                    throw new IllegalArgumentException("Unknown custom setting " + entry.getKey());
                }

                requireFields(entry.getValue(), known);
            }
        }
        else if (supplied.isJsonArray() && normalized.isJsonArray()) {
            if (supplied.getAsJsonArray().size() != normalized.getAsJsonArray().size()) {
                throw new IllegalArgumentException("Custom codec discarded list entries");
            }

            for (int index = 0; index < supplied.getAsJsonArray().size(); index++) {
                requireFields(supplied.getAsJsonArray().get(index), normalized.getAsJsonArray().get(index));
            }
        }
    }

    private static volatile Map<String, Type> types = Map.of();
    private static boolean initialized;

    public static synchronized void initialize() {

        if (initialized) {
            return;
        }

        var providers = new TreeMap<String, DecorationContributor>();
        for (var entry : RtgContributors.discover("rtg-decorations",
            DecorationContributor.class)) {
            String provider = entry.providerId();
            if (providers.putIfAbsent(provider, entry.getEntrypoint()) != null) {
                throw new IllegalArgumentException("Multiple rtg-decorations entrypoints for " + provider);
            }
        }

        var pending = new TreeMap<String, Type>();
        for (var entry : providers.entrySet()) {
            var sink = new Registration(entry.getKey(), pending);
            try {
                entry.getValue().register(sink);
            }
            catch (RuntimeException exception) {
                throw new IllegalStateException("Decoration registration failed for " + entry.getKey(), exception);
            }
            finally {
                sink.open = false;
            }
        }

        types = Map.copyOf(pending);
        initialized = true;
    }

    public static CustomDecoration prepare(String id, JsonObject settings) {

        var type = types.get(id);
        if (type == null) {
            return null;
        }

        try {
            return type.prepare(settings.deepCopy());
        }
        catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid custom decoration " + id + ": " + exception.getMessage(),
                exception);
        }
    }

    private static final class Registration implements DecorationRegistrar {

        private final String namespace;
        private final Map<String, Type> pending;
        private final Thread owner = Thread.currentThread();
        private boolean open = true;

        Registration(String namespace, Map<String, Type> pending) {

            this.namespace = namespace;
            this.pending = pending;
        }

        @Override
        public <T> void register(Identifier id, Codec<T> codec, DecorationFactory<T> factory) {

            if (!open || owner != Thread.currentThread()) {
                throw new IllegalStateException("Decoration registration has expired or changed thread");
            }

            if (pending.size() >= 1024) {
                throw new IllegalArgumentException("Too many decoration types");
            }

            Objects.requireNonNull(codec);
            Objects.requireNonNull(factory);
            if (!id.getNamespace().equals(namespace) || BrushRegistry.get(id.toString()) != null
                || pending.containsKey(id.toString())) {
                throw new IllegalArgumentException("Duplicate or foreign decoration type " + id);
            }

            pending.put(id.toString(), new Typed<>(codec, factory));
        }
    }

    private CustomDecorationRegistry() {

    }
}
