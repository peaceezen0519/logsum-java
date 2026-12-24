package io.github.peaceezen0519.logsum;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/** Counts entries as they are read, without keeping them in memory. */
final class Summary {
    /** A kind of message. The exception is part of it, because the same text can have two causes. */
    private record Kind(Level level, String pattern, String exception) {}

    /** How often a kind of message occurred, and when. */
    record Repeat(
            Level level,
            String pattern,
            String exception,
            long count,
            LocalDateTime first,
            LocalDateTime last) {}

    /** The entries in one period of time. */
    record Period(long total, long warnings, long errors) {
        private static final Period EMPTY = new Period(0, 0, 0);

        private Period plus(Level level) {
            return new Period(
                    total + 1,
                    warnings + (level == Level.WARN ? 1 : 0),
                    errors + (level.isAtLeast(Level.ERROR) ? 1 : 0));
        }
    }

    private final ChronoUnit unit;
    private final Level minLevel;

    private final Map<Level, Long> levels = new EnumMap<>(Level.class);
    private final SortedMap<LocalDateTime, Period> periods = new TreeMap<>();
    private final Map<Kind, Repeat> repeats = new HashMap<>();
    private long total;
    private LocalDateTime first;
    private LocalDateTime last;

    /**
     * @param unit the length of the periods to count entries in
     * @param minLevel the lowest level at which to collect messages
     */
    Summary(ChronoUnit unit, Level minLevel) {
        this.unit = unit;
        this.minLevel = minLevel;
    }

    void add(LogEntry entry) {
        LocalDateTime time = entry.time();
        Level level = entry.level();
        total++;
        // Entries can be out of order, for example when there are several files
        first = earlier(first, time);
        last = later(last, time);
        levels.merge(level, 1L, Long::sum);
        periods.merge(
                time.truncatedTo(unit), Period.EMPTY.plus(level), (old, one) -> old.plus(level));
        if (level.isAtLeast(minLevel)) {
            String pattern = MessagePattern.of(entry.message());
            repeats.compute(
                    new Kind(level, pattern, entry.exception()),
                    (kind, old) ->
                            new Repeat(
                                    level,
                                    pattern,
                                    entry.exception(),
                                    old == null ? 1 : old.count() + 1,
                                    old == null ? time : earlier(old.first(), time),
                                    old == null ? time : later(old.last(), time)));
        }
    }

    private static LocalDateTime earlier(LocalDateTime a, LocalDateTime b) {
        return a == null || b.isBefore(a) ? b : a;
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
        return a == null || b.isAfter(a) ? b : a;
    }

    long total() {
        return total;
    }

    /** The time of the earliest entry, or null if there are none. */
    LocalDateTime first() {
        return first;
    }

    /** The time of the latest entry, or null if there are none. */
    LocalDateTime last() {
        return last;
    }

    long count(Level level) {
        return levels.getOrDefault(level, 0L);
    }

    long countAtLeast(Level minimum) {
        return levels.entrySet().stream()
                .filter(e -> e.getKey().isAtLeast(minimum))
                .mapToLong(Map.Entry::getValue)
                .sum();
    }

    /** The periods that have entries, by the time they start. */
    SortedMap<LocalDateTime, Period> periods() {
        return Collections.unmodifiableSortedMap(periods);
    }

    /** The most frequent messages. If two are equally frequent, the more serious comes first. */
    List<Repeat> top(int limit) {
        return repeats.values().stream()
                .sorted(
                        Comparator.comparingLong(Repeat::count)
                                .thenComparing(Repeat::level)
                                .reversed()
                                .thenComparing(Repeat::first)
                                .thenComparing(Repeat::pattern)
                                .thenComparing(Repeat::exception))
                .limit(limit)
                .toList();
    }

    int distinctMessages() {
        return repeats.size();
    }

    ChronoUnit unit() {
        return unit;
    }

    Level minLevel() {
        return minLevel;
    }
}
