package io.github.peaceezen0519.logsum;

import java.util.Locale;
import java.util.Optional;

/** How serious an entry is, from least to most. */
enum Level {
    /** The entry names no level. */
    NONE,
    TRACE,
    DEBUG,
    INFO,
    WARN,
    ERROR,
    FATAL;

    /** Finds a level by the names that common logging libraries use, in any case. */
    static Optional<Level> named(String name) {
        return switch (name.toUpperCase(Locale.ROOT)) {
            case "TRACE" -> Optional.of(TRACE);
            case "DEBUG" -> Optional.of(DEBUG);
            case "INFO", "NOTICE" -> Optional.of(INFO);
            case "WARN", "WARNING" -> Optional.of(WARN);
            case "ERROR", "SEVERE" -> Optional.of(ERROR);
            case "FATAL", "CRITICAL", "CRIT", "ALERT", "EMERGENCY", "EMERG", "PANIC", "DPANIC" ->
                    Optional.of(FATAL);
            default -> Optional.empty();
        };
    }

    boolean isAtLeast(Level other) {
        return compareTo(other) >= 0;
    }
}
