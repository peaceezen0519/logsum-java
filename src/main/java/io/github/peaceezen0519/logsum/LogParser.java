package io.github.peaceezen0519.logsum;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the lines of one log into entries. A line that starts with a date and time begins an
 * entry, and the lines after it, such as a stack trace, belong to it.
 */
final class LogParser {
    private static final Pattern COLOUR = Pattern.compile("\u001B\\[[0-9;]*m");

    private static final Pattern START =
            Pattern.compile(
                    "\\[?(\\d{4}-\\d{2}-\\d{2})[T ](\\d{2}:\\d{2}:\\d{2})(?:[.,]\\d{1,9})?"
                            + " ?(Z|[+-]\\d{2}:?\\d{2})?\\]?(?:\\s+(.*))?");

    /**
     * The level, after nothing but [bracketed] parts and "name - " parts. Looking further would
     * find levels inside messages, as in "Switched log level to DEBUG".
     */
    private static final Pattern LEVEL =
            Pattern.compile(
                    "(?:\\[[^\\]]*\\]\\s*|\\S+\\s+-\\s+|-\\s+){0,4}"
                            + "\\[?(TRACE|DEBUG|INFO|WARN|WARNING|ERROR|SEVERE|FATAL|CRITICAL)\\b"
                            + "\\]?[\\s:-]*(.*)");

    /** Spring Boot puts the process id, thread and logger between the level and the message. */
    private static final Pattern SPRING_BOOT_DETAILS =
            Pattern.compile("\\d+ --- (?:\\[[^\\]]*\\]\\s*)+\\S+\\s*: ");

    /** An exception at the start of a line, as Java and Python print it. */
    private static final Pattern EXCEPTION =
            Pattern.compile("((?:[\\w$]++\\.)*+[\\w$]*(?:Exception|Error))(?::.*|\\s*)");

    private final Consumer<LogEntry> consumer;
    private LogEntry current;
    private long skippedLines;

    LogParser(Consumer<LogEntry> consumer) {
        this.consumer = consumer;
    }

    void accept(String rawLine) {
        String line = COLOUR.matcher(rawLine).replaceAll("");
        LogEntry started = start(line);
        if (started != null) {
            finish();
            current = started;
        } else if (current != null) {
            addException(line);
        } else if (!line.isBlank()) {
            skippedLines++;
        }
    }

    /** Passes on the last entry. An entry is held back until then, in case more lines follow. */
    void finish() {
        if (current != null) {
            consumer.accept(current);
            current = null;
        }
    }

    /** The number of lines that came before the first entry, and so belong to none. */
    long skippedLines() {
        return skippedLines;
    }

    private static LogEntry start(String line) {
        Matcher start = START.matcher(line);
        if (!start.matches()) {
            return null;
        }
        LocalDateTime time;
        try {
            time = LocalDateTime.parse(start.group(1) + "T" + start.group(2));
        } catch (DateTimeException e) {
            return null; // For example, month 13
        }
        String offset = start.group(3) == null ? "" : start.group(3);
        String rest = start.group(4) == null ? "" : start.group(4);

        Matcher level = LEVEL.matcher(rest);
        if (!level.matches()) {
            return new LogEntry(time, offset, Level.NONE, rest.strip(), "");
        }
        String message = SPRING_BOOT_DETAILS.matcher(level.group(2)).replaceFirst("");
        return new LogEntry(
                time, offset, Level.named(level.group(1)).orElseThrow(), message.strip(), "");
    }

    private void addException(String line) {
        // Only the first one counts. In Java the others are causes and suppressed exceptions
        if (!current.exception().isEmpty()) {
            return;
        }
        Matcher exception = EXCEPTION.matcher(line);
        if (exception.matches()) {
            current =
                    new LogEntry(
                            current.time(),
                            current.offset(),
                            current.level(),
                            current.message(),
                            exception.group(1));
        }
    }
}
