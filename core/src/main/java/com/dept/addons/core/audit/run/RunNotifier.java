package com.dept.addons.core.audit.run;

import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;

/** Tells people that a run is finished. */
public interface RunNotifier {

    /** Returns the ids of what was sent. */
    List<String> runFinished(ResourceResolver resolver, AuditRun run) throws NotificationException;

    /** Removes what was sent earlier, when its run is deleted. */
    default void withdraw(ResourceResolver resolver, List<String> ids) {
    }

    /** The message could not be sent. It never changes the outcome of the run. */
    final class NotificationException extends Exception {
        private static final long serialVersionUID = 1L;

        public NotificationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
