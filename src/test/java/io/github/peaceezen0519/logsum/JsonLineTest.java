package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class JsonLineTest {
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 3, 2, 10, 4, 17);

    private static void assertReads(LogEntry expected, String line) {
        assertEquals(Optional.of(expected), JsonLine.parse(line));
    }

    @Test
    void springBootEcs() {
        assertReads(
                new LogEntry(TIME, "Z", Level.ERROR, "Payment failed", "java.io.IOException"),
                """
                {"@timestamp":"2026-03-02T10:04:17.250123Z","log":{"level":"ERROR","logger":"shop.Pay"},\
                "process":{"pid":1,"thread":{"name":"main"}},"message":"Payment failed",\
                "error":{"type":"java.io.IOException","message":"x","stack_trace":"..."},\
                "ecs":{"version":"8.11"}}""");
    }

    @Test
    void springBootLogstash() {
        assertReads(
                new LogEntry(TIME, "+01:00", Level.WARN, "Slow", "java.io.IOException"),
                """
                {"@timestamp":"2026-03-02T10:04:17.25+01:00","@version":"1","message":"Slow",\
                "logger_name":"shop.Pay","level":"WARN","level_value":30000,"tags":["a"],\
                "stack_trace":"java.io.IOException: x\\n\\tat shop.Pay.pay(Pay.java:1)\\n"}""");
    }

    @Test
    void python() {
        assertReads(
                new LogEntry(TIME, "", Level.FATAL, "Broken", "ValueError"),
                """
                {"asctime": "2026-03-02 10:04:17,250", "levelname": "CRITICAL", "message": "Broken",\
                 "exc_info": "Traceback (most recent call last):\\n  File \\"a.py\\"\\nValueError: x"}""");
    }

    @Test
    void pino() {
        assertReads(
                new LogEntry(TIME, "Z", Level.ERROR, "hello", ""),
                "{\"level\":50,\"time\":1772445857250,\"pid\":1,\"msg\":\"hello\"}");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1772445857", "1772445857.25", "1772445857250", "1772445857250123",
                "1772445857250123456", "\"1772445857\""
            })
    void epochTimes(String time) {
        assertReads(new LogEntry(TIME, "Z", Level.NONE, "x", ""), "{\"ts\":" + time + ",\"msg\":\"x\"}");
    }

    @ParameterizedTest
    @CsvSource({
        "warning, WARN",
        "Error, ERROR",
        "NOTICE, INFO",
        "CRITICAL, FATAL",
        "ALERT, FATAL",
        "EMERGENCY, FATAL",
        "panic, FATAL",
        "dpanic, FATAL",
        "10, TRACE",
        "60, FATAL",
        "35, NONE",
        "loud, NONE"
    })
    void levels(String name, Level level) {
        assertReads(
                new LogEntry(TIME, "", level, "", ""),
                "{\"time\":\"2026-03-02T10:04:17\",\"level\":\"" + name + "\"}");
    }

    @Test
    void datesWithSlashes() {
        assertReads(
                new LogEntry(TIME, "", Level.NONE, "x", ""),
                "{\"time\":\"2026/03/02 10:04:17\",\"msg\":\"x\"}");
    }

    @Test
    void removesColour() {
        assertReads(
                new LogEntry(TIME, "", Level.NONE, "red", ""),
                "{\"time\":\"2026-03-02 10:04:17\",\"msg\":\"\\u001b[31mred\\u001b[0m \"}");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "2026-03-02 10:04:17 INFO x",
                "{\"level\":\"INFO\",\"msg\":\"no time\"}",
                "{\"time\":\"2026-03-02T10:04:17\",\"order\":1}",
                "{\"time\":\"2026-13-02T10:04:17\",\"msg\":\"x\"}",
                "{\"time\":\"10:04:17\",\"msg\":\"x\"}",
                "{\"time\":17724458572,\"msg\":\"x\"}",
                "{\"time\":\"2026-03-02T10:04:17\",\"msg\":\"cut o"
            })
    void notAnEntry(String line) {
        assertEquals(Optional.empty(), JsonLine.parse(line));
    }
}
