package io.github.peaceezen0519.logsum;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Writes a summary as JSON. Unlike in {@link Report}, messages are complete. */
final class JsonReport {
    private JsonReport() {}

    static String of(Summary summary, int top) {
        String levels =
                List.of(Level.values()).reversed().stream()
                        .filter(level -> summary.count(level) > 0)
                        .map(level -> string(level.name()) + ": " + summary.count(level))
                        .collect(Collectors.joining(", ", "{", "}"));
        return """
                {
                  "entries": %d,
                  "from": %s,
                  "to": %s,
                  "levels": %s,
                  "periodUnit": %s,
                  "periods": %s,
                  "minLevel": %s,
                  "distinctMessages": %d,
                  "messages": %s
                }
                """
                .formatted(
                        summary.total(),
                        time(summary.first()),
                        time(summary.last()),
                        levels,
                        string(unit(summary)),
                        array(
                                summary.periods().entrySet().stream()
                                        .map(e -> period(e.getKey(), e.getValue()))),
                        string(summary.minLevel().name()),
                        summary.distinctMessages(),
                        array(summary.top(top).stream().map(JsonReport::message)));
    }

    private static String unit(Summary summary) {
        return switch (summary.unit()) {
            case MINUTES -> "minute";
            case HOURS -> "hour";
            default -> "day";
        };
    }

    private static String period(LocalDateTime start, Summary.Period period) {
        return "{\"start\": %s, \"entries\": %d, \"warnings\": %d, \"errors\": %d}"
                .formatted(time(start), period.total(), period.warnings(), period.errors());
    }

    private static String message(Summary.Repeat repeat) {
        return ("{\"count\": %d, \"level\": %s, \"message\": %s, \"exception\": %s,"
                        + " \"from\": %s, \"to\": %s}")
                .formatted(
                        repeat.count(),
                        string(repeat.level().name()),
                        string(repeat.pattern()),
                        repeat.exception().isEmpty() ? "null" : string(repeat.exception()),
                        time(repeat.first()),
                        time(repeat.last()));
    }

    /** Puts each item on a line of its own. */
    private static String array(Stream<String> items) {
        List<String> list = items.toList();
        return list.isEmpty() ? "[]" : "[\n    " + String.join(",\n    ", list) + "\n  ]";
    }

    private static String time(LocalDateTime time) {
        return time == null ? "null" : string(DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(time));
    }

    private static String string(String text) {
        StringBuilder json = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                json.append('\\').append(c);
            } else if (Character.isISOControl(c)) {
                // JSON allows some of these as they are, but they could upset the terminal
                json.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            } else {
                json.append(c);
            }
        }
        return json.append('"').toString();
    }
}
