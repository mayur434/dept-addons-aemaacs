package com.dept.addons.core.inventory.cron;

/** The cron expression is not valid; the message is written for the person editing it. */
public final class CronParseException extends Exception {

    private static final long serialVersionUID = 1L;

    public CronParseException(String message) {
        super(message);
    }
}
