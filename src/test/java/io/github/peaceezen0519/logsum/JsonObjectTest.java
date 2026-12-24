package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonObjectTest {
    private static void assertParses(Map<String, String> expected, String json) {
        assertEquals(Optional.of(expected), JsonObject.parse(json));
    }

    @Test
    void valuesBecomeText() {
        assertParses(Map.of(), "{}");
        assertParses(
                Map.of("a", "x", "b", "-1.5e3", "c", "true", "", "0"),
                " { \"a\" : \"x\", \"b\":-1.5e3,\"c\":true, \"d\": null, \"\":0 } ");
    }

    @Test
    void nestedKeysAreJoined() {
        assertParses(
                Map.of("a.b.c", "1", "a.d", "2", "e.f", "3"),
                "{\"a\": {\"b\": {\"c\": 1}, \"d\": 2}, \"e.f\": 3}");
    }

    @Test
    void arraysAreSkipped() {
        assertParses(
                Map.of("z", "1"),
                "{\"a\": [], \"b\": [1, \"]\", {\"z\": 2, \"y\": {\"x\": 3}}, [null]], \"z\": 1}");
    }

    @Test
    void theFirstOfRepeatedKeysCounts() {
        assertParses(Map.of("a", "1"), "{\"a\": 1, \"a\": 2}");
    }

    @Test
    void escapes() {
        assertParses(
                Map.of("a", "\" \\ / \b \f \n \r \t é 😀 😀"),
                "{\"a\": \"\\\" \\\\ \\/ \\b \\f \\n \\r \\t \\u00E9 \\ud83d\\uDE00 😀\"}");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "[]",
                "1",
                "{",
                "{}}",
                "{} x",
                "{a: 1}",
                "{\"a\"}",
                "{\"a\":}",
                "{\"a\": 1,}",
                "{\"a\": 1 \"b\": 2}",
                "{\"a\": 01}",
                "{\"a\": NaN}",
                "{\"a\": [1,]}",
                "{\"a\": [1}",
                "{\"a\": \"x}",
                "{\"a\": \"\\x\"}",
                "{\"a\": \"\\u12\"}",
                "{\"a\": \"\\u+123\"}",
                "{\"a\": \"\t\"}"
            })
    void rejectsAnythingElse(String text) {
        assertEquals(Optional.empty(), JsonObject.parse(text));
    }

    @Test
    void deepNestingDoesNotOverflowTheStack() {
        assertTrue(JsonObject.parse("{\"a\":" + "[".repeat(63) + "]".repeat(63) + "}").isPresent());
        assertEquals(Optional.empty(), JsonObject.parse("{\"a\":" + "[".repeat(1_000_000)));
        assertEquals(Optional.empty(), JsonObject.parse("{\"a\":".repeat(1_000_000)));
    }
}
