package com.whichonespink.rtg.definition;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;

/**
 * Decodes a versioned JSON definition layer into ordered transactions for DefinitionResolver.
 *
 * <p>Unknown fields, malformed edits and unsupported versions become warnings. A bad transaction is omitted
 * as a whole without discarding valid neighbouring transactions. This decoder checks the layer's structure,
 * while the resolver and its validators check whether each transaction can be applied to the definitions.
 */
public record DefinitionLayer(List<Transaction> transactions, List<String> warnings) {

    public record Transaction(String id, List<DefinitionEdit> edits) {

        public Transaction {

            DefinitionKey.requireId(id);
            edits = List.copyOf(edits);
        }
    }

    public DefinitionLayer {

        transactions = List.copyOf(transactions);
        warnings = List.copyOf(warnings);
    }

    public static DefinitionLayer decode(JsonObject document, String source) {

        var result = new ArrayList<Transaction>();
        var warnings = new ArrayList<String>();
        try {
            fields(document, Set.of("version", "transactions"));
            var version = document.get("version");
            if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()
                || version.getAsBigDecimal().compareTo(BigDecimal.ONE) != 0) {
                throw new IllegalArgumentException("Expected definition layer version 1");
            }

            var entries = document.get("transactions");
            if (entries == null || !entries.isJsonArray() || entries.getAsJsonArray().size() > 1024) {
                throw new IllegalArgumentException("Expected at most 1024 transactions");
            }

            int index = 0;
            for (var value : entries.getAsJsonArray()) {
                try {
                    result.add(transaction(value));
                }
                catch (IllegalArgumentException exception) {
                    warnings.add(source + " transaction[" + index + "]: " + exception.getMessage());
                }

                index++;
            }
        }
        catch (IllegalArgumentException exception) {
            warnings.add(source + ": " + exception.getMessage());
        }

        return new DefinitionLayer(result, warnings);
    }

    private static Transaction transaction(JsonElement value) {

        var object = object(value);
        fields(object, Set.of("id", "edits"));
        String id = string(object, "id");
        var edits = object.get("edits");
        if (edits == null || !edits.isJsonArray() || edits.getAsJsonArray().isEmpty()
            || edits.getAsJsonArray().size() > 1024) {
            throw new IllegalArgumentException("Expected 1 to 1024 edits in " + id);
        }

        var result = new ArrayList<DefinitionEdit>();
        for (var element : edits.getAsJsonArray()) {
            var edit = object(element);
            fields(edit, Set.of("action", "type", "definition", "path", "value", "before"));
            var action = DefinitionEdit.Action.valueOf(string(edit, "action").toUpperCase(Locale.ROOT));
            var key = new DefinitionKey(string(edit, "type"), string(edit, "definition"));
            String before = edit.has("before") ? string(edit, "before") : null;
            result.add(new DefinitionEdit(action, key, string(edit, "path"), edit.get("value"), before));
        }

        return new Transaction(id, result);
    }

    private static JsonObject object(JsonElement value) {

        if (value == null || !value.isJsonObject()) {
            throw new IllegalArgumentException("Expected an object");
        }

        return value.getAsJsonObject();
    }

    private static String string(JsonObject object, String key) {

        var value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected a string for " + key);
        }

        return value.getAsString();
    }

    private static void fields(JsonObject object, Set<String> allowed) {

        for (String key : object.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException("Unknown definition operation field " + key);
            }
        }
    }
}
