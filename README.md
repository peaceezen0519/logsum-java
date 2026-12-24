# logsum

[![Tests](https://github.com/peaceezen0519/logsum-java/actions/workflows/ci.yml/badge.svg)](https://github.com/peaceezen0519/logsum-java/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/peaceezen0519/logsum-java)](https://github.com/peaceezen0519/logsum-java/releases/latest)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-blue)](LICENSE)

Summarises log files: how many entries there are at each level, when the errors
happened, and which messages keep coming back.

Messages that differ only in numbers or ids are counted together, so
`Payment for order 1002 failed` and `Payment for order 1003 failed` are one line with
a count of 2. They stay apart if they were logged with different exceptions.

```
$ java -jar target/logsum.jar example/app.log
9 entries from 2026-03-02 09:58:12 to 2026-03-02 11:41:26

Level                Count
ERROR                    4
WARN                     2
INFO                     3

Hour               Entries  Warnings    Errors
2026-03-02 09:00         2         0         0
2026-03-02 10:00         4         2         2
2026-03-02 11:00         3         0         2

Most frequent messages at WARN or above (3 of 3)

     3 x ERROR  shop.Payments - Payment for order <n> failed
         java.net.SocketTimeoutException
         from 2026-03-02 10:04:17 to 2026-03-02 11:41:26

     2 x WARN  shop.Payments - Payment took <n> ms
         from 2026-03-02 10:03:05 to 2026-03-02 10:09:33

     1 x ERROR  shop.Payments - Payment for order <n> failed
         java.lang.IllegalStateException
         at 2026-03-02 11:15:08
```

## Download

Get [logsum.jar](https://github.com/peaceezen0519/logsum-java/releases/latest/download/logsum.jar) from the latest release. It
needs Java 21 or later, and nothing else:

```
java -jar logsum.jar app.log
```

## Build it yourself

Needs a JDK, version 21 or later. Maven is downloaded by the wrapper.

```
./mvnw package
```

This runs the tests and makes `target/logsum.jar`, which runs on its own.

## Use

```
java -jar target/logsum.jar app.log app.log.1.gz
java -jar target/logsum.jar --since 2026-03-02T10:00 --by minute app.log
kubectl logs my-pod | java -jar target/logsum.jar --min-level error --top 3
```

| Option | Effect |
|---|---|
| `--by PERIOD` | Count entries per `minute`, `hour` or `day` (default `hour`) |
| `--top N` | How many frequent messages to show (default 10) |
| `--min-level LEVEL` | Lowest level of the messages to show (default `warn`) |
| `--since TIME` | Leave out entries before this time |
| `--until TIME` | Leave out entries at or after this time |
| `--match REGEX` | Leave out entries unless this is found in the message or the exception type |
| `--json` | Print the summary as JSON |
| `--fail-on LEVEL` | Exit with code 3 if the summary has entries at this level or above |

`--match` takes a [Java regular expression](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/regex/Pattern.html).
Start it with `(?i)` to ignore case, as in `--match '(?i)timeout'`.

`--json` is for scripts. It has the same content as the text, except that long messages
are not shortened. For example, this lists the errors that occurred more than 100 times:

```
java -jar target/logsum.jar --json --min-level error --top 1000 app.log |
  jq -r '.messages[] | select(.count > 100) | .message'
```

| Exit code | Meaning |
|---|---|
| 0 | The summary was printed |
| 1 | A file could not be read, there were no log entries, or the summary could not be printed |
| 2 | Wrong usage |
| 3 | The summary was printed, and has entries at the `--fail-on` level or above |

## Log formats

An entry starts with a date and time, such as `2026-03-02 10:04:17,250`,
`2026-03-02T10:04:17.250Z` or `2026/03/02 10:04:17`, and the level comes before the
message. That covers Spring Boot's default format, nginx error logs, Go's standard logger,
and common layouts for Logback, Log4j and Python's `logging`. A level
in lowercase must be in brackets, as in `[error]`, or followed by a colon or a tab. Lines
that don't start with a time, such as a stack trace, belong to the entry above.

A line can also be an entry written as JSON:

```
{"@timestamp":"2026-03-02T10:04:17.250Z","log":{"level":"ERROR"},"message":"Payment failed"}
```

It needs a time, and a level or a message. logsum knows the names that these use for them:
Spring Boot's `ecs` and `logstash` formats, logrus, zap, pino, Go's `slog`, structlog,
python-json-logger and Google Cloud. Times given as a number, in seconds or smaller units
since 1970, are shown in UTC.

`NOTICE` counts as `INFO`. `CRITICAL`, `ALERT`, `EMERGENCY` and `panic` count as `FATAL`.

## Limits

- Entries need a date. Layouts with only a time of day, such as `10:04:17.250`, are not
  read.
- Times are compared as written. If the logs mix UTC offsets, logsum warns about it.
- Periods without entries are not listed.
- All numbers are treated as varying, so `status 404` and `status 500` count as the same
  message.
- A JSON entry must be on one line. Spring Boot's `gelf` format is not supported.

## How it works

Entries are counted as they are read and then dropped, so memory use depends on the
number of different messages and not on the size of the log.

- `LogParser` turns lines into entries, with `JsonLine` and `JsonObject` for JSON.
- `MessagePattern` replaces the parts of a message that vary.
- `Summary` counts, and `Report` or `JsonReport` prints the result.
- `Logsum` handles options, files and exit codes.

## Licence

MIT. See [LICENSE](LICENSE).
