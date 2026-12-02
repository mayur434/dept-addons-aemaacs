package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.common.validation.PathPolicy;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.jcr.Node;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The usage of a run that reads only what changed. Which component types are used on which pages is not asked of the index
 * again, which is the most a run reads. Instead:
 * <ol>
 * <li>the pages are read as always, and a page counts as changed when it is new or its modification date is not the one the
 * earlier run saw;</li>
 * <li>of a page that did not change, the earlier run's records are taken over; of a changed page, the nodes under its content
 * are looked at and counted by type, as the index would count them;</li>
 * <li>the numbers the index gives for each folder and type (cheap: they are asked for in any case) must have moved by exactly as
 * much as the records did. Where they did not, something changed that the pages did not show (content installed from a package
 * with its old dates, a script): that folder and type are asked for in full, as a run that reads everything would.</li>
 * </ol>
 * So the result is the one a full read gives, but for a change that moves a component from one page to another without
 * touching the dates of either, or changes the count by nothing on the whole; the next full read picks that up. A run that
 * finds that more than a fifth of the pages changed reads everything: looking at those pages would cost as much.
 */
final class IncrementalUsage {

    private static final Logger LOG = LoggerFactory.getLogger(IncrementalUsage.class);

    /** The parts of the work that are finished, as remembered in the checkpoint. */
    static final String DECIDED = "INCREMENTAL|decided";
    static final String CARRIED = "INCREMENTAL|carried";

    /** More changed pages than this, or than this share of all pages, and the run reads everything. */
    static final int MOST_CHANGED_PAGES = 5000;
    static final int ALWAYS_FINE = 50;
    static final int CHANGED_ONE_IN = 5;

    private final Reading reading;
    private final ReadBase.Base base;

    IncrementalUsage(Reading reading, ReadBase.Base base) {
        this.reading = reading;
        this.base = base;
    }

    /** The key of a folder and a normalised resource type. */
    static String key(String folder, String type) {
        return folder + "|" + type;
    }

    /**
     * Writes the usage records of this run from the earlier run's and from the pages that changed, once the facets of the
     * folders are known. A repeated stage goes on where it was.
     *
     * @return false when the run is to read everything; true when the records are written, except for the folders and types
     *         in {@code state.askedAgain}, which the caller asks the index for
     */
    boolean carry(List<String> folders) throws IOException, RepositoryException {
        ContentData.State state = reading.data.state;
        Plan plan = null;
        if (!state.done.contains(DECIDED)) {
            plan = plan(folders);
            if (plan == null) {
                state.baseRun = "";
                state.fullReadAt = "";
            } else {
                state.pagesReread = plan.changed.size();
                state.pagesCarried = plan.pagesNow - plan.changed.size();
                state.askedAgain.addAll(plan.askAgain);
            }
            state.done.add(DECIDED);
            reading.data.checkpoint();
        }
        if (state.baseRun.isEmpty()) {
            return false;
        }
        if (!state.done.contains(CARRIED)) {
            if (plan == null) {
                // the stage was repeated after deciding: the pages are the same, so are the pages that changed
                plan = plan(folders);
                if (plan == null) {
                    throw new IOException("The earlier run's data is no longer there");
                }
            }
            write(plan, folders);
        }
        return true;
    }

    /** What is carried over and what is read again. */
    private static final class Plan {
        int pagesNow;
        final Set<String> changed = new TreeSet<String>();
        /** Page to type to number of nodes, for the pages that changed. */
        final Map<String, Map<String, Integer>> fresh = new TreeMap<String, Map<String, Integer>>();
        final Set<String> gone = new HashSet<String>();
        final Set<String> askAgain = new LinkedHashSet<String>();
    }

