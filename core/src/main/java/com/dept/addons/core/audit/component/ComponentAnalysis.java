package com.dept.addons.core.audit.component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What the analyse stage concludes about the components of a run: {@code components} of the result of the run. */
public final class ComponentAnalysis {

    /** Raised when the stored shape changes in a way a reader must know about. */
    public static final int VERSION = 1;

    public int version = VERSION;
    public List<ComponentInfo> components = new ArrayList<ComponentInfo>();
    /** True when the run compared files; false means "not looked for", not "none found". */
    public boolean duplicatesChecked;
    public List<Duplicate> duplicates = new ArrayList<Duplicate>();
    public List<CrossSiteEntry> crossSiteReuse = new ArrayList<CrossSiteEntry>();
    /** The headline counts, shown on the run. */
    public Map<String, Integer> counts = new LinkedHashMap<String, Integer>();

    /**
     * @param components     everything read: filters apply to what is reported, not to what is compared against
     * @param onlyTypes      resource types to report on; empty for all
     * @param onlyGroups     component groups to report on; empty for all
     * @param findDuplicates whether the components carry fingerprints
     */
    public static ComponentAnalysis of(List<ComponentInfo> components, List<String> onlyTypes, List<String> onlyGroups,
            boolean findDuplicates) {
        ComponentAnalysis analysis = new ComponentAnalysis();
        for (ComponentInfo c : components) {
            if (selected(c, onlyTypes, onlyGroups)) {
                analysis.components.add(c);
            }
        }
        analysis.duplicatesChecked = findDuplicates;
        if (findDuplicates) {
            // a chosen component is compared with every component of the selected projects
            for (Duplicate d : Duplicates.detect(components, Duplicates.THRESHOLD)) {
                if (contains(analysis.components, d.componentA) || contains(analysis.components, d.componentB)) {
                    analysis.duplicates.add(d);
                }
            }
            for (CrossSiteEntry entry : Duplicates.acrossSites(components)) {
                for (ComponentInfo c : analysis.components) {
                    if (c.baseName.equals(entry.leafName)) {
                        analysis.crossSiteReuse.add(entry);
                        break;
                    }
                }
            }
        }
        analysis.count();
        // fingerprints have done their work; they would only make the stored result larger
        for (ComponentInfo c : analysis.components) {
            c.fileHashes.clear();
        }
        return analysis;
    }

    /** Whether a component passes the component filters; with no filter, every component does. */
    public static boolean selected(ComponentInfo c, List<String> types, List<String> groups) {
        if (types.isEmpty() && groups.isEmpty()) {
            return true;
        }
        return types.contains(c.resourceType) || groups.contains(c.group);
    }

    private static boolean contains(List<ComponentInfo> components, String resourceType) {
        for (ComponentInfo c : components) {
            if (c.resourceType.equals(resourceType)) {
                return true;
            }
        }
        return false;
    }

    private void count() {
        counts.put("components", Integer.valueOf(components.size()));
        for (Classification kind : Classification.values()) {
            counts.put(kind.getId(), Integer.valueOf(0));
        }
        for (ComponentInfo c : components) {
            Integer before = counts.get(c.classification);
            counts.put(c.classification, Integer.valueOf(before == null ? 1 : before.intValue() + 1));
        }
        if (duplicatesChecked) {
            int exact = 0;
            java.util.Set<String> identical = new java.util.HashSet<String>();
            java.util.Set<String> near = new java.util.HashSet<String>();
            for (Duplicate d : duplicates) {
                boolean same = "exact".equals(d.kind);
                exact += same ? 1 : 0;
                // the components with a copy; a pair that is neither is only similar, and the measures do not count it
                if (same || d.similarity >= Duplicates.NEAR) {
                    java.util.Set<String> involved = same ? identical : near;
                    involved.add(d.componentA);
                    involved.add(d.componentB);
                }
            }
            counts.put("identicalComponents", Integer.valueOf(identical.size()));
            counts.put("nearComponents", Integer.valueOf(near.size()));
            counts.put("exactDuplicates", Integer.valueOf(exact));
            counts.put("nearDuplicates", Integer.valueOf(duplicates.size() - exact));
            counts.put("sharedNames", Integer.valueOf(crossSiteReuse.size()));
        }
    }
}
