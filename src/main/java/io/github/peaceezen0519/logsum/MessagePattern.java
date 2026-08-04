package io.github.peaceezen0519.logsum;

import java.util.regex.Pattern;

/** Replaces the parts of a message that vary, so that repeats of it can be counted together. */
final class MessagePattern {
    /** UUIDs, and hexadecimal ids of 8 or more characters with both digits and letters. */
    private static final Pattern ID =
            Pattern.compile(
                    "\\b(?:[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}|0x[0-9a-f]+"
                            + "|(?=[a-f]*[0-9])(?=[0-9]*[a-f])[0-9a-f]{8,})\\b",
                    Pattern.CASE_INSENSITIVE);

    /** Numbers, including IP addresses and times, but not digits in a name such as "node7". */
    private static final Pattern NUMBER =
            Pattern.compile("(?<![A-Za-z0-9_])\\d+(?:[.,:]\\d+)*");

    private MessagePattern() {}

    static String of(String message) {
        String withoutIds = ID.matcher(message).replaceAll("<id>");
        return NUMBER.matcher(withoutIds).replaceAll("<n>");
    }
}
