package com.dept.addons.core.audit.component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Duplicate detection (scope document, section 5.1). Only likely pairs are compared: components with the same base name, and
 * components with an identical rendering script (which catches renamed copies; a script shared by more than 25 components
 * says nothing). A component and its own versioned child are one family, not duplicates.
 */
public final class Duplicates {

    public static final int THRESHOLD = 50;
    private static final int NEAR = 80;
    private static final int LARGEST_SCRIPT_GROUP = 25;
    private static final int NAMED_FILES = 4;

    private Duplicates() {
    }

    public static List<Duplicate> detect(List<ComponentInfo> components, int threshold) {
        Map<String, ComponentInfo> byType = new LinkedHashMap<String, ComponentInfo>();
        Map<String, List<ComponentInfo>> byName = new LinkedHashMap<String, List<ComponentInfo>>();
        Map<String, List<ComponentInfo>> byScript = new LinkedHashMap<String, List<ComponentInfo>>();
        for (ComponentInfo c : components) {
            byType.put(c.resourceType, c);
            group(byName, c.baseName, c);
            for (Map.Entry<String, String> file : c.fileHashes.entrySet()) {
                boolean jsp = file.getKey().endsWith(".jsp");
                if (jsp || file.getKey().endsWith(".html")) {
                    group(byScript, (jsp ? "jsp:" : "htl:") + file.getValue(), c);
                }
            }
        }
        Set<List<String>> pairs = new LinkedHashSet<List<String>>();
        for (List<ComponentInfo> same : byName.values()) {
            addPairs(pairs, same);
        }
        for (List<ComponentInfo> same : byScript.values()) {
            if (same.size() <= LARGEST_SCRIPT_GROUP) {
                addPairs(pairs, same);
            }
        }
        List<Duplicate> found = new ArrayList<Duplicate>();
        for (List<String> pair : pairs) {
            ComponentInfo a = byType.get(pair.get(0));
            ComponentInfo b = byType.get(pair.get(1));
            if (!a.resourceType.startsWith(b.resourceType + "/") && !b.resourceType.startsWith(a.resourceType + "/")) {
                Duplicate d = compare(a, b);
                if (d.similarity >= threshold) {
                    found.add(d);
                }
            }
        }
        Collections.sort(found, new Comparator<Duplicate>() {
            @Override
            public int compare(Duplicate x, Duplicate y) {
                int bySimilarity = Integer.compare(y.similarity, x.similarity);
                if (bySimilarity != 0) {
                    return bySimilarity;
                }
                int first = x.componentA.compareTo(y.componentA);
                return first != 0 ? first : x.componentB.compareTo(y.componentB);
            }
        });
        return found;
    }

    /**
     * Says which copy of each pair to keep and what to do, with the reference engine's sentences.
     *
     * @param instances resource type to number of instances in content; null when the run did not look for usage
     */
    public static void advise(List<Duplicate> duplicates, Map<String, Integer> instances) {
        for (Duplicate d : duplicates) {
            d.usageA = instancesOf(instances, d.componentA);
            d.usageB = instancesOf(instances, d.componentB);
            boolean keepA = d.usageA >= d.usageB;
            d.canonical = keepA ? d.componentA : d.componentB;
            String other = keepA ? d.componentB : d.componentA;
            String note = instances == null ? ""
                    : " (" + Math.max(d.usageA, d.usageB) + " vs " + Math.min(d.usageA, d.usageB) + " instance(s))";
            if ("exact".equals(d.kind)) {
                d.remediation = "cross-site".equals(d.scope)
                        ? "Identical after ignoring site names. Keep " + d.canonical + note + ": repoint " + other
                                + " content to it and delete the copy, or move it to a shared component library."
                        : "Identical copy in the same site. Keep " + d.canonical + note + ", repoint " + other
                                + " content and delete the copy.";
            } else {
                String files = d.differingFiles.isEmpty() ? "no files"
                        : String.join(", ", d.differingFiles.subList(0, Math.min(NAMED_FILES, d.differingFiles.size())));
                d.remediation = "Differs in: " + files + (d.differingFiles.size() > NAMED_FILES ? ", \u2026" : "") + ". "
                        + (d.similarity >= NEAR
                                ? "Fold the differences into " + d.canonical + note + " using dialog options or policies, then retire "
                                        + other + "."
                                : "Review manually; consolidation is only worthwhile if the differences are cosmetic.");
            }
        }
    }

