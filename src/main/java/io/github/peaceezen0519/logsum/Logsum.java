package io.github.peaceezen0519.logsum;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import picocli.CommandLine.TypeConversionException;

/** The command line. */
@Command(
        name = "logsum",
        version = "logsum 0.2.0",
        mixinStandardHelpOptions = true,
        sortOptions = false,
        description = "Summarises log files by level, time and repeated message.",
        exitCodeListHeading = "%nExit codes:%n",
        exitCodeList = {
            "0:the summary was printed",
            "1:a file could not be read, there were no log entries, or the summary could not be"
                    + " printed",
            "2:wrong usage",
            "3:there were entries at the level given with --fail-on, or above"
        })
final class Logsum implements Callable<Integer> {
    private static final int OK = 0;
    private static final int FAILED = 1;
    private static final int LEVEL_REACHED = 3;

    /** The periods that {@code --by} accepts. */
    enum By {
        minute(ChronoUnit.MINUTES),
        hour(ChronoUnit.HOURS),
        day(ChronoUnit.DAYS);

        private final ChronoUnit unit;

        By(ChronoUnit unit) {
            this.unit = unit;
        }
    }

    @Parameters(
            paramLabel = "FILE",
            description =
                    "log files to read, which may be compressed (.gz)."
                            + " Reads standard input if there are none")
    private List<Path> files = List.of();

    @Option(
            names = "--by",
            paramLabel = "PERIOD",
            description = "count entries per ${COMPLETION-CANDIDATES} (default: ${DEFAULT-VALUE})")
    private By by = By.hour;

    @Option(
            names = "--top",
            paramLabel = "N",
            description = "how many frequent messages to show (default: ${DEFAULT-VALUE})")
    private int top = 10;

    @Option(
            names = "--min-level",
            paramLabel = "LEVEL",
            converter = LevelConverter.class,
            description = "lowest level of the messages to show (default: ${DEFAULT-VALUE})")
    private Level minLevel = Level.WARN;

    @Option(
            names = "--since",
            paramLabel = "TIME",
            converter = TimeConverter.class,
            description = "leave out entries before this time, such as 2026-01-31 or 2026-01-31T18:00")
    private LocalDateTime since;

    @Option(
            names = "--until",
            paramLabel = "TIME",
            converter = TimeConverter.class,
            description = "leave out entries at or after this time")
    private LocalDateTime until;

    @Option(
            names = "--match",
            paramLabel = "REGEX",
            description =
                    "leave out entries unless this regular expression is found in the message or in"
                            + " the type of the exception")
    private Pattern match;

    @Option(names = "--json", description = "print the summary as JSON")
    private boolean json;

    @Option(
            names = "--fail-on",
            paramLabel = "LEVEL",
            converter = LevelConverter.class,
            description =
                    "exit with code 3 if the summary has entries at this level or above, for use in"
                            + " scripts")
    private Level failOn;

    @Spec private CommandSpec spec;

    private final InputStream in;
    private final PrintStream out;
    private final PrintStream err;

    private long entriesRead;
    private final Set<String> offsets = new TreeSet<>();

    private Logsum(InputStream in, PrintStream out, PrintStream err) {
        this.in = in;
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        // System.out would use the encoding of the terminal
        PrintStream out = utf8(FileDescriptor.out);
        PrintStream err = utf8(FileDescriptor.err);
        int exitCode = run(args, System.in, out, err);
        out.flush();
        err.flush();
        System.exit(exitCode);
    }

    private static PrintStream utf8(FileDescriptor descriptor) {
        return new PrintStream(new FileOutputStream(descriptor), false, StandardCharsets.UTF_8);
    }

