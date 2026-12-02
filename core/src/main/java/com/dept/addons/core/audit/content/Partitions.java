package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.query.AuditQuery;
import com.dept.addons.core.audit.query.ContentSearch;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;

/**
 * Runs a query so that no single execution reads more than a set number of rows: a folder with a larger result is split into
 * its sub-folders, and those again, as far as needed. A search below a folder leaves the folder itself out, so each child of a
 * split folder is looked at directly as well. The results of one part are handed on only when that part is complete.
 */
final class Partitions {

    /** The most sub-folders looked at to say which ones are largest. */
    private static final int LARGEST_LOOKED_AT = 100;

    private final Reading reading;
    /** Facet counts already asked for, by folder. */
    private final Map<String, Map<String, Long>> counted = new HashMap<String, Map<String, Long>>();

    Partitions(Reading reading) {
        this.reading = reading;
    }

    /**
     * @param value    the value of the query's binding, or null
     * @param done     parts that are finished and are skipped; finished parts are added
     * @param split    parts known to need splitting
     * @param results  gets the paths of one finished part
     * @param expected the number of results if the facets told, otherwise null
     */
    void search(AuditQuery query, String root, String value, Long expected, Set<String> done, Set<String> split,
            Consumer<List<String>> results) throws RepositoryException, IOException {
        part(query, root, reading.startOf(root), value, expected, done, split, results);
    }

    /** The name under which a finished or split part of this search is remembered. */
    String unitOf(AuditQuery query, String root, String value) {
        return query.name() + "|" + reading.startOf(root) + "|" + (value == null ? "" : value);
    }

    private void part(AuditQuery query, String root, String folder, String value, Long expected, Set<String> done, Set<String> split,
            Consumer<List<String>> results) throws RepositoryException, IOException {
        String unit = query.name() + "|" + folder + "|" + (value == null ? "" : value);
        if (done.contains(unit) || reading.scope.excludes(folder)) {
            return;
        }
        reading.betweenBatches();
        int most = reading.limits.queryRows;
        // a folder with a folder inside it that is not searched is never searched as a whole
        if (!split.contains(unit) && !reading.scope.hasSkippedBelow(folder) && (expected == null || expected.longValue() <= most)) {
            final List<String> found = new ArrayList<String>();
            boolean complete;
            try {
                complete = reading.search.find(query, root, folder, value, most, new Consumer<String>() {
                    @Override
                    public void accept(String path) {
                        reading.indexRow();
                        found.add(path);
                    }
                });
            } catch (ContentSearch.ReadLimitException e) {
                complete = false;
            }
            if (complete) {
                results.accept(found);
                finish(unit, done);
                return;
            }
        }
        split.add(unit);
        List<Resource> children = children(folder);
        String own = unit + "|children";
        if (!done.contains(own)) {
            List<String> matching = new ArrayList<String>();
            for (Resource child : children) {
                if (reading.scope.excludes(child.getPath())) {
                    continue;
                }
                reading.read();
                if (matches(query, child, value)) {
                    matching.add(child.getPath());
                }
            }
            results.accept(matching);
            finish(own, done);
        }
        for (Resource child : children) {
            if (reading.scope.excludes(child.getPath())) {
                continue;
            }
            Long below = null;
            if (query == AuditQuery.NODES_OF_TYPE) {
                Long count = types(root, child.getPath()).get(value);
                if (count == null) {
                    continue;
                }
                below = count;
            }
            part(query, root, child.getPath(), value, below, done, split, results);
        }
        finish(unit, done);
    }

    private void finish(String unit, Set<String> done) throws IOException {
        done.add(unit);
        reading.data.checkpointIfDue();
    }

