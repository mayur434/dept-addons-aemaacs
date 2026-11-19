package com.dept.addons.core.contentanalysis;

/**
 * What a requester wants analysed. The ids are stable: they are stored in job properties and used in URLs.
 */
public enum AnalysisType {

    /** Everything: components, duplicates, templates, pages, Experience Fragments and Content Fragments. */
    OVERALL("overall", "Overall", "Components, duplicates, templates, pages, Experience Fragments and Content Fragments."),

    /** Templates only: definitions, policies, the pages that use each one, and unused templates. */
    TEMPLATES("templates", "Templates", "Every template, its policies, the pages using it, and templates nothing uses."),

    /** Components with the pages (and templates / Experience Fragments) they are used on. */
    COMPONENTS_WITH_PAGES("components-pages", "Components with pages",
            "Each component with the pages it is used on, and components used on no page."),

    /** Components with the templates that contain or allow them. */
    COMPONENTS_WITH_TEMPLATES("components-templates", "Components with templates",
            "Each component with the templates that contain or allow it.");

    private final String id;
    private final String label;
    private final String description;

    AnalysisType(String id, String label, String description) {
        this.id = id;
        this.label = label;
        this.description = description;
    }

    public String getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    /**
     * @throws IllegalArgumentException if the id is not one of the known analysis types
     */
    public static AnalysisType fromId(String id) {
        for (AnalysisType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown analysis type: " + id);
    }
}
