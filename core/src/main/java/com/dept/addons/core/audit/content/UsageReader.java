package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.query.AuditQuery;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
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

        Set<String> classified = new HashSet<String>();
        for (String folder : folders) {
            for (Map.Entry<String, Long> found : state.types.get(folder).entrySet()) {
                final String type = ComponentTypes.normalise(found.getKey());
                if (type.isEmpty() || (wanted != null && !wanted.contains(type))) {
                    continue;
                }
                state.queriedTypes.add(type);
                if (projectTypes != null && classified.add(type)) {
                    whereDefined(type, projectTypes);
                }
                partitions.search(AuditQuery.NODES_OF_TYPE, folder, found.getKey(), found.getValue(), state.done, state.split,
                        new Consumer<List<String>>() {
                            @Override
                            public void accept(List<String> paths) {
                                store(type, paths);
                            }
                        });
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

    private void store(String type, List<String> paths) {
        Map<String, Integer> pages = new LinkedHashMap<String, Integer>();
        for (String path : paths) {
            String page = Reading.pageOf(path);
            if (page != null) {
                Integer before = pages.get(page);
                pages.put(page, Integer.valueOf(before == null ? 1 : before.intValue() + 1));
            }
        }
        reading.pagePairs(pages.size());
        for (Map.Entry<String, Integer> page : pages.entrySet()) {
            reading.data.add(StageData.USAGE, new ContentData.Hit(page.getKey(), type, page.getValue().intValue()));
        }
    }
}
