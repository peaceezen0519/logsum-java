package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

class JsonReportTest {
    private static final LocalDateTime TEN = LocalDateTime.of(2026, 3, 2, 10, 0);

    private final Summary summary = new Summary(ChronoUnit.HOURS, Level.WARN);

    private void add(LocalDateTime time, Level level, String message, String exception) {
        summary.add(new LogEntry(time, "", level, message, exception));
    }

    @Test
    void containsTheWholeSummary() {
        add(TEN, Level.NONE, "started", "");
        add(TEN.plusMinutes(5), Level.ERROR, "order 1 failed", "java.io.IOException");
        add(TEN.plusHours(1), Level.ERROR, "order 2 failed", "java.io.IOException");
        add(TEN.plusHours(1), Level.WARN, "slow", "");

        assertEquals(
                """
                {
                  "entries": 4,
                  "from": "2026-03-02T10:00:00",
                  "to": "2026-03-02T11:00:00",
                  "levels": {"ERROR": 2, "WARN": 1, "NONE": 1},
                  "periodUnit": "hour",
                  "periods": [
                    {"start": "2026-03-02T10:00:00", "entries": 2, "warnings": 0, "errors": 1},
                    {"start": "2026-03-02T11:00:00", "entries": 2, "warnings": 1, "errors": 1}
                  ],
                  "minLevel": "WARN",
                  "distinctMessages": 2,
                  "messages": [
                    {"count": 2, "level": "ERROR", "message": "order <n> failed", "exception": "java.io.IOException", "from": "2026-03-02T10:05:00", "to": "2026-03-02T11:00:00"},
                    {"count": 1, "level": "WARN", "message": "slow", "exception": null, "from": "2026-03-02T11:00:00", "to": "2026-03-02T11:00:00"}
                  ]
                }
                """,
                JsonReport.of(summary, 10));
    }

    @Test
    void anEmptySummaryHasTheSameKeys() {
        assertEquals(
                """
                {
                  "entries": 0,
                  "from": null,
                  "to": null,
                  "levels": {},
                  "periodUnit": "hour",
                  "periods": [],
                  "minLevel": "WARN",
                  "distinctMessages": 0,
                  "messages": []
                }
                """,
                JsonReport.of(summary, 10));
    }

    @Test
    void escapesSpecialCharacters() {
        add(TEN, Level.ERROR, "say \"hi\" C:\\tmp\ttab \u001B[ \u009B é 😀 %d", "");
        String json = JsonReport.of(summary, 10);
        assertTrue(
                json.contains(
                        "\"say \\\"hi\\\" C:\\\\tmp\\u0009tab \\u001b[ \\u009b é 😀 %d\""),
                json);
    }

    @Test
    void limitsAndCompletesMessages() {
        String message = "x".repeat(500);
        add(TEN, Level.ERROR, message, "");
        add(TEN, Level.WARN, "left out", "");
        String json = JsonReport.of(summary, 1);
        assertTrue(json.contains('"' + message + '"'), json);
        assertTrue(json.contains("\"distinctMessages\": 2"), json);
        assertTrue(!json.contains("left out"), json);
    }
}
