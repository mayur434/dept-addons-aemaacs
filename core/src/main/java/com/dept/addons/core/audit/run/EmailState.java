package com.dept.addons.core.audit.run;

/** What happened to the email of a run's summary. A run that was not to be emailed has none of these. */
public enum EmailState {

    /** The email workflow was asked to send it. */
    REQUESTED,
    /** One process step took the request and is sending; it is never sent a second time. */
    SENDING,
    SENT,
    FAILED
}