    /**
     * The resource types below a folder with their numbers, from the facets; a folder too large for one query is added up from
     * its children.
     */
    Map<String, Long> types(String root, String folder) throws RepositoryException {
        Map<String, Long> known = counted.get(folder);
        if (known != null) {
            return known;
        }
        reading.betweenBatches();
        reading.read();
        Map<String, Long> types;
        if (reading.scope.excludes(folder)) {
            types = new LinkedHashMap<String, Long>();
        } else if (reading.scope.hasSkippedBelow(folder)) {
            // one search of the folder would read the folder that is not searched as well
            types = fromChildren(root, folder);
        } else {
            try {
                types = reading.search.resourceTypes(root, folder);
            } catch (ContentSearch.ReadLimitException e) {
                types = fromChildren(root, folder);
            }
        }
        counted.put(folder, types);
        return types;
    }

    /** The resource types below a folder, added up from its children. */
    private Map<String, Long> fromChildren(String root, String folder) throws RepositoryException {
        Map<String, Long> types = new LinkedHashMap<String, Long>();
        for (Resource child : children(folder)) {
            if (reading.scope.excludes(child.getPath())) {
                continue;
            }
            reading.read();
            if (isContent(child)) {
                count(types, child.getValueMap().get("sling:resourceType", String.class), 1L);
            }
            for (Map.Entry<String, Long> below : types(root, child.getPath()).entrySet()) {
                count(types, below.getKey(), below.getValue().longValue());
            }
        }
        return types;
    }

    /**
     * The sub-folders of a folder that hold most search results, largest first, as "/folder (1,200,000)", from the facets. Only a
     * few are named, and only those that hold at least a twentieth; a folder that cannot be counted is left out.
     */
    List<String> largestBelow(String root, String folder, long total) {
        List<Map.Entry<String, Long>> counted = new ArrayList<Map.Entry<String, Long>>();
        int looked = 0;
        for (Resource child : children(folder)) {
            if (++looked > LARGEST_LOOKED_AT) {
                break;
            }
            try {
                long sum = 0;
                for (Long number : types(root, child.getPath()).values()) {
                    sum += number.longValue();
                }
                if (sum * 20 >= total) {
                    counted.add(new java.util.AbstractMap.SimpleEntry<String, Long>(child.getPath(), Long.valueOf(sum)));
                }
            } catch (RepositoryException | RuntimeException e) {
                // it is only a hint
                continue;
            }
        }
        java.util.Collections.sort(counted, new java.util.Comparator<Map.Entry<String, Long>>() {
            @Override
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return b.getValue().compareTo(a.getValue());
            }
        });
        List<String> named = new ArrayList<String>();
        for (Map.Entry<String, Long> one : counted.subList(0, Math.min(3, counted.size()))) {
            named.add(one.getKey() + " (" + String.format(java.util.Locale.ENGLISH, "%,d", one.getValue()) + ")");
        }
        return named;
    }

    private static void count(Map<String, Long> types, String type, long more) {
        if (type != null) {
            Long before = types.get(type);
            types.put(type, Long.valueOf(more + (before == null ? 0L : before.longValue())));
        }
    }

    private List<Resource> children(String folder) {
        List<Resource> children = new ArrayList<Resource>();
        Resource resource = reading.resolver.getResource(folder);
        if (resource != null) {
            for (Resource child : resource.getChildren()) {
                // access control lists are not content
                if (!child.getName().startsWith("rep:")) {
                    children.add(child);
                }
            }
        }
        return children;
    }

    /** What the query itself would say about this one node. */
    private static boolean matches(AuditQuery query, Resource node, String value) {
        switch (query) {
            case PAGES:
                return "cq:Page".equals(node.getValueMap().get("jcr:primaryType", String.class));
            case NODES_OF_TYPE:
                return isContent(node) && value.equals(node.getValueMap().get("sling:resourceType", String.class));
            case PAGES_OF_TEMPLATE:
                return "cq:PageContent".equals(node.getValueMap().get("jcr:primaryType", String.class))
                        && value.equals(node.getValueMap().get("cq:template", String.class));
            case FRAGMENT_REFERENCES:
                return isContent(node) && node.getValueMap().containsKey("fragmentVariationPath");
            default:
                return false;
        }
    }

    private static boolean isContent(Resource node) {
        String type = node.getValueMap().get("jcr:primaryType", String.class);
        return "nt:unstructured".equals(type) || "cq:PageContent".equals(type);
    }
}