    /** @return null when the run is to read everything */
    private Plan plan(List<String> folders) throws IOException, RepositoryException {
        final ContentData.State state = reading.data.state;
        final Map<String, String> now = new HashMap<String, String>();
        reading.data.each(StageData.PAGES, ContentData.Page.class, page -> now.put(page.path, page.lastModified));
        final Map<String, String> before = new HashMap<String, String>();
        if (!RunFiles.readLines(reading.resolver, base.runId, ReadBase.PAGES, ContentData.Page.class,
                page -> before.put(page.path, page.lastModified))) {
            return null;
        }
        for (String folder : folders) {
            if (!base.state.types.containsKey(folder) || !state.types.containsKey(folder)) {
                return null;
            }
        }
        Plan plan = new Plan();
        plan.pagesNow = now.size();
        for (Map.Entry<String, String> page : now.entrySet()) {
            String earlier = before.get(page.getKey());
            if (earlier == null || page.getValue().isEmpty() || !page.getValue().equals(earlier)) {
                plan.changed.add(page.getKey());
            }
        }
        for (String page : before.keySet()) {
            if (!now.containsKey(page)) {
                plan.gone.add(page);
            }
        }
        if (plan.changed.size() > MOST_CHANGED_PAGES || plan.changed.size() > Math.max(ALWAYS_FINE, now.size() / CHANGED_ONE_IN)) {
            LOG.info("Audit run: {} of {} pages changed since run {}; everything is read again", Integer.valueOf(plan.changed.size()),
                    Integer.valueOf(now.size()), base.runId);
            return null;
        }

        // the numbers of nodes by folder and type: before, now, and what the records add up to
        Map<String, Long> factsBefore = facets(base.state.types, folders);
        Map<String, Long> factsNow = facets(state.types, folders);
        final Map<String, Long> hitsBefore = new HashMap<String, Long>();
        final Map<String, Long> hitsKept = new HashMap<String, Long>();
        final List<String> all = folders;
        final Plan p = plan;
        final Set<String> nowPages = now.keySet();
        if (!RunFiles.readLines(reading.resolver, base.runId, ReadBase.HITS, ContentData.Hit.class, hit -> {
            String folder = folderOf(hit.page, all);
            if (folder == null) {
                return;
            }
            String key = key(folder, hit.type);
            add(hitsBefore, key, hit.count);
            if (isCarried(hit.page, p, nowPages)) {
                add(hitsKept, key, hit.count);
            }
        })) {
            return null;
        }
        Map<String, Long> hitsFresh = new HashMap<String, Long>();
        for (String page : plan.changed) {
            String folder = folderOf(page, folders);
            if (folder == null) {
                continue;
            }
            Map<String, Integer> counted = count(page, accepted(folder));
            if (!counted.isEmpty()) {
                plan.fresh.put(page, counted);
            }
            for (Map.Entry<String, Integer> type : counted.entrySet()) {
                add(hitsFresh, key(folder, type.getKey()), type.getValue().intValue());
            }
        }
        Set<String> keys = new LinkedHashSet<String>(factsNow.keySet());
        keys.addAll(factsBefore.keySet());
        keys.addAll(hitsBefore.keySet());
        for (String key : keys) {
            long index = get(factsNow, key) - get(factsBefore, key);
            long records = get(hitsKept, key) + get(hitsFresh, key) - get(hitsBefore, key);
            if (index != records) {
                plan.askAgain.add(key);
            }
        }
        if (!plan.askAgain.isEmpty()) {
            LOG.info("Audit run: the index and the earlier data do not agree for {} folder and type pairs; they are read in full",
                    Integer.valueOf(plan.askAgain.size()));
        }
        return plan;
    }

    /** A record of the earlier run stays when its page did not change; it goes when its page is gone. */
    private static boolean isCarried(String page, Plan plan, Set<String> nowPages) {
        if (plan.changed.contains(page)) {
            return false;
        }
        // not a page of this run's folders, nor of the earlier run's (the content of something else): nothing says it changed
        return nowPages.contains(page) || !plan.gone.contains(page);
    }

