package com.whichonespink.rtg.api.definition;

import java.util.Objects;

import com.google.gson.JsonElement;

/**
 * Describes one edit within a definition transaction.
 *
 * <p>An empty path selects the whole document. Other paths use JSON Pointer escaping, with array
 * members selected by @ followed by their stable id instead of a numeric index. Additions may specify
 * an existing array member's id in before to control insertion order.
 *
 * <p>The constructor checks the edit's basic shape and copies its JSON value. The accessor returns
 * another copy. Target existence, patch compatibility and the complete candidate graph are checked
 * when DefinitionResolver applies the enclosing transaction.
 */
public record DefinitionEdit(Action action, DefinitionKey definition, String path, JsonElement value, String before) {

    public enum Action {ADD, PATCH, REPLACE, REMOVE}

    public DefinitionEdit {

        Objects.requireNonNull(action);
        Objects.requireNonNull(definition);
        Objects.requireNonNull(path);
        if (!path.isEmpty() && !path.startsWith("/")) {
            throw new IllegalArgumentException("Definition path must be empty or start with /");
        }

        if (action == Action.REMOVE && value != null) {
            throw new IllegalArgumentException("Remove does not accept a value");
        }

        if (action != Action.REMOVE && value == null) {
            throw new IllegalArgumentException("Edit needs a value");
        }

        if (before != null && action != Action.ADD) {
            throw new IllegalArgumentException("Only array additions accept before");
        }

        value = value == null ? null : value.deepCopy();
    }

    @Override
    public JsonElement value() {

        return value == null ? null : value.deepCopy();
    }
}
