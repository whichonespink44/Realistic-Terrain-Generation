package com.whichonespink.rtg.definition;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;

/**
 * Provides a read-only definition view for validation and resolved world settings.
 *
 * <p>Construction and document lookup both deep-copy JSON values, so callers can't mutate the stored
 * definitions through an input or returned object. Keys have a stable sorted order. The resolver takes a
 * separate mutable copy when preparing its next transaction, leaving earlier snapshots unchanged.
 */
public final class DefinitionSnapshot implements DefinitionView {

    private final Map<DefinitionKey, JsonObject> documents;

    public DefinitionSnapshot(Map<DefinitionKey, JsonObject> source) {

        var copy = new TreeMap<DefinitionKey, JsonObject>();
        for (var entry : source.entrySet()) {
            copy.put(entry.getKey(), entry.getValue().deepCopy());
        }

        documents = Collections.unmodifiableMap(copy);
    }

    @Override
    public Set<DefinitionKey> keys() {

        return documents.keySet();
    }

    @Override
    public JsonObject document(DefinitionKey key) {

        var value = documents.get(key);
        return value == null ? null : value.deepCopy();
    }

    Map<DefinitionKey, JsonObject> copyDocuments() {

        var copy = new TreeMap<DefinitionKey, JsonObject>();
        for (var key : keys()) {
            copy.put(key, document(key));
        }

        return copy;
    }
}
