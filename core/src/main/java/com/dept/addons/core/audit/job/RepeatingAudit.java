package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.common.platform.RunModes;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;
import org.apache.sling.settings.SlingSettingsService;
import org.osgi.service.component.ComponentConstants;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One audit that starts by itself on a timetable, on an Author that is not production. One OSGi factory configuration is one
 * repeating audit, so it is set in version control like the run limit; none ships with the add-on. This component holds the
 * configuration and its schedule. {@link RepeatingAuditJob} makes the run, which then passes the same checks as every run:
 * the switch, the pause, one run at a time, the run limit and the allowed hours.
 */
@Component(service = RepeatingAudit.class, configurationPolicy = ConfigurationPolicy.REQUIRE, immediate = true)
@Designate(ocd = RepeatingAudit.Config.class, factory = true)
public class RepeatingAudit {

    static final String TOPIC = "dept/addons/audit/repeat";
    /** The job property that names the repeating audit. */
    static final String NAME = "repeatingAudit";
    /** Who is told about each run while the configuration names nobody. */
    static final String DEFAULT_NOTIFY = "dept-addons-audit-admins";

    static final String ON_PRODUCTION = "Repeating audits do not run on production (run mode prod).";
    static final String BAD_NAME = "Give it a name of up to 40 letters, numbers, hyphens or underscores.";
    static final String NO_TIMETABLE = "Give it a timetable: a cron expression such as 0 0 2 ? * MON.";
    static final String BAD_TIMETABLE = "The timetable is not a valid cron expression.";

    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,39}");
    private static final Logger LOG = LoggerFactory.getLogger(RepeatingAudit.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit repeating audit",
            description = "An audit that starts by itself on a timetable. Add one configuration for each. Never runs on production.")
    public @interface Config {
        @AttributeDefinition(name = "Name", description = "Shown in the console. Up to 40 letters, numbers, hyphens or underscores; "
                + "each repeating audit needs its own.")
        String name() default "";

        @AttributeDefinition(name = "Timetable", description = "A cron expression with seconds, in the time zone of the server "
                + "(UTC on Cloud Service). 0 0 2 ? * MON starts every Monday at 02:00. Starts less than an hour apart are skipped.")
        String cron() default "";

        @AttributeDefinition(name = "Projects", description = "1 to 4 folder names below /apps.")
        String[] projects() default {};

        @AttributeDefinition(name = "Site folders", description = "At least one folder inside /content.")
        String[] contentRoots() default {};

        @AttributeDefinition(name = "Experience Fragment folders", description = "Optional, inside /content/experience-fragments.")
        String[] experienceFragmentRoots() default {};

        @AttributeDefinition(name = "Folders to leave out", description = "Optional. Folders inside the site folders that are not read.")
        String[] leaveOutFolders() default {};

        @AttributeDefinition(name = "Folders to read as a sample", description = "Optional. Folders of generated pages inside the site "
                + "folders: only their first few pages are read.")
        String[] sampleFolders() default {};

        @AttributeDefinition(name = "Tell", description = "The user or group who gets the Inbox notification of each run.")
        String notifyTo() default DEFAULT_NOTIFY;
    }

    @Reference
    private JobManager jobManager;

    @Reference
    private AuditStatus status;

    @Reference
    private SlingSettingsService slingSettings;

    private volatile String name = "";
    private volatile AuditRequest request;
    private volatile List<String> projects = Collections.emptyList();
    private volatile String problem;

    @Activate
    void activate(Config config) {
        name = trimmed(config.name());
        List<String> chosen = new ArrayList<String>();
        AuditRequest.Builder builder = builder(config, chosen);
        projects = Collections.unmodifiableList(chosen);
        List<ValidationIssue> issues = builder.validate(AuditLimits.DEFAULTS);
        request = issues.isEmpty() ? builder.build(AuditLimits.DEFAULTS) : null;
        String cron = trimmed(config.cron());
        if (RunModes.isProduction(slingSettings)) {
            problem = ON_PRODUCTION;
        } else if (!VALID_NAME.matcher(name).matches()) {
            problem = BAD_NAME;
        } else if (cron.isEmpty()) {
            problem = NO_TIMETABLE;
        } else if (request == null) {
            problem = issues.get(0).message;
        } else {
            problem = null;
        }
        // remove first, so a repeated activation never leaves two schedules
        unschedule();
        if (problem == null && status.isEnabled()) {
            List<String> errors = new ArrayList<String>();
            jobManager.createJob(TOPIC).properties(Collections.<String, Object>singletonMap(NAME, name)).schedule().cron(cron)
                    .add(errors);
            if (!errors.isEmpty()) {
                LOG.error("The repeating audit {} could not be scheduled: {}", name, errors);
                problem = BAD_TIMETABLE;
            }
        }
        if (problem != null) {
            LOG.warn("The repeating audit {} will not start: {}", name, problem);
        }
    }

    /**
     * Only a removed configuration takes its schedule with it. An instance that merely stops leaves it: the schedule is
     * shared by every Author instance, and another one may be starting at the same moment.
     */
    @Deactivate
    void deactivate(int reason) {
        if (reason == ComponentConstants.DEACTIVATION_REASON_CONFIGURATION_DELETED) {
            unschedule();
        }
    }

    private static AuditRequest.Builder builder(Config config, List<String> projects) {
        AuditRequest.Builder builder = AuditRequest.builder(AuditFocus.COMPLETE, trimmed(config.notifyTo()));
        for (String project : values(config.projects())) {
            projects.add(project);
            builder.project(project);
        }
        for (String folder : values(config.contentRoots())) {
            builder.contentRoot(folder);
        }
        for (String folder : values(config.leaveOutFolders())) {
            builder.leaveOutFolder(folder);
        }
        for (String folder : values(config.sampleFolders())) {
            builder.sampleFolder(folder);
        }
        List<String> fragments = values(config.experienceFragmentRoots());
        for (String folder : fragments) {
            builder.experienceFragmentRoot(folder);
        }
        return builder.includeExperienceFragments(!fragments.isEmpty());
    }

    private static List<String> values(String[] configured) {
        List<String> out = new ArrayList<String>();
        if (configured != null) {
            for (String value : configured) {
                if (!trimmed(value).isEmpty()) {
                    out.add(trimmed(value));
                }
            }
        }
        return out;
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }

    private void unschedule() {
        if (!name.isEmpty()) {
            for (ScheduledJobInfo scheduled : scheduled()) {
                scheduled.unschedule();
            }
        }
    }

    private Collection<ScheduledJobInfo> scheduled() {
        Map<String, Object> mine = Collections.<String, Object>singletonMap(NAME, name);
        @SuppressWarnings("unchecked")
        Collection<ScheduledJobInfo> found = jobManager.getScheduledJobs(TOPIC, 100, mine);
        return found;
    }

    public String getName() {
        return name;
    }

    public List<String> getProjects() {
        return projects;
    }

    /** What a run of this audit asks for; null while the configuration does not describe a valid one. */
    AuditRequest getRequest() {
        return request;
    }

    /** Why it will not start, in words for people; null when nothing stands in its way. */
    public String getProblem() {
        return problem;
    }

    /** When it starts next; null when it is not scheduled. */
    public Instant nextStart() {
        if (problem != null) {
            return null;
        }
        Instant next = null;
        for (ScheduledJobInfo scheduled : scheduled()) {
            Date date = scheduled.getNextScheduledExecution();
            if (date != null && (next == null || date.toInstant().isBefore(next))) {
                next = date.toInstant();
            }
        }
        return next;
    }
}
