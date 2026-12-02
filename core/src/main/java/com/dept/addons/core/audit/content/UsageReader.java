package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.query.AuditQuery;
import com.dept.addons.core.common.validation.PathPolicy;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.ResourceUtil;

/**
 * Where resource types are used: first which types occur below each folder (facets), then the nodes of each wanted type, one
 * folder and one type at a time. Only the path of a node is used; the node itself is not read.
 */
final class UsageReader {

    /** The number of different values the audit index is set to return for a facet. */
    private static final int MOST_TYPES = 10000;

    private final Reading reading;
    private final Partitions partitions;

    UsageReader(Reading reading, Partitions partitions) {
        this.reading = reading;
        this.partitions = partitions;
    }

    /**
     * @param folders      the folders to search
     * @param wanted       the normalised resource types to look up; null for every type found
     * @param projectTypes the resource types of the selected projects' components, to tell which other types need a look under
     *                     /libs and /apps; null when the run does not report unresolved types
     */
    void read(List<String> folders, Set<String> wanted, Set<String> projectTypes) throws RepositoryException, IOException {
        ContentData.State state = reading.data.state;
        for (String folder : folders) {
            if (!state.types.containsKey(folder)) {
                Map<String, Long> types = new TreeMap<String, Long>(partitions.types(folder, reading.startOf(folder)));
                if (types.size() >= MOST_TYPES) {
                    state.warnings.add("More than " + MOST_TYPES + " resource types are used under " + folder
                            + "; only the most frequent ones were looked up.");
                }
                state.types.put(folder, types);
            }
        }
        reading.data.checkpoint();
        refuseWhatCannotFit(folders, wanted);

        // a run that reads only what changed writes the records itself; the index is asked for what it cannot vouch for
        Set<String> only = null;
        if (wanted == null && reading.base != null && new IncrementalUsage(reading, reading.base).carry(folders)) {
            only = state.askedAgain;
        }
        Set<String> classified = new HashSet<String>();
        // a repeated stage has pages in its files that this attempt did not see, which count once as well
        boolean anyDone = false;
        for (String unit : state.done) {
            anyDone |= !unit.startsWith("INCREMENTAL|");
        }
        final boolean repeated = anyDone;
        for (final String folder : folders) {
            // a type written in more than one way is asked for once for each, and a page may hold it written both ways
            Map<String, Integer> spellings = new HashMap<String, Integer>();
            for (String written : state.types.get(folder).keySet()) {
                String normal = ComponentTypes.normalise(written);
                spellings.put(normal, Integer.valueOf(spellings.containsKey(normal) ? spellings.get(normal).intValue() + 1 : 1));
            }
            Map<String, Integer> notAskedYet = new HashMap<String, Integer>(spellings);
            Map<String, Set<String>> counted = new HashMap<String, Set<String>>();
            for (Map.Entry<String, Long> found : state.types.get(folder).entrySet()) {
                final String type = ComponentTypes.normalise(found.getKey());
                if (type.isEmpty() || (wanted != null && !wanted.contains(type))) {
                    continue;
                }
                state.queriedTypes.add(type);
                if (projectTypes != null && classified.add(type)) {
                    whereDefined(type, projectTypes);
                }
                // a page that turns up twice, in two spellings or in two parts of a split folder, counts once towards the
                // memory limit; the pages are only remembered where that can happen
                if (only != null && !only.contains(IncrementalUsage.key(folder, type))) {
                    notAskedYet.put(type, Integer.valueOf(notAskedYet.get(type).intValue() - 1));
                    continue;
                }
                final boolean several = spellings.get(type).intValue() > 1;
                final Set<String> seen = several ? counted.computeIfAbsent(type, k -> new HashSet<String>()) : new HashSet<String>();
                final boolean splitAlready = state.split.contains(partitions.unitOf(AuditQuery.NODES_OF_TYPE, folder, found.getKey()));
                final int splitBefore = state.split.size();
                final boolean[] restored = new boolean[1];
                partitions.search(AuditQuery.NODES_OF_TYPE, folder, found.getKey(), found.getValue(), state.done, state.split,
                        new Consumer<List<String>>() {
                            @Override
                            public void accept(List<String> paths) {
                                boolean counting = several || splitAlready || state.split.size() > splitBefore;
                                if (counting && repeated && !restored[0]) {
                                    restored[0] = true;
                                    try {
                                        seen.addAll(savedPages(folder, type));
                                    } catch (IOException e) {
                                        throw new java.io.UncheckedIOException(e);
                                    }
                                }
                                store(type, paths, counting ? seen : null);
                            }
                        });
                notAskedYet.put(type, Integer.valueOf(notAskedYet.get(type).intValue() - 1));
                if (notAskedYet.get(type).intValue() == 0) {
                    counted.remove(type);
                }
            }
        }
        reading.data.checkpoint();
    }

