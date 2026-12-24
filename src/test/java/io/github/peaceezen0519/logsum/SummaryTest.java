package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SummaryTest {
    private static final LocalDateTime TEN = LocalDateTime.of(2026, 3, 2, 10, 0);

    private final Summary summary = new Summary(ChronoUnit.HOURS, Level.WARN);

    private void add(LocalDateTime time, Level level, String message, String exception) {
        summary.add(new LogEntry(time, "", level, message, exception));
    }

    @Test
    void countsLevelsAndPeriods() {
        add(TEN.plusMinutes(5), Level.INFO, "a", "");
        add(TEN.plusMinutes(59), Level.WARN, "b", "");
        add(TEN.plusHours(2), Level.ERROR, "c", "");
        add(TEN.plusHours(2), Level.FATAL, "d", "");

        assertEquals(4, summary.total());
        assertEquals(1, summary.count(Level.WARN));
        assertEquals(0, summary.count(Level.DEBUG));
        assertEquals(4, summary.countAtLeast(Level.TRACE));
        assertEquals(2, summary.countAtLeast(Level.ERROR));
        assertEquals(
                Map.of(
                        TEN, new Summary.Period(2, 1, 0),
                        TEN.plusHours(2), new Summary.Period(2, 0, 2)),
                summary.periods());
    }

    @Test
    void entriesMayBeOutOfOrder() {
        add(TEN.plusHours(1), Level.ERROR, "x", "");
        add(TEN, Level.ERROR, "x", "");
        add(TEN.plusMinutes(1), Level.ERROR, "x", "");

        assertEquals(TEN, summary.first());
        assertEquals(TEN.plusHours(1), summary.last());
        assertEquals(
                List.of(new Summary.Repeat(Level.ERROR, "x", "", 3, TEN, TEN.plusHours(1))),
                summary.top(10));
    }

    @Test
    void groupsMessagesThatDifferOnlyInNumbers() {
        add(TEN, Level.WARN, "took 5 ms", "");
        add(TEN, Level.WARN, "took 70 ms", "");
        assertEquals(1, summary.distinctMessages());
    }

    @Test
    void separatesLevelsAndExceptions() {
        add(TEN, Level.WARN, "failed", "");
        add(TEN, Level.ERROR, "failed", "");
        add(TEN, Level.ERROR, "failed", "IOException");
        assertEquals(3, summary.distinctMessages());
    }

    @Test
    void ordersByCountAndThenLevel() {
        add(TEN, Level.WARN, "rare warning", "");
        add(TEN, Level.ERROR, "rare error", "");
        add(TEN, Level.WARN, "frequent", "");
        add(TEN, Level.WARN, "frequent", "");
        add(TEN, Level.INFO, "below the minimum level", "");

        assertEquals(
                List.of("frequent", "rare error", "rare warning"),
                summary.top(10).stream().map(Summary.Repeat::pattern).toList());
        assertEquals(1, summary.top(1).size());
    }
}
