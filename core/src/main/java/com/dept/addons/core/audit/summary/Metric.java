package com.dept.addons.core.audit.summary;

/**
 * The metrics of the Business Summary, each with how it is counted and the one fixed sentence of what to do about it. The
 * ids are stable: they are stored in summaries (for the trend). A threshold of null never colours the metric.
 */
public enum Metric {

    COMPONENTS_TOTAL("components.total", Area.COMPONENTS, "Components", Unit.COUNT, null, null, false, "S",
            "Components of the selected projects, after any component filter.",
            "Size of the component set that has to be maintained.", "Keep the set as small as the sites need."),
    CUSTOM_SHARE("components.customShare", Area.COMPONENTS, "Custom components", Unit.PERCENT, null, null, false, "L",
            "Share of components that inherit from no AEM or Core component.",
            "Custom components carry the highest maintenance cost.", "Prefer Core Component proxies for new needs."),
    PROXY_SHARE("components.proxyShare", Area.COMPONENTS, "Components built on AEM components", Unit.PERCENT, null, null, false, "M",
            "Share of components that inherit from an AEM or Core component, changed or not.",
            "Built on AEM components: upgrades are cheaper.", "Keep changes to these components small."),
    OOTB_SHARE("components.ootbShare", Area.COMPONENTS, "Changed AEM components", Unit.PERCENT, null, null, false, "M",
            "Share of components that replace an AEM component under /apps (overlays).",
            "Changed copies of AEM's own components can break on upgrades.", "Replace them with proxy components."),
    QUALITY("components.quality", Area.COMPONENTS, "Average component quality score", Unit.SCORE, 80.0, 60.0, true, "M",
            "Average score per component: dialog 40, component group 30, README 20, description 10.",
            "Low quality slows authors and developers.", "Add dialogs, groups and documentation where they are missing."),
    NO_DIALOG("components.noDialog", Area.COMPONENTS, "Custom components without a dialog", Unit.COUNT, null, null, false, "M",
            "Custom components with no Touch UI, inherited or classic dialog.",
            "Authors cannot change these components.", "Add authoring dialogs where authors need them."),
    NO_GROUP("components.noGroup", Area.COMPONENTS, "Components without a group", Unit.COUNT, null, null, false, "S",
            "Components, overlays excepted, with an empty component group.",
            "Authors do not find these components in the component list.", "Give each a group, or mark it hidden."),

    UNUSED_CUSTOM("usage.unusedCustom", Area.USAGE, "Unused custom components", Unit.PERCENT, 10.0, 25.0, false, "M",
            "Share of custom components found nowhere in the content read, directly or through a component built on them.",
            "Unused code still has to be tested and upgraded.", "Confirm with content owners, then remove."),
    LOW_USE("usage.lowUse", Area.USAGE, "Components on fewer than 3 pages", Unit.COUNT, null, null, false, "M",
            "Components on fewer than 3 of the pages read, unused ones included; those used only through other components are not counted.",
            "Rarely used components cost as much to maintain as popular ones.", "Consider merging them into more used ones."),

    EXACT_DUPLICATES("duplication.identicalComponents", Area.DUPLICATION, "Components with an identical copy", Unit.COUNT, 0.0, 6.0,
            false, "M",
            "Components that have at least one copy whose compared files are all identical. Each component is counted once, "
                    + "however many copies there are.",
            "Every copy is fixed and tested separately.", "Keep one copy and move content to it."),
    NEAR_DUPLICATES("duplication.nearComponents", Area.DUPLICATION, "Components with a near-identical copy", Unit.COUNT, null, null,
            false, "L",
            "Components that have a copy that is not identical but has 80% to 99% of its files in common. Each component is "
                    + "counted once.",
            "Near copies multiply maintenance work.", "Merge them using dialog options or policies."),
    SHARED_NAMES("duplication.shared", Area.DUPLICATION, "Component names used in several projects", Unit.COUNT, null, null, false, "L",
            "Component names found in two or more of the projects, whether the code is the same or not.",
            "A shared library would build these once.", "Move common components to a shared library."),

    TEMPLATES_TOTAL("templates.total", Area.TEMPLATES, "Templates", Unit.COUNT, null, null, false, "S",
            "Editable and static templates of the audit.",
            "Each template has to be governed.", "Keep only the templates authors need."),
    TEMPLATES_UNUSED("templates.unused", Area.TEMPLATES, "Unused templates", Unit.COUNT, null, null, false, "S",
            "Templates that no page and no Experience Fragment variation read is made from.",
            "Unused templates confuse authors.", "Disable or delete them."),
    STATIC_IN_USE("templates.staticInUse", Area.TEMPLATES, "Old static templates in use", Unit.COUNT, 0.0, 0.0, false, "L",
            "Static templates with at least one page.",
            "Static templates are not supported for new development.", "Convert them to editable templates."),
    NO_TEMPLATE("templates.pagesWithout", Area.TEMPLATES, "Pages without a template", Unit.COUNT, null, null, false, "S",
            "Pages listed in this audit that name no template.",
            "These pages cannot be managed with template policies.", "Check whether the pages are still needed."),

    FRAGMENTS_TOTAL("fragments.total", Area.FRAGMENTS, "Experience Fragments", Unit.COUNT, null, null, false, "S",
            "Experience Fragments in the selected folders.",
            "Fragments are shared content that needs an owner.", "Keep an owner for each fragment."),
    FRAGMENTS_UNUSED("fragments.unused", Area.FRAGMENTS, "Unused Experience Fragments", Unit.PERCENT, 20.0, 40.0, false, "S",
            "Share of fragments that no page, template or other fragment of those read includes.",
            "Unused fragments add noise and risk of outdated content.", "Remove them, or confirm they are used elsewhere."),

