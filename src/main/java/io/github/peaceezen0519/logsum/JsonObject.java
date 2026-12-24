package io.github.peaceezen0519.logsum;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads a JSON object into a flat map. Nested keys are joined with dots, so that
 * {@code {"log": {"level": "INFO"}}} has the key {@code log.level}, as if it were written
 * {@code {"log.level": "INFO"}}. Log formats use both.
 */
final class JsonObject {
    /** Deeper nesting is rejected, because it could overflow the stack. */
    private static final int MAX_DEPTH = 64;

    private static final Pattern LITERAL =
            Pattern.compile("true|false|null|-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?");

    private static final class SyntaxException extends Exception {
        private static final long serialVersionUID = 1L;

        SyntaxException() {
            // Without a stack trace, because a log can have many lines that only look like JSON
            super(null, null, false, false);
        }
    }

    private final String text;
    private final Map<String, String> values = new HashMap<>();
    private int position;
    private int depth;

    private JsonObject(String text) {
        this.text = text;
    }

    /**
     * Returns the strings, numbers and booleans in the object as text. Nulls are left out, and so
     * is everything inside arrays. If a key is repeated, the first value counts.
     *
     * @return empty if the text is anything but one complete JSON object
     */
    static Optional<Map<String, String>> parse(String text) {
        JsonObject json = new JsonObject(text);
        try {
            json.skipSpace();
            json.object("", true);
            json.skipSpace();
            return json.position == text.length() ? Optional.of(json.values) : Optional.empty();
        } catch (SyntaxException e) {
            return Optional.empty();
        }
    }

    private void object(String prefix, boolean keep) throws SyntaxException {
        open('{');
        if (!closes('}')) {
            do {
                skipSpace();
                String key = string();
                skipSpace();
                expect(':');
                value(keep ? prefix + key : "", keep);
                skipSpace();
            } while (take(','));
            expect('}');
        }
        depth--;
    }

    private void array() throws SyntaxException {
        open('[');
        if (!closes(']')) {
            do {
                value("", false);
                skipSpace();
            } while (take(','));
            expect(']');
        }
        depth--;
    }

    private void value(String key, boolean keep) throws SyntaxException {
        skipSpace();
        String value;
        switch (peek()) {
            case '{' -> {
                object(key + ".", keep);
                return;
            }
            case '[' -> {
                array();
                return;
            }
            case '"' -> value = string();
            default -> {
                value = literal();
                if (value.equals("null")) {
                    return;
                }
            }
        }
        if (keep) {
            values.putIfAbsent(key, value);
        }
    }

    private String literal() throws SyntaxException {
        int start = position;
        while (position < text.length() && ",]} \t\r\n".indexOf(text.charAt(position)) < 0) {
            position++;
        }
        String literal = text.substring(start, position);
        if (!LITERAL.matcher(literal).matches()) {
            throw new SyntaxException();
        }
        return literal;
    }

    private String string() throws SyntaxException {
        expect('"');
        StringBuilder string = new StringBuilder();
        for (char c = next(); c != '"'; c = next()) {
            if (c < ' ') {
                throw new SyntaxException();
            }
            string.append(c == '\\' ? escaped() : c);
        }
        return string.toString();
    }

    private char escaped() throws SyntaxException {
        char c = next();
        return switch (c) {
            case '"', '\\', '/' -> c;
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> {
                int code = 0;
                for (int i = 0; i < 4; i++) {
                    char digit = next();
                    if (digit > 'f' || Character.digit(digit, 16) < 0) {
                        throw new SyntaxException();
                    }
                    code = code * 16 + Character.digit(digit, 16);
                }
                yield (char) code;
            }
            default -> throw new SyntaxException();
        };
    }

    private void open(char bracket) throws SyntaxException {
        expect(bracket);
        if (++depth > MAX_DEPTH) {
            throw new SyntaxException();
        }
    }

    private boolean closes(char bracket) {
        skipSpace();
        return take(bracket);
    }

    private void skipSpace() {
        while (position < text.length() && " \t\r\n".indexOf(text.charAt(position)) >= 0) {
            position++;
        }
    }

    private boolean take(char c) {
        boolean found = position < text.length() && text.charAt(position) == c;
        if (found) {
            position++;
        }
        return found;
    }

    private void expect(char c) throws SyntaxException {
        if (!take(c)) {
            throw new SyntaxException();
        }
    }

    private char peek() throws SyntaxException {
        if (position == text.length()) {
            throw new SyntaxException();
        }
        return text.charAt(position);
    }

    private char next() throws SyntaxException {
        char c = peek();
        position++;
        return c;
    }
}
