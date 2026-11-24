package com.dept.addons.core.inventory.scan;

import com.dept.addons.core.inventory.settings.InventorySettings;
import java.util.ArrayList;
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
    /** Lower case; matched against the last folder of the component's name and against its whole name under the component root. */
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
            leaf.add(s.trim().toLowerCase(Locale.ROOT));
        }
        this.excludedLeafNames = Collections.unmodifiableSet(leaf);
        java.util.List<String> tokens = new java.util.ArrayList<String>();
        for (String t : excludedSuperTypeTokens) {
            tokens.add(t.trim().toLowerCase(Locale.ROOT));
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

    /** The helper components of a page: layout containers, parsys and pages. Not for the business, so hidden unless switched off. */
    static final List<String> HELPER_NAMES = Arrays.asList("container", "responsivegrid", "parsys", "page", "xfpage", "structure", "root");
    static final List<String> HELPER_SUPER_TYPES = Arrays.asList("wcm/components/container", "wcm/foundation/components/parsys",
            "wcm/foundation/components/responsivegrid", "wcm/components/page", "wcm/foundation/components/page");

    public static ScanConfig defaults() {
        return defaults(Arrays.asList(".hidden"));
    }

    /** The defaults plus the given groups; {@code .hidden} is always left out (components hidden from authors are not for a library). */
    public static ScanConfig defaults(List<String> excludedGroups) {
        return of(excludedGroups, true, Collections.<String>emptyList(), Collections.<String>emptyList());
    }

    /** What the console chose: the groups, the helper switch and the extra names and super types to leave out. */
    public static ScanConfig from(InventorySettings s) {
        return of(s.excludedGroups, s.hideHelpers, s.hiddenComponents, s.hiddenSuperTypes);
    }

    private static ScanConfig of(List<String> excludedGroups, boolean hideHelpers, List<String> hiddenNames, List<String> hiddenSuperTypes) {
        Set<String> groups = new HashSet<String>(excludedGroups);
        groups.add(".hidden"); // always: a component hidden from authors is not for a library, wherever it is used
        Set<String> names = new HashSet<String>(hiddenNames);
        List<String> superTypes = new ArrayList<String>(hiddenSuperTypes);
        if (hideHelpers) {
            names.addAll(HELPER_NAMES);
            superTypes.addAll(HELPER_SUPER_TYPES);
        }
        return new ScanConfig(groups, names, superTypes,
                Arrays.asList("thumbnail.png", "thumbnail.svg", "thumbnail.jpg"), Collections.<String, String>emptyMap(),
                "catalogOwner", "catalogStatus", "catalogVersion", "catalogTags", "catalogSubCategory");
    }

    /**
     * Whether a component is left out as a helper or as hidden by name or super type. {@code relativeName} is the folder path under
     * the component root ({@code content/hero}); a listed name matches the last folder ({@code hero}) or the whole path.
     */
    public boolean hides(String relativeName, String superType) {
        if (relativeName != null) {
            String whole = relativeName.toLowerCase(Locale.ROOT);
            String leaf = whole.substring(whole.lastIndexOf('/') + 1);
            if (excludedLeafNames.contains(leaf) || excludedLeafNames.contains(whole)) {
                return true;
            }
        }
        if (superType != null && !superType.isEmpty()) {
            String needle = superType.toLowerCase(Locale.ROOT);
            for (String token : excludedSuperTypeTokens) {
                if (needle.contains(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Same configuration with other category labels. */
    public ScanConfig withCategoryLabels(Map<String, String> labels) {
        return new ScanConfig(excludedGroups, excludedLeafNames, excludedSuperTypeTokens, thumbnailNames, labels, ownerProperty,
                statusProperty, versionProperty, tagsProperty, subCategoryProperty);
    }
}
