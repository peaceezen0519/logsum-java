package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LogParserTest {
    private static List<LogEntry> parse(String... lines) {
        List<LogEntry> entries = new ArrayList<>();
        LogParser parser = new LogParser(entries::add);
        for (String line : lines) {
            parser.accept(line);
        }
        parser.finish();
        return entries;
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '~',
            textBlock =
                    """
                    2026-03-02 10:00:00,123 [main] INFO  shop.Orders - Created       ~ INFO  ~ shop.Orders - Created
                    2026-03-02T10:00:00.123Z  WARN 42 --- [main] shop.Orders  : Slow ~ WARN  ~ Slow
                    2026-03-02T10:00:00.1Z ERROR 42 --- [app] [ main] s.Orders : Bad ~ ERROR ~ Bad
                    2026-03-02 10:00:00,123 - shop.orders - CRITICAL - Down          ~ FATAL ~ Down
                    [2026-03-02 10:00:00] [WARNING] Slow                             ~ WARN  ~ Slow
                    2026-03-02 10:00:00 ERROR: Bad                                   ~ ERROR ~ Bad
                    2026-03-02 10:00:00 Changed level to DEBUG                       ~ NONE  ~ Changed level to DEBUG
                    2026-03-02 10:00:00 INFORMATION desk opened                      ~ NONE  ~ INFORMATION desk opened
                    2026-03-02 10:00:00                                              ~ NONE  ~ ''
                    2026-03-02 10:00:00 [error] Bad                                  ~ ERROR ~ Bad
                    [2026-03-02 10:00:00.123] [shop] [warning] Slow                  ~ WARN  ~ Slow
                    2026-03-02 10:00:00 [info     ] Created [shop.orders]            ~ INFO  ~ Created [shop.orders]
                    2026-03-02 10:00:00 critical: Down                               ~ FATAL ~ Down
                    2026-03-02 10:00:00 [error] info: missing                        ~ ERROR ~ info: missing
                    2026-03-02 10:00:00 [notice] Started                             ~ INFO  ~ Started
                    2026-03-02 10:00:00 [emerg] No port                              ~ FATAL ~ No port
                    2026/03/02 10:00:00 ERROR Bad                                    ~ ERROR ~ Bad
                    2026-03-02 10:00:00 NOTICE Started                               ~ INFO  ~ Started
                    2026-03-02 10:00:00 [CRIT] Down                                  ~ FATAL ~ Down
                    2026-03-02 10:00:00 - shop - ALERT - Down                        ~ FATAL ~ Down
                    2026-03-02 10:00:00 EMERGENCY: Down                              ~ FATAL ~ Down
                    2026-03-02 10:00:00 [EMERG] No port                              ~ FATAL ~ No port
                    2026-03-02 10:00:00 PANIC Down                                   ~ FATAL ~ Down
                    2026-03-02 10:00:00 DPANIC Down                                  ~ FATAL ~ Down
                    2026-03-02 10:00:00 ALERTING is off                              ~ NONE  ~ ALERTING is off
                    2026/03/02 10:00:00 [error] 12#34: *5 open() failed              ~ ERROR ~ 12#34: *5 open() failed
                    2026/03/02 10:00:00.123456 Created                               ~ NONE  ~ Created
                    2026-03-02 10:00:00 error opening file                           ~ NONE  ~ error opening file
                    2026-03-02 10:00:00 [error-handler] started                      ~ NONE  ~ [error-handler] started
                    2026-03-02 10:00:00 [errors] none                                ~ NONE  ~ [errors] none
                    """)
    void readsCommonFormats(String line, Level level, String message) {
        LogEntry entry = parse(line).getFirst();
        assertEquals(LocalDateTime.of(2026, 3, 2, 10, 0), entry.time());
        assertEquals(level, entry.level());
        assertEquals(message, entry.message());
    }

    @Test
    void readsALowercaseLevelBetweenTabs() {
        LogEntry entry = parse("2026-03-02T10:00:00.000Z\terror\tshop/pay.go:42\tBad").getFirst();
        assertEquals(Level.ERROR, entry.level());
        assertEquals("shop/pay.go:42\tBad", entry.message());
    }

    @ParameterizedTest
    @CsvSource({
        "2026-03-02T10:00:00Z x, Z",
        "2026-03-02T10:00:00+01:00 x, +01:00",
        "2026-03-02 10:00:00.5 -0500 x, -0500",
        "2026-03-02 10:00:00 x, ''"
    })
    void readsTheOffset(String line, String offset) {
        assertEquals(offset, parse(line).getFirst().offset());
    }

    @Test
    void ignoresColours() {
        LogEntry entry = parse("2026-03-02 10:00:00 \u001B[1;31mERROR\u001B[0m Bad").getFirst();
        assertEquals(Level.ERROR, entry.level());
        assertEquals("Bad", entry.message());
    }

    @Test
    void keepsTheFirstExceptionOfAStackTrace() {
        List<LogEntry> entries =
                parse(
                        "2026-03-02 10:00:00 ERROR Failed",
                        "java.lang.IllegalStateException: no stock",
                        "\tat shop.Orders.create(Orders.java:18)",
                        "Caused by: java.io.IOException: closed",
                        "java.lang.RuntimeException",
                        "2026-03-02 10:00:01 INFO Next");
        assertEquals(2, entries.size());
        assertEquals("java.lang.IllegalStateException", entries.get(0).exception());
        assertEquals("", entries.get(1).exception());
    }

    @Test
    void findsTheExceptionBelowAPythonTraceback() {
        LogEntry entry =
                parse(
                                "2026-03-02 10:00:00 ERROR Failed",
                                "Traceback (most recent call last):",
                                "  File \"shop.py\", line 3, in <module>",
                                "ValueError: no stock")
                        .getFirst();
        assertEquals("ValueError", entry.exception());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-13-02 10:00:00 ERROR x", "2026/13/02 10:00:00 ERROR x", "2026/03-02 10:00:00 ERROR x", "2026-03-02 25:00:00 ERROR x", "10:00 x"})
    void linesWithoutAValidTimeAreNotEntries(String line) {
        assertEquals(List.of(), parse(line));
    }

    @Test
    void countsLinesBeforeTheFirstEntry() {
        LogParser parser = new LogParser(entry -> {});
        for (String line : List.of("banner", "", "2026-03-02 10:00:00 INFO x", "more")) {
            parser.accept(line);
        }
        assertEquals(1, parser.skippedLines());
    }
}
