package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditRuntimeTest {

    private final AemContext context = new AemContext();

    @Test
    void theDefaultPaceIsTheOneThatShips() throws Exception {
        AuditRuntime runtime = context.registerInjectActivateService(new AuditRuntime());
        AuditRuntime.Pace pace = runtime.pace();
        assertEquals(500, pace.readsPerSecond);
        assertEquals(0.9, pace.maxLoad, 0.0001);
        assertEquals(0.85, pace.maxHeap, 0.0001);
        assertEquals(Duration.ofSeconds(5), pace.pause);
        assertEquals(Duration.ofMinutes(5), pace.heapPatience);
        assertEquals(AuditLimits.MAX_PAGE_PAIRS, pace.pagePairs);
        String shipped = new String(Files.readAllBytes(Paths.get("../ui.config/src/main/content/jcr_root/apps/dept-addons/osgiconfig/"
                + "config.author/com.dept.addons.core.audit.AuditRuntime.cfg.json")), "UTF-8").replaceAll("\\s", "");
        assertEquals("{\"maxRunMinutes\":120,\"maxReadsPerSecond\":500,\"maxLoadPercent\":90,\"maxHeapPercent\":85,"
                + "\"pauseSeconds\":5,\"heapPatienceSeconds\":300,\"fullReadEveryDays\":7}", shipped);
        assertEquals(7, runtime.pace().fullReadEveryDays);
    }

    @Test
    void theAgeOfTheLastFullReadStaysBetweenZeroAndThirtyDays() {
        Map<String, Object> config = new HashMap<String, Object>();
        config.put("fullReadEveryDays", -3);
        AuditRuntime runtime = context.registerInjectActivateService(new AuditRuntime(), config);
        // 0 means that every run reads everything
        assertEquals(0, runtime.pace().fullReadEveryDays);
        config.put("fullReadEveryDays", 365);
        runtime.activate(org.osgi.util.converter.Converters.standardConverter().convert(config).to(AuditRuntime.Config.class));
        assertEquals(30, runtime.pace().fullReadEveryDays);
    }

    @Test
    void valuesOutsideTheAllowedRangesAreCutToThem() {
        Map<String, Object> config = new HashMap<String, Object>();
        config.put("maxReadsPerSecond", 1000000);
        config.put("maxLoadPercent", 0);
        config.put("maxHeapPercent", 100);
        config.put("pauseSeconds", 0);
        config.put("heapPatienceSeconds", 100000);
        config.put("maxPageComponentPairs", Integer.MAX_VALUE);
        AuditRuntime.Pace pace = context.registerInjectActivateService(new AuditRuntime(), config).pace();
        assertEquals(5000, pace.readsPerSecond);
        assertEquals(0.2, pace.maxLoad, 0.0001);
        assertEquals(0.95, pace.maxHeap, 0.0001);
        assertEquals(Duration.ofSeconds(1), pace.pause);
        assertEquals(Duration.ofMinutes(30), pace.heapPatience);
        assertEquals(AuditLimits.MAX_PAGE_PAIRS, pace.pagePairs);
    }

    @Test
    void theLimitOfPairsCanBeLoweredByConfiguration() {
        Map<String, Object> config = new HashMap<String, Object>();
        config.put("maxPageComponentPairs", 100000);
        assertEquals(100000, context.registerInjectActivateService(new AuditRuntime(), config).pace().pagePairs);
    }

    private long searchResults(Object configured) {
        Map<String, Object> config = new HashMap<String, Object>();
        if (configured != null) {
            config.put("maxSearchResults", configured);
        }
        return context.registerInjectActivateService(new AuditRuntime(), config).pace().searchResults;
    }

    @Test
    void theSearchResultsOfARunAreAMillionUnlessConfiguredAndNeverAboveTwoMillion() {
        assertEquals(1000000L, searchResults(null));
        assertEquals(1500000L, searchResults(1500000));
        assertEquals(2000000L, searchResults(2000000));
        assertEquals(AuditLimits.MAX_INDEX_HITS, searchResults(Integer.MAX_VALUE));
        assertEquals(AuditLimits.MIN_INDEX_HITS, searchResults(50));
        assertEquals(1000000L, searchResults(0), "none means the default");
    }

    @Test
    void theShippedConfigurationLeavesTheSearchResultsAtTheDefault() throws Exception {
        String shipped = new String(Files.readAllBytes(Paths.get("../ui.config/src/main/content/jcr_root/apps/dept-addons/osgiconfig/"
                + "config.author/com.dept.addons.core.audit.AuditRuntime.cfg.json")), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(false, shipped.contains("maxSearchResults"), "production keeps the code's default of a million");
    }
}
