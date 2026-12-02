package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.query.ContentSearch;
import com.dept.addons.core.common.run.RunBudget;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * What the readers of one content stage share: the repository, the request, the stage files, and the one place where every
 * read is counted, slowed down and checked against the limits of the run.
 */
final class Reading implements Throttle.Listener {

    static final String FRAGMENT_TREE = "/content/experience-fragments/";
    /** Far above what the other limits allow; it ends a walk that cannot end by itself. */
    private static final long MAX_READS = 20000000L;
    private static final Pattern CONTENT_NODE = Pattern.compile("/jcr:content(?=/|$)");

    final ResourceResolver resolver;
    final AuditRequest request;
    final AuditLimits limits;
    final StageData data;
    final ContentSearch search;
    final Scope scope;
    /** The earlier run this run takes the pages that did not change from; null when it reads everything. */
    ReadBase.Base base;

    private final BooleanSupplier stop;
    private final RunBudget budget;
    private final Throttle throttle;
    private final ContentStages.Environment environment;
    private final long deadline;
    private final Duration maxRunTime;
    private boolean listingPages;

    Reading(ResourceResolver resolver, AuditRequest request, AuditLimits limits, StageData data, BooleanSupplier stop,
            ContentStages.Environment environment, Duration maxRunTime, Duration remaining) {
        this.resolver = resolver;
        this.request = request;
        this.limits = limits;
        this.data = data;
        this.search = environment.search.apply(resolver);
        this.scope = new Scope(request);
        this.scope.searchAnyway(Samples.folders(data.state));
        this.stop = stop;
        this.environment = environment;
        this.maxRunTime = maxRunTime;
        long millis = Math.max(0L, remaining.toMillis());
        this.deadline = environment.nanoClock.getAsLong() + millis * 1000000L;
        // the throttle does the pausing, so the budget itself does not need to yield
        this.budget = new RunBudget(millis, MAX_READS, 0, 0, environment.nanoClock, environment.sleeper).stopWhen(stop);
        this.throttle = new Throttle(environment.pace, environment.server, environment.nanoClock, environment.sleeper, this);
    }

    /** One read of the repository: a page, a node. */
    void read() {
        budget.checkpoint();
        throttle.read();
    }

    /** One row of a query result. */
    void indexRow() {
        read();
        data.state.indexHits++;
        if (listingPages) {
            data.state.listingHits++;
        }
        if (data.state.indexHits > limits.indexHits) {
            throw tooManyHits();
        }
    }

    /**
     * Counts what is kept for the analysis before it is kept: (page, component type) pairs and the places that include an
     * Experience Fragment, together. A pair that two parts of a split folder hold is counted once by the caller.
     *
     * @throws EndRun if the run would keep more than it may
     */
    void pagePairs(int more) {
        if (data.state.pagePairs + more > limits.pagePairs) {
            throw new EndRun(Throttle.TOO_LARGE);
        }
        data.state.pagePairs += more;
    }

    /**
     * Starts the listing of the pages, which a repeated stage does again from its start: what an earlier attempt counted
     * while listing is taken off, so that it counts once.
     */
    void startListingPages() throws IOException {
        data.state.indexHits -= data.state.listingHits;
        data.state.listingHits = 0;
        data.checkpoint();
        listingPages = true;
    }

    void endListingPages() {
        listingPages = false;
    }

    EndRun tooManyHits() {
        return tooManyHits(0, java.util.Collections.<String>emptyList());
    }

    /**
     * @param all     how many search results the selection holds, when that is known; 0 otherwise
     * @param largest the folders that hold most of them, each with its number
     */
    EndRun tooManyHits(long all, List<String> largest) {
        StringBuilder text = new StringBuilder("Stopped: too large for one run (the selection holds more than "
                + String.format(Locale.ENGLISH, "%,d", Long.valueOf(limits.indexHits)) + " search results"
                + (all > 0 ? ", about " + String.format(Locale.ENGLISH, "%,d", Long.valueOf(all)) + " in all" : "")
                + "), choose fewer projects or smaller folders.");
        if (!largest.isEmpty()) {
            text.append(" The largest: ").append(String.join(", ", largest)).append('.');
        }
        return new EndRun(text.append(" Under Folders, open \"Large site?\" to leave a folder out, or to read a folder of generated pages as a sample.")
                .toString());
    }

    /** Looks at the stop button now, not only every few hundred reads. Called between two pieces of work. */
    void betweenBatches() {
        if (stop.getAsBoolean()) {
            budget.cancel();
            budget.checkpoint();
        }
    }

    @Override
    public void whileWaiting() {
        betweenBatches();
        if (environment.nanoClock.getAsLong() - deadline > 0) {
            throw new EndRun("Stopped: the run took longer than " + maxRunTime.toMinutes() + " minutes, waiting for the busy server.");
        }
    }

    @Override
    public void interrupted() {
        budget.cancel();
        budget.checkpoint();
    }

    @Override
    public void pauseStarted() {
        data.state.pauses++;
    }

    @Override
    public void paused(long millis) {
        data.state.millisPaused += millis;
    }

    /** The folders of the request that hold pages: the content folders, then the Experience Fragment folders. */
    List<String> folders() {
        List<String> folders = new ArrayList<String>(request.getContentRoots());
        folders.addAll(request.getExperienceFragmentRoots());
        return folders;
    }

    /** The roots of the searches for content: the chosen folders, and the pages that stand for the sampled folders. */
    List<String> readFolders() {
        List<String> folders = folders();
        folders.addAll(Samples.pages(data.state));
        return folders;
    }

    /** Where a search below this root starts. */
    String startOf(String root) {
        return Samples.startOf(data.state, root);
    }

    /** The page a content node belongs to: the path before {@code jcr:content}; null for a node that is not page content. */
    static String pageOf(String path) {
        Matcher content = CONTENT_NODE.matcher(path);
        return content.find() ? path.substring(0, content.start()) : null;
    }

    /** The Experience Fragment path a property value names, without query, fragment or {@code .html}; null for another value. */
    static String fragmentReference(String value) {
        if (value == null || !value.startsWith(FRAGMENT_TREE)) {
            return null;
        }
        int end = value.length();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        String path = value.substring(0, end);
        return path.endsWith(".html") ? path.substring(0, path.length() - ".html".length()) : path;
    }
}