    JSP("cloud.jsp", Area.CLOUD, "Components using JSP", Unit.COUNT, 0.0, 0.0, false, "L",
            "Components with a JSP script and no HTL script.",
            "JSP does not work after a move to AEM as a Cloud Service.", "Rewrite them in HTL."),
    CLASSIC_DIALOGS("cloud.classicDialogs", Area.CLOUD, "Classic dialogs", Unit.COUNT, 0.0, 0.0, false, "M",
            "Components that still have a classic (ExtJS) dialog.",
            "Authors cannot use classic dialogs on the cloud.", "Convert them to Touch UI dialogs."),
    OVERLAYS("cloud.overlays", Area.CLOUD, "Overlays of AEM components", Unit.COUNT, 0.0, 0.0, false, "M",
            "Components under /apps that replace an AEM component.",
            "Overlays break silently on upgrades.", "Replace them with proxy components."),
    DEPRECATED("cloud.deprecated", Area.CLOUD, "Components built on deprecated parts", Unit.COUNT, 0.0, 0.0, false, "L",
            "Components that inherit from a deprecated foundation component.",
            "Deprecated components are removed on the cloud.", "Move them to Core Components."),
    OLD_CORE("cloud.oldCore", Area.CLOUD, "Components on an older Core Component version", Unit.COUNT, 0.0, null, false, "S",
            "Components built on a Core Component version older than the latest known one.",
            "Older versions miss fixes and features.", "Review the newer version and upgrade."),

    UNRESOLVED_TYPES("risk.unresolvedTypes", Area.RISK, "Content that points to missing components", Unit.COUNT, 0.0, 0.0, false, "M",
            "Resource types used in content that neither the projects nor AEM define.",
            "Parts of pages can show nothing or an error.", "Restore the component or change the content."),
    MISSING_TEMPLATES("risk.missingTemplates", Area.RISK, "Templates that pages use but are missing", Unit.COUNT, 0.0, 0.0, false, "M",
            "Template paths that pages name and that do not exist.",
            "These pages can fail to open or be edited.", "Restore the template or move the pages."),
    DISABLED_WITH_PAGES("risk.disabledTemplates", Area.RISK, "Draft or disabled templates with pages", Unit.COUNT, 0.0, 0.0, false, "S",
            "Editable templates in draft or disabled that have pages.",
            "Pages depend on templates that are not released.", "Enable the template or move its pages."),

    UNUSED_ALLOWED("governance.unusedAllowed", Area.GOVERNANCE, "Unused components still offered to authors", Unit.COUNT, 0.0, null, false, "S",
            "Unused components, overlays excepted, that a template policy still allows.",
            "Authors can add components nobody maintains.", "Remove them from the template policies."),
    DEEP_INHERITANCE("governance.deepInheritance", Area.GOVERNANCE, "Components inheriting more than 3 levels", Unit.COUNT, 0.0, null, false, "M",
            "Components with more than 3 super types above them.",
            "Deep inheritance is hard to understand and change.", "Flatten the longest chains.");

    /** The groups of the metrics matrix, each with its own health score. */
    public enum Area {
        COMPONENTS("components", "Component health"),
        USAGE("usage", "Usage"),
        DUPLICATION("duplication", "Duplication"),
        TEMPLATES("templates", "Templates"),
        FRAGMENTS("fragments", "Experience Fragments"),
        CLOUD("cloud", "Cloud readiness"),
        RISK("risk", "Content risk"),
        GOVERNANCE("governance", "Governance");

        private final String id;
        private final String label;

        Area(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public String getId() {
            return id;
        }

        public String getLabel() {
            return label;
        }
    }

    /** What a value is, which also says what a threshold means. */
    public enum Unit {
        COUNT("count"),
        /** 0 to 100. */
        PERCENT("percent"),
        /** 0 to 100. */
        SCORE("score");

        private final String id;

        Unit(String id) {
            this.id = id;
        }

        public String getId() {
            return id;
        }
    }

    private final String id;
    private final Area area;
    private final String label;
    private final Unit unit;
    private final Double amber;
    private final Double red;
    private final boolean lowerIsWorse;
    private final String effort;
    private final String definition;
    private final String impact;
    private final String action;

    Metric(String id, Area area, String label, Unit unit, Double amber, Double red, boolean lowerIsWorse, String effort,
            String definition, String impact, String action) {
        this.id = id;
        this.area = area;
        this.label = label;
        this.unit = unit;
        this.amber = amber;
        this.red = red;
        this.lowerIsWorse = lowerIsWorse;
        this.effort = effort;
        this.definition = definition;
        this.impact = impact;
        this.action = action;
    }

    public String getId() {
        return id;
    }

    public Area getArea() {
        return area;
    }

    public String getLabel() {
        return label;
    }

    public Unit getUnit() {
        return unit;
    }

    /** Amber when the value is above this (below it when {@link #isLowerWorse()}); null for never. */
    public Double getAmber() {
        return amber;
    }

    /** Red when the value is above this (below it when {@link #isLowerWorse()}); null for never. */
    public Double getRed() {
        return red;
    }

    public boolean isLowerWorse() {
        return lowerIsWorse;
    }

    /** {@code S}, {@code M} or {@code L}. */
    public String getEffort() {
        return effort;
    }

    /** How the value is counted, in a sentence. */
    public String getDefinition() {
        return definition;
    }

    public String getImpact() {
        return impact;
    }

    public String getAction() {
        return action;
    }

    /** The metric with this id, or null. */
    public static Metric fromId(String id) {
        for (Metric metric : values()) {
            if (metric.id.equals(id)) {
                return metric;
            }
        }
        return null;
    }
}
