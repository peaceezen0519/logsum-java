package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests the whole program, apart from starting it in a process of its own. */
class LogsumTest {
    private static final String LOG =
            "2026-03-02 10:00:00 INFO a\n2026-03-02 11:00:00 WARN b\n2026-03-03 10:00:00 ERROR c\n";

    private record Result(int exitCode, String out, String err) {}

    @TempDir Path dir;

    private static Result run(byte[] input, String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int exitCode =
                Logsum.run(
                        args,
                        new ByteArrayInputStream(input),
                        new PrintStream(out, true, StandardCharsets.UTF_8),
                        new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(
                exitCode,
                out.toString(StandardCharsets.UTF_8),
                err.toString(StandardCharsets.UTF_8));
    }

    private static Result run(String input, String... args) {
        return run(input.getBytes(StandardCharsets.UTF_8), args);
    }

    private String file(String name, String content) throws IOException {
        return Files.writeString(dir.resolve(name), content).toString();
    }

    @Test
    void readmeShowsTheRealOutput() throws IOException {
        Result result = run("", "example/app.log");
        assertEquals(0, result.exitCode());
        assertEquals("", result.err());
        assertTrue(Files.readString(Path.of("README.md")).contains(result.out()), result.out());
    }

    @Test
    void readsStandardInput() {
        Result result = run(LOG);
        assertEquals(0, result.exitCode());
        assertTrue(result.out().startsWith("3 entries from 2026-03-02 10:00:00 to 2026-03-03"));
    }

    @Test
    void readsSeveralFilesAndCompressedOnes() throws IOException {
        Path compressed = dir.resolve("old.log.gz");
        try (var stream = new GZIPOutputStream(Files.newOutputStream(compressed))) {
            stream.write(LOG.getBytes(StandardCharsets.UTF_8));
        }
        Result result = run("", file("new.log", LOG), compressed.toString());
        assertEquals(0, result.exitCode());
        assertTrue(result.out().startsWith("6 entries"));
    }

    @Test
    void anEntryDoesNotRunOnIntoTheNextFile() throws IOException {
        Result result =
                run("", file("a.log", LOG), file("b.log", "java.io.IOException: x\n" + LOG));
        assertFalse(result.out().contains("IOException"));
        assertTrue(result.err().contains("b.log: skipped 1 line(s)"));
    }

    @ParameterizedTest
    @CsvSource({
        "--since=2026-03-03, 1",
        "--since=2026-03-02T11:00, 2",
        "--until=2026-03-02T11:00, 1",
        "--until=2026-03-03, 2"
    })
    void limitsThePeriod(String option, int entries) {
        assertTrue(run(LOG, option).out().startsWith(entries + " entr"));
    }

    @Test
    void anEmptyPeriodIsNotAnError() {
        Result result = run(LOG, "--since", "2030-01-01");
        assertEquals(new Result(0, "No entries in this period\n", ""), result);
    }

    @ParameterizedTest
    @CsvSource({
        "timed out, 2", // Part of the message
        "^Payment \\d+, 1", // The message as logged, and not its pattern
        "TimeoutException$, 1", // The exception
        "(?i)PAYMENT|login, 3",
        "ERROR, 1" // Not the level
    })
    void matchesMessagesAndExceptions(String regex, int entries) {
        String log =
                """
                2026-03-02 10:00:00 ERROR Payment 17 timed out
                java.net.SocketTimeoutException: Read
                \tat shop.Payments.pay(Payments.java:10)
                2026-03-02 10:00:01 WARN Login timed out
                2026-03-02 10:00:02 INFO Payment done after ERROR
                """;
        Result result = run(log, "--match", regex);
        assertEquals(0, result.exitCode());
        assertTrue(result.out().startsWith(entries + " entr"), result.out());
    }

    @Test
    void matchAppliesTogetherWithThePeriod() {
        Result result = run(LOG, "--match", "a|c", "--since", "2026-03-03");
        assertTrue(result.out().startsWith("1 entry from 2026-03-03"), result.out());
    }

    @Test
    void noMatchIsNotAnError() {
        assertEquals(
                new Result(0, "No matching entries\n", ""), run(LOG, "--match", "nowhere"));
    }

    @Test
    void printsJson() {
        Result result = run(LOG, "--json", "--by", "day", "--min-level", "info");
        assertEquals(0, result.exitCode());
        assertEquals("", result.err());
        assertTrue(result.out().startsWith("{\n  \"entries\": 3,\n"), result.out());
        assertTrue(result.out().contains("\"periodUnit\": \"day\""), result.out());
        assertTrue(result.out().contains("\"minLevel\": \"INFO\""), result.out());
    }

    @Test
    void printsJsonEvenIfNothingMatches() {
        Result result = run(LOG, "--json", "--match", "nowhere");
        assertEquals(0, result.exitCode());
        assertTrue(result.out().startsWith("{\n  \"entries\": 0,\n"), result.out());
    }

    @ParameterizedTest
    @CsvSource({
        "--fail-on=error, 3",
        "--fail-on=warn, 3",
        "--fail-on=fatal, 0",
        "--fail-on=error --until=2026-03-03, 0", // The error is left out
        "--fail-on=error --match=a|b, 0",
        "--fail-on=error --match=nowhere, 0",
        "--fail-on=error --min-level=fatal, 3", // Only decides which messages are shown
        "--fail-on=error --json, 3"
    })
    void failOnSetsTheExitCode(String options, int exitCode) {
        Result result = run(LOG, options.split(" "));
        assertEquals(exitCode, result.exitCode());
        assertEquals("", result.err());
        assertFalse(result.out().isEmpty());
    }

    @Test
    void failOnCountsLevelsAboveError() {
        String entry = "{\"time\":\"2026-03-02T10:00:00Z\",\"severity\":\"EMERGENCY\",\"message\":\"x\"}\n";
        assertEquals(3, run(entry, "--fail-on", "error").exitCode());
    }

    @Test
    void readsJsonLogsMixedWithText() {
        Result result =
                run(
                        """
                        2026-03-02T10:00:00Z INFO starting
                        {"port": 80}
                        {"time":"2026-03-02T10:00:01Z","level":"ERROR","msg":"order 1 failed"}
                        java.io.IOException: x
                        {"time":"2026-03-02T10:00:02Z","level":"ERROR","msg":"order 2 failed"}
                        """);
        assertEquals(0, result.exitCode());
        assertEquals("", result.err());
        assertTrue(result.out().startsWith("3 entries from 2026-03-02 10:00:00 to"), result.out());
        assertTrue(result.out().contains("1 x ERROR  order <n> failed\n         java.io.IOException\n"));
    }

    @Test
    void countsByDay() {
        assertTrue(run(LOG, "--by", "day").out().contains("\n2026-03-02               2  "));
    }

    @Test
    void minimumLevel() {
        assertTrue(run(LOG).out().contains("at WARN or above (2 of 2)"));
        assertTrue(run(LOG, "--min-level", "info").out().contains("at INFO or above (3 of 3)"));
        assertTrue(run(LOG, "--min-level", "fatal").out().contains("No messages at FATAL or above"));
    }

    @Test
    void warnsAboutMixedOffsets() {
        Result result = run("2026-03-02T10:00:00Z INFO a\n2026-03-02T10:00:00+01:00 INFO b\n");
        assertEquals(0, result.exitCode());
        assertTrue(result.err().contains("mix UTC offsets (+01:00, Z)"));
    }

    @ParameterizedTest
    @CsvSource({"Z, +00:00", "Z, +0000", "+01:00, +0100", "-0530, -05:30"})
    void doesNotWarnAboutOneOffsetWrittenInTwoWays(String one, String other) {
        Result result =
                run("2026-03-02T10:00:00" + one + " INFO a\n2026-03-02T10:00:00" + other + " INFO b\n");
        assertEquals(0, result.exitCode());
        assertEquals("", result.err());
    }

    @Test
    void readsEntriesWithAnImpossibleOffset() {
        Result result = run("2026-03-02T10:00:00Z INFO a\n2026-03-02T10:00:00+99:00 INFO b\n");
        assertEquals(0, result.exitCode());
        assertTrue(result.err().contains("mix UTC offsets (+99:00, Z)"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "2026-03-02 10:00:00 ERROR x\n",
                "{\"time\":\"2026-03-02T10:00:00\",\"level\":\"ERROR\",\"msg\":\"x\"}\n"
            })
    void ignoresByteOrderMarks(String entry) {
        Result result = run(("\uFEFF" + entry).repeat(2), "--fail-on", "error");
        assertEquals(3, result.exitCode());
        assertEquals("", result.err());
        assertTrue(result.out().startsWith("2 entries"), result.out());
    }

    @Test
    void toleratesBytesThatAreNotUtf8() {
        Result result = run("2026-03-02 10:00:00 ERROR caf\u00e9\n".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(0, result.exitCode());
        assertTrue(result.out().contains("ERROR  caf\ufffd"));
    }

    @Test
    void cleansAndShortensMessages() {
        Result result = run("2026-03-02 10:00:00 ERROR a\u0007b\u001B]0;x " + "😀".repeat(200) + "\n");
        assertTrue(result.out().contains("ERROR  a b ]<n>;x"), result.out());
        assertTrue(result.out().contains("😀...\n"));
        assertFalse(result.out().contains("😀".repeat(101)));
    }

    @Test
    void reportsUnreadableFiles() throws IOException {
        String missing = dir.resolve("missing.log").toString();
        assertEquals(
                new Result(1, "", "logsum: cannot read " + missing + ": no such file\n"),
                run("", file("a.log", LOG), missing));
        assertEquals(
                new Result(1, "", "logsum: cannot read " + dir + ": is a directory\n"),
                run("", dir.toString()));
        assertEquals(1, run("", file("not-really.gz", LOG)).exitCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"--by=hour", "--json", "--fail-on=error", "--help"})
    void reportsAFailureToWriteTheSummary(String option) {
        var full =
                new OutputStream() {
                    @Override
                    public void write(int b) throws IOException {
                        throw new IOException("No space left on device");
                    }
                };
        var err = new ByteArrayOutputStream();
        int exitCode =
                Logsum.run(
                        new String[] {option},
                        new ByteArrayInputStream(LOG.getBytes(StandardCharsets.UTF_8)),
                        new PrintStream(full, false, StandardCharsets.UTF_8),
                        new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(1, exitCode);
        assertEquals(
                "logsum: cannot write to standard output\n", err.toString(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "no log\n"})
    void failsWithoutAnyEntries(String input) {
        Result result = run(input);
        assertEquals(1, result.exitCode());
        assertEquals("", result.out());
        assertTrue(result.err().contains("found no log entries"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "--nope",
                "--top=0",
                "--top=x",
                "--by=year",
                "--min-level=loud",
                "--fail-on=loud",
                "--match=(",
                "--since=yesterday",
                "--since=2026-02-30",
                "--since=2026-03-03 --until=2026-03-03"
            })
    void rejectsWrongUsage(String options) {
        Result result = run(LOG, options.split(" "));
        assertEquals(2, result.exitCode());
        assertEquals("", result.out());
        assertTrue(result.err().contains("Usage: logsum"));
    }
}
