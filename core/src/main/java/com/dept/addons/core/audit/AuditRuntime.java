package com.dept.addons.core.audit;

import java.time.Duration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * How long a run may take, and so when a run that stopped reporting is considered lost; how fast it may read content, and
 * when it makes room for others; and for how long the results of a run are offered for reuse.
 */
@Component(service = AuditRuntime.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditRuntime.Config.class)
public class AuditRuntime {

    static final int DEFAULT_MINUTES = 120;
    static final int MIN_MINUTES = 10;
    static final int MAX_MINUTES = 720;
    private static final int GRACE_MINUTES = 60;
    static final int DEFAULT_READS_PER_SECOND = 500;
    static final int DEFAULT_LOAD_PERCENT = 90;
    static final int DEFAULT_HEAP_PERCENT = 85;
    static final int DEFAULT_PAUSE_SECONDS = 5;
    static final int DEFAULT_HEAP_PATIENCE_SECONDS = 300;
    static final int DEFAULT_FULL_READ_DAYS = 7;
    static final int MAX_FULL_READ_DAYS = 30;

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit run time",
            description = "Time limits of audit runs, how fast they read, and when they pause for a busy server.")
    public @interface Config {
        @AttributeDefinition(name = "Longest run (minutes)", description = "A run that takes longer fails. 10 to 720.")
        int maxRunMinutes() default DEFAULT_MINUTES;

        @AttributeDefinition(name = "Reads per second", description = "The most content a run reads in a second: index results, "
                + "pages and template nodes together. 10 to 5000.")
        int maxReadsPerSecond() default DEFAULT_READS_PER_SECOND;

        @AttributeDefinition(name = "Busy server: load (percent)", description = "A run pauses while the server's load average per "
                + "processor is above this. 100 means one waiting task per processor. 20 to 1000.")
        int maxLoadPercent() default DEFAULT_LOAD_PERCENT;

        @AttributeDefinition(name = "Busy server: memory (percent)", description = "A run pauses while more than this share of the "
                + "Java heap is in use. 50 to 95.")
        int maxHeapPercent() default DEFAULT_HEAP_PERCENT;

        @AttributeDefinition(name = "Pause (seconds)", description = "How long one pause lasts before the server is looked at again. "
                + "1 to 60.")
        int pauseSeconds() default DEFAULT_PAUSE_SECONDS;

        @AttributeDefinition(name = "Memory patience (seconds)", description = "A run whose pauses did not bring the memory use down "
                + "within this time fails as too large. 30 to 1800.")
        int heapPatienceSeconds() default DEFAULT_HEAP_PATIENCE_SECONDS;

        @AttributeDefinition(name = "Full read every (days)", description = "A run reads only the pages that changed since the "
                + "last run of the same folders and filters, and takes the rest from that run, until its last full read is this many "
                + "days old; then it reads everything again. The results are the same as after a full read. 0 means that every run "
                + "reads everything. 0 to 30.")
        int fullReadEveryDays() default DEFAULT_FULL_READ_DAYS;

        @AttributeDefinition(name = "Component uses per run", description = "The most (page, component) pairs one run keeps; a "
                + "run with more ends as too large. Lower it on an Author with little memory. Up to 500000; 0 means that most.")
        int maxPageComponentPairs() default AuditLimits.MAX_PAGE_PAIRS;

        @AttributeDefinition(name = "Search results per run", description = "The most search results one run reads (every node of "
                + "every component it looks up counts). A run whose folders hold more is refused before it reads anything. At the "
                + "default reading speed a million results take about half an hour of the longest run. 100000 to 2000000; the "
                + "default is 1000000.")
        int maxSearchResults() default (int) AuditLimits.DEFAULT_INDEX_HITS;
    }

    /** How fast a run reads, and when it pauses. Values outside the allowed ranges are cut to them. */
    public static final class Pace {

        public static final Pace DEFAULTS = new Pace(DEFAULT_READS_PER_SECOND, DEFAULT_LOAD_PERCENT, DEFAULT_HEAP_PERCENT,
                DEFAULT_PAUSE_SECONDS, DEFAULT_HEAP_PATIENCE_SECONDS);

        public final int readsPerSecond;
        /** The load average per processor above which a run pauses, 1.0 being one task per processor. */
        public final double maxLoad;
        /** The share of the heap in use above which a run pauses, 0 to 1. */
        public final double maxHeap;
        public final Duration pause;
        public final Duration heapPatience;
        /** The configured limit of (page, component type) pairs of a run; {@link AuditLimits} never lets it raise its own. */
        public final int pagePairs;
        /** The configured limit of search results of a run, within the range {@link AuditLimits} allows; 0 when none is set. */
        public final long searchResults;
        /** How old the last full read may be for a run to read only what changed; 0 for a run that always reads everything. */
        public final int fullReadEveryDays;

        private Pace(int readsPerSecond, int loadPercent, int heapPercent, int pauseSeconds, int patienceSeconds) {
            this.readsPerSecond = readsPerSecond;
            this.maxLoad = loadPercent / 100.0;
            this.maxHeap = heapPercent / 100.0;
            this.pause = Duration.ofSeconds(pauseSeconds);
            this.heapPatience = Duration.ofSeconds(patienceSeconds);
            this.pagePairs = AuditLimits.MAX_PAGE_PAIRS;
            this.searchResults = 0;
            this.fullReadEveryDays = 0;
        }

        private Pace(Pace other, int pagePairs, long searchResults, int fullReadEveryDays) {
            this.readsPerSecond = other.readsPerSecond;
            this.maxLoad = other.maxLoad;
            this.maxHeap = other.maxHeap;
            this.pause = other.pause;
            this.heapPatience = other.heapPatience;
            this.pagePairs = pagePairs;
            this.searchResults = searchResults;
            this.fullReadEveryDays = fullReadEveryDays;
        }

        /** This pace with another limit of pairs; zero or less, or more than the maximum, means the maximum. */
        public Pace withPagePairs(int limit) {
            return new Pace(this, AuditLimits.DEFAULTS.withPagePairs(limit).pagePairs, searchResults, fullReadEveryDays);
        }

        /** This pace with another limit of search results, cut to the allowed range; zero or less sets none. */
        public Pace withSearchResults(long limit) {
            return new Pace(this, pagePairs, limit <= 0 ? 0 : AuditLimits.DEFAULTS.withIndexHits(limit).indexHits, fullReadEveryDays);
        }

        /** This pace with how old the last full read may be for a run to read only what changed, cut to 0 to 30 days. */
        public Pace withFullReadEveryDays(int days) {
            return new Pace(this, pagePairs, searchResults, between(days, 0, MAX_FULL_READ_DAYS));
        }

        public static Pace of(int readsPerSecond, int loadPercent, int heapPercent, int pauseSeconds, int patienceSeconds) {
            return new Pace(between(readsPerSecond, 10, 5000), between(loadPercent, 20, 1000), between(heapPercent, 50, 95),
                    between(pauseSeconds, 1, 60), between(patienceSeconds, 30, 1800));
        }

        private static int between(int value, int lowest, int highest) {
            return Math.max(lowest, Math.min(value, highest));
        }
    }

    private volatile int minutes = DEFAULT_MINUTES;
    private volatile Pace pace = Pace.DEFAULTS;

    @Activate
    @Modified
    void activate(Config config) {
        minutes = Math.max(MIN_MINUTES, Math.min(config.maxRunMinutes(), MAX_MINUTES));
        pace = Pace.of(config.maxReadsPerSecond(), config.maxLoadPercent(), config.maxHeapPercent(), config.pauseSeconds(),
                config.heapPatienceSeconds()).withPagePairs(config.maxPageComponentPairs()).withSearchResults(config.maxSearchResults() <= 0 ? AuditLimits.DEFAULT_INDEX_HITS : config.maxSearchResults())
                .withFullReadEveryDays(config.fullReadEveryDays());
    }

    public Pace pace() {
        return pace;
    }

    public Duration maxRunTime() {
        return Duration.ofMinutes(minutes);
    }

    /** A lock or a run untouched for this long was left behind by something that died. */
    public Duration staleAfter() {
        return Duration.ofMinutes(minutes + (long) GRACE_MINUTES);
    }
}
