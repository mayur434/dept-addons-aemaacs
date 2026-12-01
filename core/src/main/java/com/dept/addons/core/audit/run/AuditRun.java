package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.result.ReadVolume;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ValueMap;

/**
 * The record of one run, read from and written to its node. Changes are kept in the resolver until the caller commits.
 */
public final class AuditRun {

    static final String STATE = "state";
    static final String STAGE = "stage";
    static final String CREATED = "createdAt";
    static final String STARTED = "startedAt";
    static final String UPDATED = "updatedAt";
    static final String FINISHED = "finishedAt";
    static final String MESSAGE = "message";
    static final String NEXT_ALLOWED = "nextAllowedAt";
    static final String STOP_REQUESTED = "stopRequestedBy";
    static final String STAGES = "stageLog";
    static final String NOTIFIED = "notificationIds";
    /** Set, and saved, before the notification is sent: whoever finds it leaves the run alone. */
    static final String NOTIFY_CLAIM = "notificationClaim";
    static final String NOTIFY_PROBLEM = "notificationProblem";
    static final String SCHEDULED_FOR = "scheduledFor";
    static final String DELETE_BY = "deleteRequestedBy";
    static final String COUNTS = "counts";
    static final String VOLUME = "readVolume";
    static final String EMAIL_STATE = "emailState";
    static final String EMAIL_MESSAGE = "emailMessage";
    static final String EMAIL_RECIPIENTS = "emailRecipients";
    static final String EMAIL_AT = "emailAt";
    static final String SOURCE_RUNS = "sourceRunIds";
    static final String BASED_ON = "basedOnRunId";
    static final String BASED_ON_READ_AT = "basedOnReadAt";
    static final String ADDON_VERSION = "addonVersion";
    static final String REPEATING = "repeatingAudit";

    private final Resource resource;

    AuditRun(Resource resource) {
        this.resource = resource;
    }

    public String getId() {
        return resource.getName();
    }

    private ValueMap read() {
        return resource.getValueMap();
    }

    private ModifiableValueMap write() {
        ModifiableValueMap values = resource.adaptTo(ModifiableValueMap.class);
        if (values == null) {
            throw new IllegalStateException("The run record " + resource.getPath() + " cannot be written");
        }
        return values;
    }

    /** A record without a readable state counts as failed, so it can never run. */
    public RunState getState() {
        String state = read().get(STATE, String.class);
        for (RunState known : RunState.values()) {
            if (known.name().equals(state)) {
                return known;
            }
        }
        return RunState.FAILED;
    }

    /** The stage expected next; null once the run is finished. */
    public AuditStage getStage() {
        return AuditStage.fromId(read().get(STAGE, String.class));
    }

    /** The request, validated again: the record is repository content. */
    public AuditRequest getRequest(AuditLimits limits) {
        return AuditRequest.fromProperties(read(), limits);
    }

    public String getRequestedBy() {
        return read().get("audit.requestedBy", "");
    }

    /** The name of the repeating audit that made this run; null for a run a person started or scheduled. */
    public String getRepeating() {
        return read().get(REPEATING, String.class);
    }

    public Instant getCreatedAt() {
        return time(CREATED);
    }

    public Instant getStartedAt() {
        return time(STARTED);
    }

    public Instant getUpdatedAt() {
        return time(UPDATED);
    }

    public Instant getFinishedAt() {
        return time(FINISHED);
    }

    public Instant getNextAllowedAt() {
        return time(NEXT_ALLOWED);
    }

    /** When a scheduled run is due; null for a run that was started at once. */
    public Instant getScheduledFor() {
        return time(SCHEDULED_FOR);
    }

    /** Who asked to delete the run, or null. */
    public String getDeleteRequestedBy() {
        return read().get(DELETE_BY, String.class);
    }

    public String getMessage() {
        return read().get(MESSAGE, "");
    }

    /** The headline counts of the result, in the order they were recorded; empty until the run has analysed something. */
    public Map<String, Integer> getCounts() {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (String entry : read().get(COUNTS, new String[0])) {
            int at = entry.indexOf('=');
            if (at > 0 && entry.substring(at + 1).matches("\\d{1,9}")) {
                counts.put(entry.substring(0, at), Integer.valueOf(entry.substring(at + 1)));
            }
        }
        return counts;
    }

    void counts(Map<String, Integer> counts) {
        List<String> entries = new ArrayList<String>();
        for (Map.Entry<String, Integer> count : counts.entrySet()) {
            entries.add(count.getKey() + "=" + count.getValue());
        }
        write().put(COUNTS, entries.toArray(new String[0]));
    }

