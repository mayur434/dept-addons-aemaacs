package com.dept.addons.core.audit.component;

/** What kind of component it is. */
public enum Classification {

    /** Defined under /apps with the resource type of a component that ships with AEM or the Core Components: an overlay. */
    OOTB("ootb"),
    /** Inherits from an AEM or Core component and adds nothing of its own. */
    PROXIED("proxied"),
    /** Inherits from an AEM or Core component and changes it. */
    PROXIED_CUSTOMIZED("proxied-customized"),
    /** Inherits from nothing that ships with AEM. */
    CUSTOM("custom");

    private final String id;

    Classification(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }
}
