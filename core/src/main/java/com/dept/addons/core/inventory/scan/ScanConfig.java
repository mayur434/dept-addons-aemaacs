package com.dept.addons.core.inventory.scan;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What the component scan excludes and which property names it reads. {@link #defaults()} are the extension's defaults
 * ({@code defaults.ts}): hidden components and structural ones (containers, parsys, pages) are not in a component
 * library, and the governance properties are {@code catalogOwner}, {@code catalogStatus}, {@code catalogVersion},
 * {@code catalogTags} and {@code catalogSubCategory}.
 */
public final class ScanConfig {

    public final Set<String> excludedGroups;
    /** Lower case; matched against the folder name of the component. */
    public final Set<String> excludedLeafNames;
    /** Lower case; matched as a substring of {@code sling:resourceSuperType}. */
    public final List<String> excludedSuperTypeTokens;
    public final List<String> thumbnailNames;
    /** Category key (first folder under the component root) to display label. */
    public final Map<String, String> categoryLabels;
    public final String ownerProperty;
    public final String statusProperty;
    public final String versionProperty;
    public final String tagsProperty;
    public final String subCategoryProperty;

    public ScanConfig(Set<String> excludedGroups, Set<String> excludedLeafNames, List<String> excludedSuperTypeTokens,
            List<String> thumbnailNames, Map<String, String> categoryLabels, String ownerProperty, String statusProperty,
            String versionProperty, String tagsProperty, String subCategoryProperty) {
        this.excludedGroups = Collections.unmodifiableSet(new HashSet<String>(excludedGroups));
        Set<String> leaf = new HashSet<String>();
        for (String s : excludedLeafNames) {
            leaf.add(s.toLowerCase(Locale.ROOT));
        }
        this.excludedLeafNames = Collections.unmodifiableSet(leaf);
        java.util.List<String> tokens = new java.util.ArrayList<String>();
        for (String t : excludedSuperTypeTokens) {
            tokens.add(t.toLowerCase(Locale.ROOT));
        }
        this.excludedSuperTypeTokens = Collections.unmodifiableList(tokens);
        this.thumbnailNames = Collections.unmodifiableList(new java.util.ArrayList<String>(thumbnailNames));
        this.categoryLabels = Collections.unmodifiableMap(new HashMap<String, String>(categoryLabels));
        this.ownerProperty = ownerProperty;
        this.statusProperty = statusProperty;
        this.versionProperty = versionProperty;
        this.tagsProperty = tagsProperty;
        this.subCategoryProperty = subCategoryProperty;
    }

    public static ScanConfig defaults() {
        return defaults(Arrays.asList(".hidden"));
    }

    /** The defaults plus the given groups; {@code .hidden} is always left out (components hidden from authors are not for a library). */
    public static ScanConfig defaults(List<String> excludedGroups) {
        Set<String> groups = new HashSet<String>(excludedGroups);
        groups.add(".hidden");
        return new ScanConfig(groups,
                new HashSet<String>(Arrays.asList("container", "responsivegrid", "parsys", "page", "xfpage", "structure", "root")),
                Arrays.asList("wcm/components/container", "wcm/foundation/components/parsys",
                        "wcm/foundation/components/responsivegrid", "wcm/components/page", "wcm/foundation/components/page"),
                Arrays.asList("thumbnail.png", "thumbnail.svg", "thumbnail.jpg"), Collections.<String, String>emptyMap(),
                "catalogOwner", "catalogStatus", "catalogVersion", "catalogTags", "catalogSubCategory");
    }

    /** Same configuration with other category labels. */
    public ScanConfig withCategoryLabels(Map<String, String> labels) {
        return new ScanConfig(excludedGroups, excludedLeafNames, excludedSuperTypeTokens, thumbnailNames, labels, ownerProperty,
                statusProperty, versionProperty, tagsProperty, subCategoryProperty);
    }
}
