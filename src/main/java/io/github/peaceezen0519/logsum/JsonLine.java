package io.github.peaceezen0519.logsum;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Reads an entry that was logged as a JSON object on one line. */
final class JsonLine {
    // The names that common formats and libraries use: ECS, Logstash, logrus, zap, pino, slog,
    // structlog, python-json-logger and Google Cloud
    private static final String[] TIME = {"@timestamp", "timestamp", "time", "ts", "asctime"};
    private static final String[] LEVEL = {"level", "log.level", "severity", "levelname"};
    private static final String[] MESSAGE = {"message", "msg", "event"};
    private static final String[] EXCEPTION_TYPE = {"error.type", "exception.type"};
    private static final String[] STACK_TRACE = {
        "stack_trace", "error.stack_trace", "exception", "exc_info"
    };

    private static final Pattern TEXT_TIME = Pattern.compile(LogParser.TIME);

    /** Time since 1970, in units from seconds (from 2001 on) to nanoseconds. */
    private static final Pattern EPOCH_TIME = Pattern.compile("(\\d{10,19})(?:\\.\\d+)?");

    private record Time(LocalDateTime time, String offset) {}

    private JsonLine() {}

    /**
     * Returns empty if the line is not an entry. It needs a time, and also a level or a message,
     * because the lines of a text entry can be JSON as well.
     */
    static Optional<LogEntry> parse(String line) {
        if (!line.startsWith("{")) {
            return Optional.empty();
        }
        Map<String, String> values = JsonObject.parse(line).orElse(Map.of());
        Optional<String> level = first(values, LEVEL);
        Optional<String> message = first(values, MESSAGE);
        if (level.isEmpty() && message.isEmpty()) {
            return Optional.empty();
        }
        return first(values, TIME)
                .flatMap(JsonLine::time)
                .map(
                        time ->
                                new LogEntry(
                                        time.time(),
                                        time.offset(),
                                        level.map(JsonLine::level).orElse(Level.NONE),
                                        LogParser.withoutColour(message.orElse("")).strip(),
                                        exception(values)));
    }

    private static Optional<String> first(Map<String, String> values, String[] keys) {
        return Stream.of(keys).map(values::get).filter(Objects::nonNull).findFirst();
    }

    private static Optional<Time> time(String text) {
        try {
            Matcher written = TEXT_TIME.matcher(text);
            if (written.matches()) {
                return Optional.of(
                        new Time(
                                LocalDateTime.parse(written.group(1) + "T" + written.group(2)),
                                Objects.requireNonNullElse(written.group(3), "")));
            }
            Matcher epoch = EPOCH_TIME.matcher(text);
            if (epoch.matches()) {
                // Until the year 2286, seconds have 10 digits, milliseconds 13, and so on
                String seconds = epoch.group(1).substring(0, 10);
                if ((epoch.group(1).length() - 10) % 3 == 0) {
                    return Optional.of(
                            new Time(
                                    LocalDateTime.ofEpochSecond(
                                            Long.parseLong(seconds), 0, ZoneOffset.UTC),
                                    "Z"));
                }
            }
        } catch (DateTimeException e) {
            // For example, month 13
        }
        return Optional.empty();
    }

    private static Level level(String name) {
        return switch (name) {
            // The numbers that pino uses
            case "10" -> Level.TRACE;
            case "20" -> Level.DEBUG;
            case "30" -> Level.INFO;
            case "40" -> Level.WARN;
            case "50" -> Level.ERROR;
            case "60" -> Level.FATAL;
            default -> Level.named(name).orElse(Level.NONE);
        };
    }

    private static String exception(Map<String, String> values) {
        return first(values, EXCEPTION_TYPE)
                .orElseGet(
                        () ->
                                first(values, STACK_TRACE).stream()
                                        .flatMap(String::lines)
                                        .map(LogParser::exceptionIn)
                                        .filter(type -> !type.isEmpty())
                                        .findFirst()
                                        .orElse(""));
    }
}
