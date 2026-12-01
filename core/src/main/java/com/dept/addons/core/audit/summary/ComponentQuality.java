package com.dept.addons.core.audit.summary;

import com.dept.addons.core.audit.component.ComponentInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The quality score of one component, 0 to 100, from what an audit reads:
 *
 * <table>
 *   <caption>Parts of the score</caption>
 *   <tr><th>Part</th><th>Points</th></tr>
 *   <tr><td>A Touch UI authoring dialog, its own or inherited</td><td>40</td></tr>
 *   <tr><td>A component group (a hidden group counts)</td><td>30</td></tr>
 *   <tr><td>A README.md in the component folder</td><td>20</td></tr>
 *   <tr><td>A description</td><td>10</td></tr>
 * </table>
 *
 * <p>It is not the score of the component library, which also counts a thumbnail and a version: an audit reads neither
 * (thumbnails are assets, and the audit never reads assets).
 */
public final class ComponentQuality {

    static final int DIALOG = 40;
    static final int GROUP = 30;
    static final int README = 20;
    static final int DESCRIPTION = 10;

    private ComponentQuality() {
    }

    public static int score(ComponentInfo component) {
        int score = 0;
        if (component.hasDialog || component.dialogInherited) {
            score += DIALOG;
        }
        if (!isBlank(component.group)) {
            score += GROUP;
        }
        if (component.hasReadme) {
            score += README;
        }
        if (!isBlank(component.description)) {
            score += DESCRIPTION;
        }
        return score;
    }

    /** What would raise the score, in the order of the points it is worth. */
    public static List<String> missing(ComponentInfo component) {
        List<String> missing = new ArrayList<String>();
        if (!component.hasDialog && !component.dialogInherited) {
            missing.add("authoring dialog");
        }
        if (isBlank(component.group)) {
            missing.add("component group");
        }
        if (!component.hasReadme) {
            missing.add("README");
        }
        if (isBlank(component.description)) {
            missing.add("description");
        }
        return Collections.unmodifiableList(missing);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
