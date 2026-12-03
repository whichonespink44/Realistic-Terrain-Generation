package com.whichonespink.rtg.config.json5;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import de.marhali.json5.Json5;
import de.marhali.json5.Json5Element;
import de.marhali.json5.config.DuplicateKeyStrategy;
import de.marhali.json5.config.Json5Options;
import de.marhali.json5.exception.Json5Exception;

/**
 * Decodes JSON5 values for Json5Document without deciding how the source text should be edited.
 *
 * <p>Numeric tokens are validated and decoded here before the JSON5 parser handles the remaining grammar.
 * Temporary placeholders avoid the parser's numeric conversion quirks, then the decoded numbers are restored
 * in traversal order. Setting-specific bounds and finite-number checks belong to the config validators.
 */
final class Json5Values {

    private static final Json5 PARSER = new Json5(Json5Options.builder()
        .duplicateKeyStrategy(DuplicateKeyStrategy.UNIQUE).build());
    private static final Pattern NUMBER = Pattern.compile(
        "[+-]?(?:Infinity|NaN|0[xX][0-9a-fA-F]+|(?:(?:0|[1-9][0-9]*)(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?)");
    private static final int MAX_NUMBER_LENGTH = 4096;

    private Json5Values() {

    }

    static JsonElement parse(String source) throws IOException {

        return parse(source, new Json5Tokens(source).tokens());
    }

    static JsonElement parse(String source, List<Json5Tokens.Token> tokens) throws IOException {

        // json5-java 3.0.0 misreads some exponents and trailing decimals, and accepts leading zeroes.
        // Validate/decode numeric tokens ourselves. Only the parser's temporary input uses placeholders.
        var numbers = new ArrayList<Number>();
        var parserText = new StringBuilder();
        int previousEnd = 0;
        for (int index = 0; index < tokens.size(); index++) {
            var token = tokens.get(index);
            boolean key = index + 1 < tokens.size() && tokens.get(index + 1).text().equals(":");
            if (!key && numeric(token.text())) {
                numbers.add(number(token.text()));
                parserText.append(source, previousEnd, token.start()).append('0');
                previousEnd = token.end();
            }
        }

        parserText.append(source, previousEnd, source.length());
        try {
            var parsed = PARSER.parse(parserText.toString());
            if (parsed == null) {
                throw new IOException("Expected JSON5 object");
            }

            var remaining = numbers.iterator();
            JsonElement result = convert(parsed, remaining);
            if (remaining.hasNext()) {
                throw new IOException("JSON5 numeric token mismatch");
            }

            return result;
        }
        catch (Json5Exception exception) {
            throw new IOException("Invalid JSON5: " + exception.getMessage(), exception);
        }
    }

    private static boolean numeric(String text) {

        char first = text.charAt(0);
        return first == '+' || first == '-' || first == '.' || first >= '0' && first <= '9'
            || text.equals("NaN") || text.equals("Infinity");
    }

    private static Number number(String text) throws IOException {

        if (text.length() > MAX_NUMBER_LENGTH || !NUMBER.matcher(text).matches()) {
            throw new IOException("Invalid JSON5 number (maximum " + MAX_NUMBER_LENGTH + " characters): "
                + text.substring(0, Math.min(text.length(), 80)));
        }

        int signOffset = text.startsWith("+") || text.startsWith("-") ? 1 : 0;
        String unsigned = text.substring(signOffset);
        if (unsigned.equals("NaN")) {
            return Double.NaN;
        }

        if (unsigned.equals("Infinity")) {
            return text.startsWith("-") ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }

        if (unsigned.startsWith("0x") || unsigned.startsWith("0X")) {
            var integer = new BigInteger(unsigned.substring(2), 16);
            return text.startsWith("-") ? integer.negate() : integer;
        }

        try {
            var decimal = new BigDecimal(text);
            if (decimal.signum() == 0 && text.startsWith("-")) {
                return -0.0;
            }

            return decimal;
        }
        catch (NumberFormatException exception) {

            // Very large exponents remain valid syntax. Typed config validation rejects non-finite values.
            return Double.parseDouble(text);
        }
    }

    private static JsonElement convert(Json5Element value, Iterator<Number> numbers) throws IOException {

        if (value.isJson5Object()) {
            var result = new JsonObject();
            for (var entry : value.getAsJson5Object().entrySet()) {
                result.add(entry.getKey(), convert(entry.getValue(), numbers));
            }

            return result;
        }

        if (value.isJson5Array()) {
            var result = new JsonArray();
            for (var entry : value.getAsJson5Array()) {
                result.add(convert(entry, numbers));
            }

            return result;
        }

        if (value.isJson5Null()) {
            return JsonNull.INSTANCE;
        }

        var primitive = value.getAsJson5Primitive();
        if (primitive.isNumber()) {
            if (!numbers.hasNext()) {
                throw new IOException("JSON5 numeric token mismatch");
            }

            return new JsonPrimitive(numbers.next());
        }

        if (primitive.isBoolean()) {
            return new JsonPrimitive(primitive.getAsBoolean());
        }

        return new JsonPrimitive(primitive.getAsString());
    }
}
