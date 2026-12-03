package com.whichonespink.rtg.api.definition;

/**
 * Identifies a definition by its type and document id.
 *
 * <p>Both parts are namespaced identifiers. The type identifies the definition family, while the id
 * selects a document within it. Construction checks identifier syntax, not whether the definition exists.
 *
 * <p>Keys sort by type and then id, giving definition maps a consistent order.
 */
public record DefinitionKey(String type, String id) implements Comparable<DefinitionKey> {

    public DefinitionKey {

        requireId(type);
        requireId(id);
    }

    public static void requireId(String value) {

        if (value == null || !value.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) {
            throw new IllegalArgumentException("Invalid definition identifier: " + value);
        }
    }

    @Override
    public int compareTo(DefinitionKey other) {

        int order = type.compareTo(other.type);
        return order == 0 ? id.compareTo(other.id) : order;
    }
}
