package io.github.peaceezen0519.logsum;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Writes a summary as text. */
final class Report {
    private static final int MAX_MESSAGE_LENGTH = 100;
    private static final DateTimeFormatter TIME = formatter("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MINUTE = formatter("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DAY = formatter("yyyy-MM-dd");

    private final StringBuilder text = new StringBuilder();

    private Report() {}

    static String of(Summary summary, int top) {
        Report report = new Report();
        report.overview(summary);
        report.levels(summary);
        report.periods(summary);
        report.repeats(summary, top);
        return report.text.toString();
    }

    private void overview(Summary summary) {
        line(
                "%d %s from %s to %s",
                summary.total(),
                summary.total() == 1 ? "entry" : "entries",
                TIME.format(summary.first()),
                TIME.format(summary.last()));
    }

    private void levels(Summary summary) {
        line("");
        line("%-16s  %8s", "Level", "Count");
        for (Level level : List.of(Level.values()).reversed()) {
            long count = summary.count(level);
            if (count > 0) {
                line("%-16s  %8d", level == Level.NONE ? "(none)" : level, count);
            }
        }
    }

    private void periods(Summary summary) {
        String heading =
                switch (summary.unit()) {
                    case MINUTES -> "Minute";
                    case HOURS -> "Hour";
                    default -> "Day";
                };
        DateTimeFormatter format = heading.equals("Day") ? DAY : MINUTE;
        line("");
        line("%-16s  %8s  %8s  %8s", heading, "Entries", "Warnings", "Errors");
        summary.periods()
                .forEach(
                        (start, period) ->
                                line(
                                        "%-16s  %8d  %8d  %8d",
                                        format.format(start),
                                        period.total(),
                                        period.warnings(),
                                        period.errors()));
    }

    private void repeats(Summary summary, int top) {
        List<Summary.Repeat> repeats = summary.top(top);
        line("");
        if (repeats.isEmpty()) {
            line("No messages at %s or above", summary.minLevel());
            return;
        }
        line(
                "Most frequent messages at %s or above (%d of %d)",
                summary.minLevel(), repeats.size(), summary.distinctMessages());
        for (Summary.Repeat repeat : repeats) {
            line("");
            line("%6d x %s  %s", repeat.count(), repeat.level(), printable(repeat.pattern()));
            if (!repeat.exception().isEmpty()) {
                line("         %s", repeat.exception());
            }
            if (repeat.count() == 1) {
                line("         at %s", TIME.format(repeat.first()));
            } else {
                line(
                        "         from %s to %s",
                        TIME.format(repeat.first()), TIME.format(repeat.last()));
            }
        }
    }

    /** Shortens long messages, and removes control characters that could upset the terminal. */
    private static String printable(String message) {
        if (message.isEmpty()) {
            return "(no message)";
        }
        String clean = message.replaceAll("\\p{Cc}", " ");
        if (clean.codePointCount(0, clean.length()) <= MAX_MESSAGE_LENGTH) {
            return clean;
        }
        return clean.substring(0, clean.offsetByCodePoints(0, MAX_MESSAGE_LENGTH)) + "...";
    }

    private void line(String format, Object... args) {
        text.append(String.format(Locale.ROOT, format, args)).append('\n');
    }

    private static DateTimeFormatter formatter(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ROOT);
    }
}
