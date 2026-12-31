package io.github.peaceezen0519.logsum;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the lines of one log into entries. A line that starts with a date and time begins an
 * entry, and the lines after it, such as a stack trace, belong to it. A line can also be an entry
 * written as JSON.
 */
final class LogParser {
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    private static final Pattern COLOUR = Pattern.compile("\u001B\\[[0-9;]*m");

    /** A date and time. The groups are the date, the time to the second, and the UTC offset. */
    static final String TIME =
            "(\\d{4}(?:-\\d{2}-|/\\d{2}/)\\d{2})[T ](\\d{2}:\\d{2}:\\d{2})(?:[.,]\\d{1,9})?"
                    + " ?(Z|[+-]\\d{2}:?\\d{2})?";

    private static final Pattern START =
            Pattern.compile("\\[?" + TIME + "\\]?(?:\\s+(.*))?");

    /**
     * The level, after nothing but [bracketed] parts and "name - " parts. Looking further would
     * find levels inside messages, as in "Switched log level to DEBUG".
     */
    private static final Pattern LEVEL =
            Pattern.compile(
                    "(?:\\[[^\\]]*\\]\\s*|\\S+\\s+-\\s+|-\\s+){0,4}"
                            + "\\[?(TRACE|DEBUG|INFO|NOTICE|WARN|WARNING|ERROR|SEVERE|FATAL|CRITICAL|CRIT"
                            + "|ALERT|EMERGENCY|EMERG|PANIC|DPANIC)\\b"
                            + "\\]?[\\s:-]*(.*)");

    /**
     * A level in lowercase, which could also be an ordinary word, as in "error opening file". So it
     * must be in brackets, or followed by a colon or a tab.
     */
    private static final Pattern LOWERCASE_LEVEL =
            Pattern.compile(
                    "(?:\\[[^\\]]*\\]\\s*|\\S+\\s+-\\s+|-\\s+){0,4}?"
                            + "(?=\\[\\w+\\s*\\]|\\w+[:\\t])"
                            + "\\[?(trace|debug|info|notice|warn|warning|error|severe|fatal|critical|crit"
                            + "|alert|emergency|emerg|panic|dpanic)\\b"
                            + "\\s*\\]?[\\s:-]*(.*)");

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
        // At the start of a file, or later on if files were joined
        boolean marked = rawLine.startsWith(BYTE_ORDER_MARK);
        String line = withoutColour(marked ? rawLine.substring(1) : rawLine);
        LogEntry started = JsonLine.parse(line).orElseGet(() -> start(line));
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

    static String withoutColour(String text) {
        return COLOUR.matcher(text).replaceAll("");
    }

    /**
     * The time in a match of {@link #TIME}.
     *
     * @throws DateTimeException if there is no such time, for example in month 13
     */
    static LocalDateTime time(Matcher match) {
        return LocalDateTime.parse(match.group(1).replace('/', '-') + "T" + match.group(2));
    }

    /** The type of the exception that the line starts with, or an empty string. */
    static String exceptionIn(String line) {
        Matcher exception = EXCEPTION.matcher(line);
        return exception.matches() ? exception.group(1) : "";
    }

    private static LogEntry start(String line) {
        Matcher start = START.matcher(line);
        if (!start.matches()) {
            return null;
        }
        LocalDateTime time;
        try {
            time = time(start);
        } catch (DateTimeException e) {
            return null; // For example, month 13
        }
        String offset = start.group(3) == null ? "" : start.group(3);
        String rest = start.group(4) == null ? "" : start.group(4);

        Matcher level = LEVEL.matcher(rest);
        if (!level.matches() && !level.usePattern(LOWERCASE_LEVEL).matches()) {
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
        String exception = exceptionIn(line);
        if (!exception.isEmpty()) {
            current =
                    new LogEntry(
                            current.time(),
                            current.offset(),
                            current.level(),
                            current.message(),
                            exception);
        }
    }
}
