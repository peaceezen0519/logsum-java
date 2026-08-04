package io.github.peaceezen0519.logsum;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MessagePatternTest {
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            textBlock =
                    """
                    Order 1002 failed                         | Order <n> failed
                    took 5021ms, limit 1.5s                   | took <n>ms, limit <n>s
                    connect to 10.0.0.7:8080 refused          | connect to <n> refused
                    user 3f2504e0-4f89-11d3-9a0c-0305e82c3301 | user <id>
                    commit 7F3a9c21bd at 0x1f                 | commit <id> at <id>
                    token 12345678 expired                    | token <n> expired
                    node7 facade defaced_1 utf8               | node7 facade defaced_1 utf8
                    nothing varies                            | nothing varies
                    """)
    void replacesWhatVaries(String message, String pattern) {
        assertEquals(pattern, MessagePattern.of(message));
    }
}
