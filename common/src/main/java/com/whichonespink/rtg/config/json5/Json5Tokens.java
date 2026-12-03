package com.whichonespink.rtg.config.json5;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Records token and comment ranges so JSON5 edits can preserve the surrounding source text.
 *
 * <p>This scanner bounds nesting and token counts before recursive parsing. It doesn't validate the full
 * JSON5 grammar or decode values. Json5Values handles those separately.
 */
final class Json5Tokens {

    private static final int MAX_DEPTH = 128;
    private static final int MAX_TOKENS = 100_000;
    private final String source;
    private final List<Token> tokens = new ArrayList<>();
    private final List<Token> comments = new ArrayList<>();
    private int cursor;

    record Token(int start, int end, String text) {

    }

    Json5Tokens(String source) throws IOException {

        this.source = source;
        int depth = 0;
        while (cursor < source.length()) {
            char character = source.charAt(cursor);
            if (space(character)) {
                cursor++;
                continue;
            }

            int start = cursor;
            if (source.startsWith("//", cursor)) {
                cursor += 2;
                while (cursor < source.length() && !lineEnd(source.charAt(cursor))) {
                    cursor++;
                }

                comments.add(token(start));
            }
            else if (source.startsWith("/*", cursor)) {
                int end = source.indexOf("*/", cursor + 2);
                if (end < 0) {
                    throw new IOException("Unterminated JSON5 comment at character " + cursor);
                }

                cursor = end + 2;
                comments.add(token(start));
            }
            else if (character == '\'' || character == '"') {
                quoted(character);
                tokens.add(token(start));
            }
            else if ("{}[]:,".indexOf(character) >= 0) {
                cursor++;
                tokens.add(token(start));
                if (character == '{' || character == '[') {
                    depth++;
                    if (depth > MAX_DEPTH) {
                        throw new IOException("JSON5 nesting exceeds " + MAX_DEPTH);
                    }
                }
                else if (character == '}' || character == ']') {
                    depth--;
                    if (depth < 0) {
                        throw new IOException("Unexpected JSON5 closing bracket at character " + start);
                    }
                }
            }
            else {
                while (cursor < source.length()) {
                    char next = source.charAt(cursor);
                    if (space(next) || "{}[]:,\"'".indexOf(next) >= 0
                        || source.startsWith("//", cursor) || source.startsWith("/*", cursor)) {
                        break;
                    }

                    cursor++;
                }

                tokens.add(token(start));
            }

            if (tokens.size() + comments.size() > MAX_TOKENS) {
                throw new IOException("JSON5 token count exceeds " + MAX_TOKENS);
            }
        }
    }

    List<Token> tokens() {

        return List.copyOf(tokens);
    }

    List<Token> comments() {

        return List.copyOf(comments);
    }

    private Token token(int start) {

        return new Token(start, cursor, source.substring(start, cursor));
    }

    private void quoted(char quote) throws IOException {

        cursor++;
        while (cursor < source.length()) {
            char character = source.charAt(cursor++);
            if (character == quote) {
                return;
            }

            if (character == '\\' && cursor < source.length()) {
                cursor++;
            }
        }

        throw new IOException("Unterminated JSON5 string");
    }

    static boolean lineEnd(char character) {

        return character == '\r' || character == '\n' || character == '\u2028' || character == '\u2029';
    }

    static boolean space(char character) {

        return Character.isWhitespace(character) || Character.isSpaceChar(character) || character == '\ufeff';
    }
}