    private void write(Plan plan, List<String> folders) throws IOException {
        final ContentData.State state = reading.data.state;
        // nothing of an earlier attempt of this part stays; the usage is the first that counts pairs
        state.parts.remove(StageData.USAGE);
        state.pagePairs = 0;
        final Plan p = plan;
        final List<String> all = folders;
        final Set<String> nowPages = new HashSet<String>();
        reading.data.each(StageData.PAGES, ContentData.Page.class, page -> nowPages.add(page.path));
        RunFiles.readLines(reading.resolver, base.runId, ReadBase.HITS, ContentData.Hit.class, hit -> {
            String folder = folderOf(hit.page, all);
            if (folder != null && isCarried(hit.page, p, nowPages) && !state.askedAgain.contains(key(folder, hit.type))) {
                reading.pagePairs(1);
                reading.data.add(StageData.USAGE, hit);
                try {
                    reading.data.checkpointIfDue();
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                reading.betweenBatches();
            }
        });
        for (Map.Entry<String, Map<String, Integer>> page : plan.fresh.entrySet()) {
            String folder = folderOf(page.getKey(), folders);
            for (Map.Entry<String, Integer> type : page.getValue().entrySet()) {
                if (!state.askedAgain.contains(key(folder, type.getKey()))) {
                    reading.pagePairs(1);
                    reading.data.add(StageData.USAGE, new ContentData.Hit(page.getKey(), type.getKey(), type.getValue().intValue()));
                }
            }
            reading.data.checkpointIfDue();
            reading.betweenBatches();
        }
        state.done.add(CARRIED);
        reading.data.checkpoint();
    }

    /** The normalised resource types the index counted under a folder: what a run that reads everything asks for. */
    private Set<String> accepted(String folder) {
        Set<String> types = new HashSet<String>();
        for (String written : reading.data.state.types.get(folder).keySet()) {
            String type = ComponentTypes.normalise(written);
            if (!type.isEmpty()) {
                types.add(type);
            }
        }
        return types;
    }

    /** Folder and normalised type to the number of nodes the index counted. */
    private static Map<String, Long> facets(Map<String, Map<String, Long>> types, List<String> folders) {
        Map<String, Long> sums = new HashMap<String, Long>();
        for (String folder : folders) {
            for (Map.Entry<String, Long> found : types.get(folder).entrySet()) {
                String type = ComponentTypes.normalise(found.getKey());
                if (!type.isEmpty()) {
                    add(sums, key(folder, type), found.getValue().longValue());
                }
            }
        }
        return sums;
    }

    /**
     * The nodes under the content of one page by resource type, as the index counts them: the content node itself and everything
     * below it that is of a node type the index covers, whose type is one the index found.
     */
    private Map<String, Integer> count(String page, Set<String> accepted) throws RepositoryException {
        Map<String, Integer> counted = new TreeMap<String, Integer>();
        reading.read();
        Resource content = reading.resolver.getResource(page + "/jcr:content");
        if (content != null) {
            walk(content, accepted, counted);
        }
        return counted;
    }

    private void walk(Resource node, Set<String> accepted, Map<String, Integer> counted) throws RepositoryException {
        reading.betweenBatches();
        reading.read();
        if (isIndexed(node)) {
            String written = node.getValueMap().get("sling:resourceType", String.class);
            String type = written == null ? "" : ComponentTypes.normalise(written);
            if (accepted.contains(type)) {
                Integer before = counted.get(type);
                counted.put(type, Integer.valueOf(before == null ? 1 : before.intValue() + 1));
            }
        }
        for (Resource child : node.getChildren()) {
            // access control lists are not content
            if (!child.getName().startsWith("rep:")) {
                walk(child, accepted, counted);
            }
        }
    }

    /** What the audit index covers: nodes of the type {@code nt:unstructured}, with the types that extend it. */
    private static boolean isIndexed(Resource node) throws RepositoryException {
        String primary = node.getValueMap().get("jcr:primaryType", String.class);
        if ("nt:unstructured".equals(primary) || "cq:PageContent".equals(primary)) {
            return true;
        }
        Node jcr = node.adaptTo(Node.class);
        return jcr != null && jcr.isNodeType("nt:unstructured");
    }

    /** The folder of the request that holds this page, or null. */
    static String folderOf(String page, List<String> folders) {
        for (String folder : folders) {
            if (page.equals(folder) || PathPolicy.isUnder(page, folder)) {
                return folder;
            }
        }
        return null;
    }

    private static void add(Map<String, Long> sums, String key, long more) {
        Long before = sums.get(key);
        sums.put(key, Long.valueOf(more + (before == null ? 0L : before.longValue())));
    }

    private static long get(Map<String, Long> sums, String key) {
        Long value = sums.get(key);
        return value == null ? 0L : value.longValue();
    }
}
