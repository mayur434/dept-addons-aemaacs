package com.dept.addons.core.audit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The question a run answers. It decides which stages are queued: a stage a focus does not need never runs
 * (scope document, section 15). The ids are stable: they are stored in job properties and run records.
 */
public enum AuditFocus {

    COMPONENT_USAGE("component-usage", "Component usage",
            "Which components are used on live pages and on pages that are not live, and which are not used at all.",
            AuditStage.COMPONENTS, AuditStage.USAGE),
    TEMPLATE_USAGE("template-usage", "Template usage",
            "Which templates are enabled, draft or disabled, and how many pages use each, live and not live.",
            AuditStage.TEMPLATES),
    EXPERIENCE_FRAGMENTS("experience-fragments", "Experience Fragments",
            "Where each Experience Fragment is used, and which are not used.",
            AuditStage.FRAGMENTS),
    CODE_HEALTH("code-health", "Code health",
            "Duplicated components and what is not ready for the cloud. Reads the component code only, no content.",
            AuditStage.COMPONENTS),
    COMPLETE("complete", "Complete content usage",
            "Everything: components, templates, Experience Fragments and code health.",
            AuditStage.COMPONENTS, AuditStage.USAGE, AuditStage.TEMPLATES, AuditStage.FRAGMENTS);

    private final String id;
    private final String label;
    private final String description;
    private final List<AuditStage> reading;

    AuditFocus(String id, String label, String description, AuditStage... reading) {
        this.id = id;
        this.label = label;
        this.description = description;
        this.reading = Collections.unmodifiableList(Arrays.asList(reading));
    }

    public String getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    /** The question this focus answers, in plain words. */
    public String getDescription() {
        return description;
    }

    /** False only for code health, which reads the component code under /apps and no content. */
    public boolean readsContent() {
        return this != CODE_HEALTH;
    }

    /** Component files are fingerprinted (duplicate detection) only where duplicates are reported. */
    public boolean fingerprintsComponents() {
        return this == CODE_HEALTH || this == COMPLETE;
    }

    /** The stages of a run, in order. Experience Fragments can only be left out of a complete run. */
    public List<AuditStage> plan(boolean includeExperienceFragments) {
        List<AuditStage> plan = new ArrayList<AuditStage>();
        plan.add(AuditStage.PREPARE);
        for (AuditStage stage : reading) {
            if (stage != AuditStage.FRAGMENTS || includeExperienceFragments || this == EXPERIENCE_FRAGMENTS) {
                plan.add(stage);
            }
        }
        plan.add(AuditStage.ANALYSE);
        plan.add(AuditStage.REPORT);
        plan.add(AuditStage.FINALISE);
        return Collections.unmodifiableList(plan);
    }

    /** The stages of a derived run, whatever its focus: nothing is read, the results of a kept run are used. */
    public static List<AuditStage> derivedPlan() {
        return Collections.unmodifiableList(Arrays.asList(AuditStage.PREPARE, AuditStage.DERIVE, AuditStage.REPORT, AuditStage.FINALISE));
    }

    /** @throws IllegalArgumentException if the id is not one of the known focuses */
    public static AuditFocus fromId(String id) {
        for (AuditFocus focus : values()) {
            if (focus.id.equals(id)) {
                return focus;
            }
        }
        throw new IllegalArgumentException("Unknown focus: " + id);
    }
}
