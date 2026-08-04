package io.github.peaceezen0519.logsum;

import java.time.LocalDateTime;

/**
 * One log entry, which may have taken up several lines.
 *
 * @param time the time as written in the log
 * @param offset the UTC offset as written, or an empty string
 * @param exception the type of the exception logged with the entry, or an empty string
 */
record LogEntry(LocalDateTime time, String offset, Level level, String message, String exception) {}
