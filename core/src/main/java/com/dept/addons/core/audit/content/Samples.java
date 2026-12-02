package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.query.AuditQuery;
import com.dept.addons.core.audit.query.ContentSearch;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;

/**
 * The folders of generated pages (thousands of pages made by code from one set of components) are not read page by page. Their
 * pages are counted, and the first few, in the order of their paths, are read like any other page and stand for the rest. What
 * the sample does not hold is not counted, and the run says so.
 */
final class Samples {

    /** How many pages of a folder are read. */
    static final int SIZE = 5;

    private Samples() {
    }

    /** Counts the pages of each folder read as a sample and picks its sample, once: a repeated stage finds it saved. */
    static void choose(Reading reading) throws RepositoryException, IOException {
        ContentData.State state = reading.data.state;
        boolean added = false;
        for (String folder : reading.request.getSampleFolders()) {
            if (state.samples.containsKey(folder)) {
                continue;
            }
            final SortedSet<String> pages = new TreeSet<String>();
            // a search below a folder leaves the folder itself out, and it may well be a page
            Resource self = reading.resolver.getResource(folder);
            if (isPage(self)) {
                pages.add(folder);
            }
            boolean complete;
            try {
                complete = reading.search.find(AuditQuery.PAGES, folder, folder, null, reading.limits.pages, new Consumer<String>() {
                    @Override
                    public void accept(String path) {
                        reading.indexRow();
                        pages.add(path);
                    }
                });
            } catch (ContentSearch.ReadLimitException e) {
                complete = false;
            }
            if (!complete) {
                throw new EndRun("Stopped: " + folder + " holds more than "
                        + String.format(Locale.ENGLISH, "%,d", Integer.valueOf(reading.limits.pages))
                        + " pages, which is more than one run may count. Choose smaller folders.");
            }
            ContentData.Sample sample = new ContentData.Sample();
            sample.pages = pages.size();
            for (String page : pages) {
                if (sample.read.size() >= SIZE) {
                    break;
                }
                sample.read.add(page);
                sample.folders.add(hasPages(reading.resolver.getResource(page)) ? page + "/jcr:content" : page);
            }
            state.samples.put(folder, sample);
            if (sample.pages > sample.read.size()) {
                state.warnings.add(String.format(Locale.ENGLISH, "%,d of the %,d pages in %s were not read. The first %d stand for "
                        + "them, so a component used there is counted on those pages only and its numbers are lower than the real "
                        + "ones.", Integer.valueOf(sample.pages - sample.read.size()), Integer.valueOf(sample.pages), folder,
                        Integer.valueOf(sample.read.size())));
            }
            added = true;
        }
        for (String folder : reading.request.getLeaveOutFolders()) {
            state.warnings.add(folder + " was left out. A component, template or Experience Fragment used only there shows as "
                    + "unused.");
        }
        reading.scope.searchAnyway(folders(state));
        if (added) {
            reading.data.checkpoint();
        }
    }

    /** The folders to search for the sampled pages: each page's own content, or the page and what is below it. */
    static List<String> folders(ContentData.State state) {
        List<String> folders = new ArrayList<String>();
        for (ContentData.Sample sample : state.samples.values()) {
            folders.addAll(sample.folders);
        }
        return folders;
    }

    /**
     * Where a search of this folder starts: the folder itself, or, for a sampled page that has pages below it, only its own
     * content. The page stays the root of the search, because only a root passes the checks of a query.
     */
    static String startOf(ContentData.State state, String root) {
        for (ContentData.Sample sample : state.samples.values()) {
            for (int i = 0; i < sample.read.size(); i++) {
                if (sample.read.get(i).equals(root)) {
                    return sample.folders.get(i);
                }
            }
        }
        return root;
    }

    /** The pages that stand for their folders. */
    static List<String> pages(ContentData.State state) {
        List<String> pages = new ArrayList<String>();
        for (ContentData.Sample sample : state.samples.values()) {
            pages.addAll(sample.read);
        }
        return pages;
    }

    private static boolean isPage(Resource resource) {
        return resource != null && "cq:Page".equals(resource.getValueMap().get("jcr:primaryType", String.class));
    }

    /** True when other pages are below this one, so searching below it would read them too. */
    private static boolean hasPages(Resource page) {
        if (page != null) {
            for (Resource child : page.getChildren()) {
                if (isPage(child)) {
                    return true;
                }
            }
        }
        return false;
    }
}