    private static int instancesOf(Map<String, Integer> instances, String resourceType) {
        Integer found = instances == null ? null : instances.get(resourceType);
        return found == null ? 0 : found.intValue();
    }

    /** Component names present in two or more projects. */
    public static List<CrossSiteEntry> acrossSites(List<ComponentInfo> components) {
        Map<String, List<ComponentInfo>> byName = new LinkedHashMap<String, List<ComponentInfo>>();
        for (ComponentInfo c : components) {
            group(byName, c.baseName, c);
        }
        List<CrossSiteEntry> entries = new ArrayList<CrossSiteEntry>();
        for (Map.Entry<String, List<ComponentInfo>> name : byName.entrySet()) {
            Set<String> sites = new LinkedHashSet<String>();
            Set<String> files = new TreeSet<String>();
            for (ComponentInfo c : name.getValue()) {
                sites.add(c.site);
                files.addAll(c.fileHashes.keySet());
            }
            if (sites.size() < 2) {
                continue;
            }
            CrossSiteEntry entry = new CrossSiteEntry();
            entry.leafName = name.getKey();
            entry.sites = new ArrayList<String>(sites);
            int matching = 0;
            for (String file : files) {
                Set<String> versions = new LinkedHashSet<String>();
                boolean everywhere = true;
                for (ComponentInfo c : name.getValue()) {
                    String hash = c.fileHashes.get(file);
                    everywhere &= hash != null;
                    if (hash != null) {
                        versions.add(hash);
                    }
                }
                if (everywhere && versions.size() <= 1) {
                    matching++;
                } else {
                    entry.differences.add(file);
                }
            }
            entry.similarity = percent(matching, files.size());
            entry.identical = entry.similarity == 100;
            entries.add(entry);
        }
        Collections.sort(entries, new Comparator<CrossSiteEntry>() {
            @Override
            public int compare(CrossSiteEntry x, CrossSiteEntry y) {
                int bySites = Integer.compare(y.sites.size(), x.sites.size());
                return bySites != 0 ? bySites : x.leafName.compareTo(y.leafName);
            }
        });
        return entries;
    }

    private static Duplicate compare(ComponentInfo a, ComponentInfo b) {
        Set<String> files = new TreeSet<String>(a.fileHashes.keySet());
        files.addAll(b.fileHashes.keySet());
        Duplicate d = new Duplicate();
        for (String file : files) {
            String left = a.fileHashes.get(file);
            if (left != null && left.equals(b.fileHashes.get(file))) {
                d.matchingFiles.add(file);
            } else {
                d.differingFiles.add(file);
            }
        }
        d.componentA = a.resourceType;
        d.componentB = b.resourceType;
        d.siteA = a.site;
        d.siteB = b.site;
        d.similarity = percent(d.matchingFiles.size(), files.size());
        d.kind = d.similarity == 100 ? "exact" : "near";
        d.recommendation = d.similarity == 100 ? "remove-duplicate" : d.similarity >= NEAR ? "merge" : "keep-separate";
        d.scope = a.site.equals(b.site) ? "same-site" : "cross-site";
        return d;
    }

    /** Rounded, but 100 only when everything matches: one differing file among hundreds is not an exact copy. */
    static int percent(int matching, int total) {
        if (total == 0 || matching == total) {
            return 100;
        }
        return (int) Math.min(99, Math.round(matching * 100.0 / total));
    }

    private static void group(Map<String, List<ComponentInfo>> groups, String key, ComponentInfo component) {
        List<ComponentInfo> list = groups.get(key);
        if (list == null) {
            list = new ArrayList<ComponentInfo>();
            groups.put(key, list);
        }
        list.add(component);
    }

    private static void addPairs(Set<List<String>> pairs, List<ComponentInfo> group) {
        for (int i = 0; i < group.size(); i++) {
            for (int j = i + 1; j < group.size(); j++) {
                String a = group.get(i).resourceType;
                String b = group.get(j).resourceType;
                if (!a.equals(b)) {
                    pairs.add(a.compareTo(b) < 0 ? java.util.Arrays.asList(a, b) : java.util.Arrays.asList(b, a));
                }
            }
        }
    }
}
