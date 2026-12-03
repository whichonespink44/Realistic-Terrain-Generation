package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.whichonespink.rtg.config.file.Json5ConfigFile;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks JSON5 parsing and edits that preserve surrounding document text.
 *
 * <p>Fixtures cover numeric syntax, insertions, generated help comments, rejected input and file
 * recovery. An optional external syntax corpus can also be checked. Duplicate keys are deliberately
 * rejected even when a general JSON5 fixture treats them as valid.</p>
 */
final class Json5DocumentTest {

    private Json5DocumentTest() {

    }

    static void run(Path directory) throws IOException {

        syntaxAndPreservation();
        numericValues();
        insertions();
        helpOwnership();
        rejection();
        fileRecovery(directory);
    }

    static void syntaxFixtures(Path directory) throws IOException {

        int checked = 0;
        var failures = new ArrayList<String>();
        try (var files = Files.walk(directory)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!Files.isRegularFile(file) || file.startsWith(directory.resolve("todo"))) {
                    continue;
                }

                boolean valid = name.endsWith(".json") || name.endsWith(".json5");
                if (name.equals("duplicate-keys.json")) {
                    valid = false; // RTG deliberately rejects ambiguous config keys.
                }

                if (!valid && !name.endsWith(".js") && !name.endsWith(".txt") && !name.equals("duplicate-keys.json")) {
                    continue;
                }

                String source = Files.readString(file);
                boolean parsed;
                try {
                    Json5Document.parse("{fixture:\n" + source + "\n}");
                    parsed = true;
                }
                catch (IOException exception) {
                    parsed = false;
                }

                if (parsed != valid) {
                    failures.add(directory.relativize(file) + ": expected valid=" + valid);
                }

                checked++;
            }
        }

        check(checked > 0, "No syntax fixtures found");
        check(failures.isEmpty(), "Syntax fixture failures: " + failures);
        System.out.println("JSON5 syntax fixtures passed: " + checked);
    }

    private static void syntaxAndPreservation() throws IOException {

        String source = "\ufeff// intro\r\n{unquoted: +.5, hex: 0xFF, 'single': 'it\\\'s fine', "
            + "end: 5., infinity: -Infinity, nan: NaN, \\u0061: 'Unicode', "
            + "continuation: 'one\\\r\ntwo', array: [true, null, {nested: 1},], "
            + "/* custom */ extra: '/* not a comment */'} // ending\r\n";
        var document = Json5Document.parse(source);
        check(document.text().equals(source), "Exact JSON5 syntax retained");
        check(document.values().get("hex").getAsInt() == 255, "Hex decoded");
        check(document.values().get("unquoted").getAsDouble() == .5, "Decimal decoded");
        check(document.values().has("a"), "Escaped key decoded");
        check(document.withDefaults(Json5Document.parse("{hex: 10, a: 'other'}")).text().equals(source),
            "Existing values and escaped keys untouched");
        var copied = document.values();
        copied.remove("hex");
        check(document.values().has("hex"), "Values cannot mutate document");
    }

    private static void numericValues() throws IOException {

        var values = Json5Document.parse("{a:1.2e3, b:5e0, c:5.e4, d:-0, e:[-0x20, +17, .125], "
            + "nested:{z:3, a:4}, huge:1e999999999999, small:1e-999999999999}").values();
        check(values.get("a").getAsDouble() == 1200, "Exponent value preserved");
        check(values.get("b").getAsDouble() == 5, "Zero exponent preserved");
        check(values.get("c").getAsDouble() == 50000, "Trailing decimal with exponent preserved");
        check(Double.doubleToRawLongBits(values.get("d").getAsDouble()) == Double.doubleToRawLongBits(-0.0),
            "Negative zero preserved");
        var array = values.getAsJsonArray("e");
        check(array.get(0).getAsInt() == -32 && array.get(1).getAsInt() == 17
            && array.get(2).getAsDouble() == .125, "Mixed numeric array order");
        check(values.getAsJsonObject("nested").get("z").getAsInt() == 3
            && values.getAsJsonObject("nested").get("a").getAsInt() == 4, "Source order rather than key sorting");
        check(Double.isInfinite(values.get("huge").getAsDouble()), "Overflow available to typed validation");
        check(values.get("small").getAsDouble() == 0, "Underflow preserved");
        String[] invalid = {"00", "01", "-01", "+09", "0x", "1e", "1e+", "1..", ".", "--1"};
        for (String number : invalid) {
            try {
                Json5Document.parse("{number:" + number + "}");
                throw new AssertionError("Invalid numeric syntax accepted: " + number);
            }
            catch (IOException expected) {
                check(expected.getMessage().contains("number"), "Numeric syntax diagnosed");
            }
        }
    }

    private static void insertions() throws IOException {

        var defaults = Json5Document.parse("{section: {kept: 8, added: true}, fresh: [1, 2]}");
        String[] inputs = {
            "{}", "{ /* empty */ }", "{section:{kept:0}}", "{section:{kept:0},}",
            "{section:{kept:0 // tail\n}}", "{section:{kept:0, /* tail */ }}",
            "{section:{kept:0}\r\n  // closing comment\r\n}",
            "{section:null}", "{section:false}", "{section:[]}",
            "{\nsection: {\nkept: 0\n}\n}", "{section:{}, extra: 0x20}"
        };
        for (String input : inputs) {
            var original = Json5Document.parse(input);
            var edited = original.withDefaults(defaults);
            check(edited.values().has("fresh"), "Missing root value inserted: " + input);
            check(edited.withDefaults(defaults).text().equals(edited.text()), "Defaults idempotent: " + input);
            if (original.values().has("section") && !original.values().get("section").isJsonObject()) {
                check(edited.values().get("section").equals(original.values().get("section")),
                    "Invalid section retained: " + input);
            }
        }

        String custom = "// header\r\n{\r\n  section: {kept: 0x10 /* my explanation */},\r\n"
            + "  unknown: ['a', 2,], // user extension\r\n}\r\n// footer";
        String updated = Json5Document.parse(custom).withDefaults(defaults).text();
        check(updated.contains("kept: 0x10, /* my explanation */"), "Value spelling and custom comment retained");
        check(updated.contains("unknown: ['a', 2,], // user extension\r\n"), "Unknown entry retained exactly");
        check(updated.startsWith("// header\r\n") && updated.endsWith("\r\n// footer"), "Outer comments retained");
    }

    private static void helpOwnership() throws IOException {

        String source = "\ufeff// user's note\r\n{value: '/* <rtg:help:world>old</rtg:help:world> */'}";
        var original = Json5Document.parse(source);
        var initial = original.withHelp("world", "First description");
        check(initial.text().startsWith("\ufeff/* <rtg:help:world>\r\n"), "BOM and CRLF respected");
        var updated = initial.withHelp("world", "Updated description");
        check(updated.text().contains("Updated description") && !updated.text().contains("First description"),
            "Owned description refreshed");
        check(updated.text().endsWith(source.substring(1)), "User text and marker-like string preserved exactly");
        check(updated.withHelp("world", "Updated description").text().equals(updated.text()), "Help idempotent");
        String ambiguous = "/* <rtg:help:world> first </rtg:help:world> */\n"
            + "/* <rtg:help:world> second </rtg:help:world> */\n{}";
        try {
            Json5Document.parse(ambiguous).withHelp("world", "replacement");
            throw new AssertionError("Duplicate help block overwritten");
        }
        catch (IOException expected) {
            check(expected.getMessage().contains("Ambiguous"), "Ambiguous ownership diagnosed");
        }
    }

    private static void rejection() throws IOException {

        List<String> invalid = List.of("", "// comments only", "[]", "null", "{a:}", "{a:1 a:2}",
            "{a:1, a:2}", "{a:1, '\\u0061':2}", "{a:{x:1,x:2}}", "{} trailing", "{} {}",
            "{a: 'unfinished}", "{/* unfinished", "{a: [1,,2]}", "{a:0b10}",
            "{a:0o10}", "{a:1_000}", "{a:undefined}", "{a:1;}", "{a:'unescaped\nline'}",
            "{a:" + "[".repeat(129) + "0" + "]".repeat(129) + "}");
        for (String source : invalid) {
            try {
                Json5Document.parse(source);
                throw new AssertionError("Invalid JSON5 accepted: " + source);
            }
            catch (IOException expected) {
                check(!expected.getMessage().isBlank(), "Useful parse diagnostic");
            }
        }
    }

    private static void fileRecovery(Path directory) throws IOException {

        var defaults = Json5Document.parse("{enabled:true, section:{added:1}}");
        Path path = directory.resolve("json5-lifecycle.json5");
        var first = Json5ConfigFile.load(path, defaults, Map.of("overview", "RTG settings"));
        check(first.written() && first.warnings().isEmpty(), "Fresh file written");
        var second = Json5ConfigFile.load(path, defaults, Map.of("overview", "RTG settings"));
        check(!second.written() && second.warnings().isEmpty(), "Second load does not rewrite");
        String malformed = "// keep this\n{broken:";
        Files.writeString(path, malformed);
        var failed = Json5ConfigFile.load(path, defaults, Map.of());
        check(!failed.warnings().isEmpty() && !failed.written(), "Malformed file warns and defaults");
        check(failed.document().text().equals(defaults.text()), "File-level fallback");
        check(Files.readString(path).equals(malformed), "Malformed file unchanged");
        String ambiguous = "/* <rtg:help:overview>one</rtg:help:overview> */\n"
            + "/* <rtg:help:overview>two</rtg:help:overview> */\n{enabled:false}";
        Files.writeString(path, ambiguous);
        var duplicateHelp = Json5ConfigFile.load(path, defaults, Map.of("overview", "Updated"));
        check(!duplicateHelp.warnings().isEmpty() && !duplicateHelp.written(), "Ambiguous help warns");
        check(Files.readString(path).equals(ambiguous), "Ambiguous help prevents the entire write");
        Files.writeString(path, "{enabled: 'wrong type', unknown: 0x20}");
        var invalidValue = Json5ConfigFile.load(path, defaults, Map.of());
        check(invalidValue.document().values().get("enabled").getAsString().equals("wrong type"),
            "Typed validation must not erase invalid user value");
        check(Files.readString(path).contains("unknown: 0x20"), "Unknown raw spelling retained on disk");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
