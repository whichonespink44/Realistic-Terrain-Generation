package com.whichonespink.rtg.config.json5;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Keeps a parsed JSON5 object together with the source ranges needed to edit it without rewriting the file.
 *
 * <p>Value changes, missing defaults and renamed keys are spliced into the original text. Unaffected formatting
 * and comments stay in place, and every changed document is parsed again before it's returned. Help updates
 * replace only explicitly marked RTG blocks. File access and typed setting validation belong to the callers.
 */
public final class Json5Document {

    private static final int MAX_CHARACTERS = 8 * 1024 * 1024;
    private final String source;
    private final JsonObject values;
    private final Node root;
    private final List<Json5Tokens.Token> comments;

    private Json5Document(String source, JsonObject values, Node root, List<Json5Tokens.Token> comments) {

        this.source = source;
        this.values = values;
        this.root = root;
        this.comments = comments;
    }

    public static Json5Document parse(String source) throws IOException {

        Objects.requireNonNull(source, "source");
        if (source.length() > MAX_CHARACTERS) {
            throw new IOException("JSON5 text exceeds " + MAX_CHARACTERS + " characters");
        }

        // Bound nesting before invoking the recursive third-party parser.
        var scanned = new Json5Tokens(source);
        try {
            var parsed = Json5Values.parse(source, scanned.tokens());
            if (parsed == null || !parsed.isJsonObject()) {
                throw new IOException("RTG config must contain one JSON5 object");
            }

            var index = new Index(scanned.tokens());
            Node root = index.value();
            if (index.cursor != index.tokens.size()) {
                throw new IOException("Unexpected trailing JSON5 data");
            }

            return new Json5Document(source, parsed.getAsJsonObject(), root, scanned.comments());
        }
        catch (IllegalArgumentException | IndexOutOfBoundsException exception) {
            throw new IOException("Invalid JSON5: " + exception.getMessage(), exception);
        }
    }

    public String text() {

        return source;
    }

    public JsonObject values() {

        return values.deepCopy();
    }

    /**
     * Replaces only the selected value. Missing object members are inserted without rewriting their neighbours.
     */
    public Json5Document withValue(List<String> path, JsonElement value) throws IOException {

        if (value == null) {
            return withoutValue(path);
        }

        if (path.isEmpty()) {
            throw new IllegalArgumentException("A setting path must not be empty");
        }

        Node node = root;
        for (int index = 0; index < path.size(); index++) {
            String key = Objects.requireNonNull(path.get(index), "path member");
            if (node.members == null) {
                throw new IOException("Setting parent is not an object: " + path);
            }

            Member member = node.members.get(key);
            if (member == null) {
                JsonElement addition = value.deepCopy();
                for (int nested = path.size() - 1; nested >= 0; nested--) {
                    var object = new JsonObject();
                    object.add(path.get(nested), addition);
                    addition = object;
                }

                return withDefaults(parse(addition.toString()));
            }

            node = member.value;
        }

        return apply(List.of(new Edit(node.start, node.end, value.toString())));
    }

    private Json5Document withoutValue(List<String> path) throws IOException {

        Node node = root;
        Member member = null;
        for (String key : path) {
            if (node.members == null) {
                throw new IOException("Setting parent is not an object: " + path);
            }

            member = node.members.get(key);
            if (member == null) {
                return this;
            }

            node = member.value;
        }

        if (member == null) {
            throw new IllegalArgumentException("A setting path must not be empty");
        }

        var tokens = new Json5Tokens(source).tokens();
        var edits = new ArrayList<Edit>();
        int first = -1;
        int last = -1;
        for (int index = 0; index < tokens.size(); index++) {
            var token = tokens.get(index);
            if (token.start() >= member.keyStart && token.end() <= member.value.end) {
                if (first < 0) {
                    first = index;
                }

                last = index;
                edits.add(new Edit(token.start(), token.end(), ""));
            }
        }

        int comma = -1;
        if (last + 1 < tokens.size() && tokens.get(last + 1).text().equals(",")) {
            comma = last + 1;
        }
        else if (first > 0 && tokens.get(first - 1).text().equals(",")) {
            comma = first - 1;
        }

        if (comma >= 0) {
            var token = tokens.get(comma);
            edits.add(new Edit(token.start(), token.end(), ""));
        }

        return apply(edits);
    }