    static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
        int exitCode =
                new CommandLine(new Logsum(in, out, err))
                        .setOut(new PrintWriter(out, true))
                        .setErr(new PrintWriter(err, true))
                        .execute(args);
        // PrintStream does not throw exceptions, it only remembers that there was an error
        if (out.checkError()) {
            err.print("logsum: cannot write to standard output\n");
            return FAILED;
        }
        return exitCode;
    }

    @Override
    public Integer call() {
        if (top < 1) {
            throw new ParameterException(spec.commandLine(), "--top must be at least 1");
        }
        if (since != null && until != null && !since.isBefore(until)) {
            throw new ParameterException(spec.commandLine(), "--since must be before --until");
        }

        Summary summary = new Summary(by.unit, minLevel);
        if (files.isEmpty()) {
            try {
                read(in, "standard input", summary);
            } catch (IOException e) {
                return fail("cannot read standard input: " + e.getMessage());
            }
        }
        for (Path file : files) {
            try (InputStream stream = open(file)) {
                read(stream, file.toString(), summary);
            } catch (NoSuchFileException e) {
                return fail("cannot read " + file + ": no such file");
            } catch (AccessDeniedException e) {
                return fail("cannot read " + file + ": permission denied");
            } catch (IOException e) {
                return fail("cannot read " + file + ": " + e.getMessage());
            }
        }

        if (entriesRead == 0) {
            return fail(
                    "found no log entries. Each must start with a date and time, or be a JSON"
                            + " object that has one");
        }
        if (offsets.size() > 1) {
            warn(
                    "the logs mix UTC offsets (" + String.join(", ", offsets) + "),"
                            + " but times are compared as written");
        }
        if (json) {
            out.print(JsonReport.of(summary, top));
        } else if (summary.total() == 0) {
            out.print(match == null ? "No entries in this period\n" : "No matching entries\n");
        } else {
            out.print(Report.of(summary, top));
        }
        return failOn != null && summary.countAtLeast(failOn) > 0 ? LEVEL_REACHED : OK;
    }

    private static InputStream open(Path file) throws IOException {
        if (Files.isDirectory(file)) {
            throw new IOException("is a directory");
        }
        InputStream stream = Files.newInputStream(file);
        if (!file.toString().endsWith(".gz")) {
            return stream;
        }
        try {
            return new GZIPInputStream(stream);
        } catch (IOException e) {
            stream.close();
            throw e;
        }
    }

    private void read(InputStream stream, String name, Summary summary) throws IOException {
        // One parser per file, so that no entry runs on into the next file
        LogParser parser =
                new LogParser(
                        entry -> {
                            entriesRead++;
                            if (isInPeriod(entry.time()) && isMatch(entry)) {
                                offsets.add(normalized(entry.offset()));
                                summary.add(entry);
                            }
                        });
        // Unlike Files.newBufferedReader, this replaces bytes that are not UTF-8. Logs often have
        // a few, and they should not stop the rest from being read
        BufferedReader reader =
                new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            parser.accept(line);
        }
        parser.finish();
        if (parser.skippedLines() > 0) {
            warn(name + ": skipped " + parser.skippedLines() + " line(s) before the first entry");
        }
    }

    /** The same text for every way to write an offset, such as Z, +00:00 and +0000. */
    private static String normalized(String offset) {
        if (offset.isEmpty()) {
            return "none";
        }
        try {
            return ZoneOffset.of(offset).getId();
        } catch (DateTimeException e) {
            return offset; // For example, +99:00
        }
    }

    private boolean isInPeriod(LocalDateTime time) {
        return (since == null || !time.isBefore(since)) && (until == null || time.isBefore(until));
    }

    private boolean isMatch(LogEntry entry) {
        return match == null
                || match.matcher(entry.message()).find()
                || match.matcher(entry.exception()).find();
    }

    private void warn(String message) {
        err.print("logsum: warning: " + message + "\n");
    }

    private int fail(String message) {
        err.print("logsum: " + message + "\n");
        return FAILED;
    }

    static final class LevelConverter implements ITypeConverter<Level> {
        @Override
        public Level convert(String value) {
            return Level.named(value)
                    .orElseThrow(
                            () ->
                                    new TypeConversionException(
                                            "expected trace, debug, info, warn, error or fatal"
                                                    + " but was '" + value + "'"));
        }
    }

    static final class TimeConverter implements ITypeConverter<LocalDateTime> {
        @Override
        public LocalDateTime convert(String value) {
            try {
                return value.contains("T")
                        ? LocalDateTime.parse(value)
                        : LocalDate.parse(value).atStartOfDay();
            } catch (DateTimeException e) {
                throw new TypeConversionException(
                        "expected a time such as 2026-01-31 or 2026-01-31T18:00 but was '"
                                + value + "'");
            }
        }
    }
}
