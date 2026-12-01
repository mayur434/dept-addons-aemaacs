package com.dept.addons.core.audit.mail;

import com.dept.addons.core.audit.settings.EmailAddresses;

/**
 * Describes an error for the log without any address. A mail server's answer often repeats the addresses it was given, so
 * the exception itself is never handed to the logger.
 */
final class Failures {

    private static final int MAX_CAUSES = 6;
    private static final int MAX_MESSAGE = 300;

    private Failures() {
    }

    static String describe(Throwable error) {
        StringBuilder out = new StringBuilder();
        Throwable cause = error;
        for (int i = 0; cause != null && i < MAX_CAUSES; i++, cause = cause.getCause()) {
            if (i > 0) {
                out.append("; caused by ");
            }
            out.append(cause.getClass().getName());
            String message = cause.getMessage();
            if (message != null) {
                String safe = EmailAddresses.mask(message.replaceAll("[\\p{Cntrl}]+", " "));
                out.append(": ").append(safe.length() > MAX_MESSAGE ? safe.substring(0, MAX_MESSAGE) : safe);
            }
        }
        return out.toString();
    }
}