    public Json5Document withDefaults(Json5Document defaults) throws IOException {

        var edits = new ArrayList<Edit>();
        collectDefaults(root, defaults.root, defaults.source, edits);
        return apply(edits);
    }

    public Json5Document renameSetting(String section, String oldKey, String newKey) throws IOException {

        Member parent = root.members.get(section);
        if (parent == null || parent.value.members == null) {
            return this;
        }

        Member old = parent.value.members.get(oldKey);
        if (old == null || parent.value.members.containsKey(newKey)) {
            return this;
        }

        for (var token : new Json5Tokens(source).tokens()) {
            if (token.start() == old.keyStart) {
                return apply(List.of(new Edit(token.start(), token.end(), newKey)));
            }
        }

        return this;
    }

    /**
     * Only exact RTG-owned block comments may be replaced. Ordinary comments are never inferred as owned.
     */
    public Json5Document withHelp(String id, String description) throws IOException {

        if (id == null || id.isEmpty() || description == null || description.contains("*/")) {
            throw new IllegalArgumentException("Invalid RTG help block");
        }

        for (int index = 0; index < id.length(); index++) {
            char character = id.charAt(index);
            if (!(character >= 'a' && character <= 'z') && !(character >= '0' && character <= '9')
                && "_-./".indexOf(character) < 0) {
                throw new IllegalArgumentException("Invalid RTG help identifier: " + id);
            }
        }

        String newline = newline();
        String opening = "/* <rtg:help:" + id + ">";
        String closing = "</rtg:help:" + id + "> */";
        String replacement = opening + newline + description.replace("\r\n", "\n").replace("\n", newline)
            + newline + closing;
        Json5Tokens.Token found = null;
        for (var comment : comments) {
            if (comment.text().startsWith(opening) && comment.text().endsWith(closing)) {
                if (found != null) {
                    throw new IOException("Ambiguous duplicate RTG help block: " + id);
                }

                found = comment;
            }
        }

        if (found != null) {
            int lineStart = found.start();
            while (lineStart > 0 && !Json5Tokens.lineEnd(source.charAt(lineStart - 1))) {
                lineStart--;
            }

            String indent = source.substring(lineStart, found.start());
            if (indent.isBlank()) {
                replacement = replacement.replace(newline, newline + indent);
            }

            return apply(List.of(new Edit(found.start(), found.end(), replacement)));
        }

        int insertion = source.startsWith("\ufeff") ? 1 : 0;
        Node node = root;
        Member setting = null;
        for (String part : id.split("\\.")) {
            setting = node.members == null ? null : node.members.get(part);
            if (setting == null) {
                break;
            }

            node = setting.value;
        }

        if (setting != null) {
            insertion = setting.keyStart;
            int lineStart = insertion;
            while (lineStart > 0 && !Json5Tokens.lineEnd(source.charAt(lineStart - 1))) {
                lineStart--;
            }

            String indent = source.substring(lineStart, insertion);
            if (!indent.isBlank()) {
                indent = "";
            }

            replacement = replacement.replace(newline, newline + indent);
            return apply(List.of(new Edit(insertion, insertion, replacement + newline + indent)));
        }

        return apply(List.of(new Edit(insertion, insertion, replacement + newline)));
    }

