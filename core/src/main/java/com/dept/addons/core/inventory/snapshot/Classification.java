package com.dept.addons.core.inventory.snapshot;

/** How a component relates to the Core Components: kept as the extension defined it (context.md Part 3). */
public enum Classification {
    OOTB("ootb"), PROXIED("proxied"), PROXIED_CUSTOMIZED("proxied-customized"), CUSTOM("custom");

    public final String json;

    Classification(String json) {
        this.json = json;
    }
}