    /** How much the run read, as its result says; null while nothing was recorded. */
    public ReadVolume getVolume() {
        String stored = read().get(VOLUME, String.class);
        try {
            return stored == null ? null : new Gson().fromJson(stored, ReadVolume.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    void volume(ReadVolume volume) {
        write().put(VOLUME, new Gson().toJson(volume));
    }

    /** Who asked to stop the run, or null. */
    public String getStopRequestedBy() {
        return read().get(STOP_REQUESTED, String.class);
    }

    /** Completed steps as {@code stage@epochMillis}, in order. */
    public List<String> getStageLog() {
        return Arrays.asList(read().get(STAGES, new String[0]));
    }

    /** Ids of the Inbox tasks sent; null until the notification has been sent. */
    public List<String> getNotificationIds() {
        String[] ids = read().get(NOTIFIED, String[].class);
        return ids == null ? null : Arrays.asList(ids);
    }

    public String getNotificationProblem() {
        return read().get(NOTIFY_PROBLEM, String.class);
    }

    /** What happened to the email of the summary; null for a run that was not to be emailed. */
    public EmailState getEmailState() {
        String state = read().get(EMAIL_STATE, String.class);
        for (EmailState known : EmailState.values()) {
            if (known.name().equals(state)) {
                return known;
            }
        }
        return null;
    }

    /** The email outcome in words, such as "Emailed to 3 addresses."; "" without an email. */
    public String getEmailMessage() {
        return read().get(EMAIL_MESSAGE, "");
    }

    /** How many addresses the email was sent to. */
    public int getEmailRecipientCount() {
        return read().get(EMAIL_RECIPIENTS, 0);
    }

    /** When the email state last changed, or null. */
    public Instant getEmailAt() {
        return time(EMAIL_AT);
    }

    /** Kept runs whose results this run is built from; the clean-up keeps them while this run is unfinished. */
    public List<String> getSourceRunIds() {
        return Arrays.asList(read().get(SOURCE_RUNS, new String[0]));
    }

    /** The run whose kept results a derived run is made from; null for a run that reads the repository itself. */
    public String getBasedOnRunId() {
        return read().get(BASED_ON, String.class);
    }

    /** When the results a derived run is made from were read from the repository; null for another run. */
    public Instant getBasedOnReadAt() {
        return time(BASED_ON_READ_AT);
    }

    /** The version of the add-on that started reading for this run; null for a derived run and one that never started. */
    public String getAddonVersion() {
        return read().get(ADDON_VERSION, String.class);
    }

    /** The stages this run goes through: those of its request, or the short list of a derived run. */
    public List<AuditStage> getPlan(AuditRequest request) {
        return getBasedOnRunId() == null ? request.plan() : AuditFocus.derivedPlan();
    }

    void addonVersion(String version) {
        write().put(ADDON_VERSION, version);
    }

    void email(EmailState state, String message, int recipients, Instant now) {
        ModifiableValueMap values = write();
        values.put(EMAIL_STATE, state.name());
        values.put(EMAIL_MESSAGE, message);
        values.put(EMAIL_RECIPIENTS, Integer.valueOf(recipients));
        values.put(EMAIL_AT, Long.valueOf(now.toEpochMilli()));
    }

    void sourceRunIds(List<String> ids) {
        write().put(SOURCE_RUNS, ids.toArray(new String[0]));
    }

    private Instant time(String key) {
        Long millis = read().get(key, Long.class);
        return millis == null ? null : Instant.ofEpochMilli(millis.longValue());
    }

    void started(Instant now) {
        ModifiableValueMap values = write();
        values.put(STATE, RunState.RUNNING.name());
        if (!values.containsKey(STARTED)) {
            values.put(STARTED, Long.valueOf(now.toEpochMilli()));
        }
    }

    /** The given stage is done and {@code next} is expected. */
    void advance(AuditStage done, AuditStage next, Instant now) {
        ModifiableValueMap values = write();
        List<String> log = new ArrayList<String>(getStageLog());
        log.add(done.getId() + "@" + now.toEpochMilli());
        values.put(STAGES, log.toArray(new String[0]));
        values.put(STAGE, next.getId());
        values.put(UPDATED, Long.valueOf(now.toEpochMilli()));
    }

    void finish(RunState state, String message, Instant now) {
        ModifiableValueMap values = write();
        AuditStage last = getStage();
        if (state == RunState.SUCCEEDED && last != null) {
            List<String> log = new ArrayList<String>(getStageLog());
            log.add(last.getId() + "@" + now.toEpochMilli());
            values.put(STAGES, log.toArray(new String[0]));
        }
        values.put(STATE, state.name());
        values.put(MESSAGE, message);
        values.put(UPDATED, Long.valueOf(now.toEpochMilli()));
        values.put(FINISHED, Long.valueOf(now.toEpochMilli()));
        if (state == RunState.SUCCEEDED) {
            values.remove(STAGE);
        }
    }

    void nextAllowedAt(Instant when) {
        if (when != null) {
            write().put(NEXT_ALLOWED, Long.valueOf(when.toEpochMilli()));
        }
    }

    void stopRequestedBy(String user) {
        write().put(STOP_REQUESTED, user);
    }

    void deleteRequestedBy(String user) {
        write().put(DELETE_BY, user);
    }

    /** True while the notification is being sent, and for good once it was. */
    boolean isNotificationClaimed() {
        return read().containsKey(NOTIFY_CLAIM);
    }

    /** @param claim unique to this attempt, so that two attempts saved at the same moment conflict */
    void claimNotification(String claim) {
        write().put(NOTIFY_CLAIM, claim);
    }

    /** Nothing was sent, so a later call may try again. */
    void releaseNotification() {
        write().remove(NOTIFY_CLAIM);
    }

    void notified(List<String> taskIds) {
        write().put(NOTIFIED, taskIds.toArray(new String[0]));
        write().remove(NOTIFY_PROBLEM);
    }

    void notificationFailed(String problem) {
        write().put(NOTIFY_PROBLEM, problem);
    }
}