    /** Before any node is asked for: the facets already say whether the results would pass the limit of the run. */
    private void refuseWhatCannotFit(List<String> folders, Set<String> wanted) {
        String started = AuditQuery.NODES_OF_TYPE.name() + "|";
        for (String unit : reading.data.state.done) {
            if (unit.startsWith(started)) {
                return;
            }
        }
        long expected = reading.data.state.indexHits;
        for (String folder : folders) {
            for (Map.Entry<String, Long> found : reading.data.state.types.get(folder).entrySet()) {
                if (wanted == null || wanted.contains(ComponentTypes.normalise(found.getKey()))) {
                    expected += found.getValue().longValue();
                }
            }
        }
        if (expected > reading.limits.indexHits) {
            throw reading.tooManyHits(expected, largest(folders, expected));
        }
    }

    /**
     * Where most of the results are: the chosen folders that hold most, or, when one folder holds most of them, the sub-folders of
     * that one. The facets of the folders are known already; the sub-folders are asked for, as a hint only.
     */
    private List<String> largest(List<String> folders, long expected) {
        java.util.Map<String, Long> byFolder = new java.util.LinkedHashMap<String, Long>();
        for (String folder : folders) {
            long sum = 0;
            Map<String, Long> types = reading.data.state.types.get(folder);
            for (Long number : types == null ? Collections.<Long>emptyList() : types.values()) {
                sum += number.longValue();
            }
            byFolder.put(folder, Long.valueOf(sum));
        }
        String top = null;
        for (Map.Entry<String, Long> one : byFolder.entrySet()) {
            if (top == null || one.getValue().longValue() > byFolder.get(top).longValue()) {
                top = one.getKey();
            }
        }
        if (top != null && byFolder.get(top).longValue() * 2 > expected) {
            List<String> inside = partitions.largestBelow(top, reading.startOf(top), byFolder.get(top).longValue());
            if (!inside.isEmpty()) {
                return inside;
            }
        }
        List<String> named = new ArrayList<String>();
        List<Map.Entry<String, Long>> sorted = new ArrayList<Map.Entry<String, Long>>(byFolder.entrySet());
        Collections.sort(sorted, new java.util.Comparator<Map.Entry<String, Long>>() {
            @Override
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return b.getValue().compareTo(a.getValue());
            }
        });
        for (Map.Entry<String, Long> one : sorted.subList(0, Math.min(3, sorted.size()))) {
            named.add(one.getKey() + " (" + String.format(java.util.Locale.ENGLISH, "%,d", one.getValue()) + ")");
        }
        return named;
    }

    private void whereDefined(String type, Set<String> projectTypes) {
        if (projectTypes.contains(type) || ComponentTypes.isShipped(type) || type.contains("..")) {
            return;
        }
        reading.read();
        // as Sling maps a resource type to a path: sling:redirect lives in sling/redirect
        String path = ResourceUtil.resourceTypeToPath(type);
        if (reading.resolver.getResource("/libs/" + path) != null) {
            reading.data.state.platformTypes.add(type);
        } else if (reading.resolver.getResource("/apps/" + path) != null) {
            reading.data.state.otherAppTypes.add(type);
        }
    }

    /** The pages of this type under the folder that earlier attempts of the stage saved. */
    private Set<String> savedPages(final String folder, final String type) throws IOException {
        final Set<String> pages = new HashSet<String>();
        reading.data.each(StageData.USAGE, ContentData.Hit.class, new Consumer<ContentData.Hit>() {
            @Override
            public void accept(ContentData.Hit hit) {
                if (type.equals(hit.type) && (hit.page.equals(folder) || PathPolicy.isUnder(hit.page, folder))) {
                    pages.add(hit.page);
                }
            }
        });
        return pages;
    }

    /** @param seen the pages of this search that were counted already, while its folder is split; null when it is not */
    private void store(String type, List<String> paths, Set<String> seen) {
        Map<String, Integer> pages = new LinkedHashMap<String, Integer>();
        for (String path : paths) {
            String page = Reading.pageOf(path);
            if (page != null) {
                Integer before = pages.get(page);
                pages.put(page, Integer.valueOf(before == null ? 1 : before.intValue() + 1));
            }
        }
        int fresh = 0;
        for (String page : pages.keySet()) {
            fresh += seen == null || seen.add(page) ? 1 : 0;
        }
        reading.pagePairs(fresh);
        for (Map.Entry<String, Integer> page : pages.entrySet()) {
            reading.data.add(StageData.USAGE, new ContentData.Hit(page.getKey(), type, page.getValue().intValue()));
        }
    }
}