    private void collectDefaults(Node target, Node defaults, String defaultSource, List<Edit> edits) {

        if (target.members == null || defaults.members == null) {
            return;
        }

        var additions = new ArrayList<Member>();
        for (var entry : defaults.members.entrySet()) {
            Member present = target.members.get(entry.getKey());
            if (present == null) {
                additions.add(entry.getValue());
            }
            else {
                collectDefaults(present.value, entry.getValue().value, defaultSource, edits);
            }
        }

        if (additions.isEmpty()) {
            return;
        }

        if (target.lastValueEnd >= 0 && !target.trailingComma) {
            edits.add(new Edit(target.lastValueEnd, target.lastValueEnd, ","));
        }

        int insertion = target.end - 1;
        int lineStart = insertion;
        while (lineStart > target.start && !Json5Tokens.lineEnd(source.charAt(lineStart - 1))) {
            lineStart--;
        }

        String closingIndent = source.substring(lineStart, insertion);
        boolean ownLine = closingIndent.isBlank();
        if (ownLine) {
            insertion = lineStart;
        }
        else {
            closingIndent = "";
        }

        String newline = newline();
        String indent = closingIndent + "    ";
        var added = new StringBuilder();
        if (!ownLine) {
            added.append(newline);
        }

        for (Member member : additions) {
            added.append(indent).append(defaultSource, member.keyStart, member.value.end).append(',').append(newline);
        }

        edits.add(new Edit(insertion, insertion, added.toString()));
    }

    private String newline() {

        return source.contains("\r\n") ? "\r\n" : "\n";
    }

    private Json5Document apply(List<Edit> edits) throws IOException {

        if (edits.isEmpty()) {
            return this;
        }

        var ordered = new ArrayList<>(edits);

        // Apply later insertions first when several additions share an offset.
        Collections.reverse(ordered);
        ordered.sort(Comparator.comparingInt(Edit::start).reversed());
        var result = new StringBuilder(source);
        for (Edit edit : ordered) {
            result.replace(edit.start, edit.end, edit.replacement);
        }

        if (source.contentEquals(result)) {
            return this;
        }

        // An edit is never eligible for saving until the complete result parses again.
        return parse(result.toString());
    }

    private record Edit(int start, int end, String replacement) {

    }

    private record Member(int keyStart, Node value) {

    }

    private record Node(int start, int end, Map<String, Member> members, int lastValueEnd, boolean trailingComma) {

    }

    private static final class Index {

        private final List<Json5Tokens.Token> tokens;
        private int cursor;

        private Index(List<Json5Tokens.Token> tokens) {

            this.tokens = tokens;
        }

        private Node value() throws IOException {

            var start = tokens.get(cursor++);
            if (!start.text().equals("{") && !start.text().equals("[")) {
                return new Node(start.start(), start.end(), null, -1, false);
            }

            boolean object = start.text().equals("{");
            String closing = object ? "}" : "]";
            Map<String, Member> members = null;
            if (object) {
                members = new LinkedHashMap<>();
            }

            int lastValueEnd = -1;
            boolean trailingComma = false;
            while (!tokens.get(cursor).text().equals(closing)) {
                Json5Tokens.Token key = null;
                if (object) {
                    key = tokens.get(cursor++);
                    require(":");
                }

                Node child = value();
                if (object) {
                    String decoded = Json5Values.parse(
                        "{" + key.text() + ":0}").getAsJsonObject().keySet().iterator().next();
                    members.put(decoded, new Member(key.start(), child));
                }

                lastValueEnd = child.end;
                trailingComma = tokens.get(cursor).text().equals(",");
                if (trailingComma) {
                    cursor++;
                }
                else if (!tokens.get(cursor).text().equals(closing)) {
                    throw new IOException("Expected JSON5 comma");
                }
            }

            var end = tokens.get(cursor++);
            return new Node(start.start(), end.end(), members, lastValueEnd, trailingComma);
        }

        private void require(String token) throws IOException {

            if (!tokens.get(cursor++).text().equals(token)) {
                throw new IOException("Expected JSON5 " + token);
            }
        }
    }
}
