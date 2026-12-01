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
                + "\"pauseSeconds\":5,\"heapPatienceSeconds\":300,\"reuseDays\":7}", shipped);
        assertEquals(Duration.ofDays(7), runtime.reuseFreshness());
    }

    @Test
    void theFreshnessOfReuseStaysBetweenOneDayAndThirty() {
        Map<String, Object> config = new HashMap<String, Object>();
        config.put("reuseDays", 0);
        AuditRuntime runtime = context.registerInjectActivateService(new AuditRuntime(), config);
        assertEquals(Duration.ofDays(1), runtime.reuseFreshness());
        config.put("reuseDays", 365);
        runtime.activate(org.osgi.util.converter.Converters.standardConverter().convert(config).to(AuditRuntime.Config.class));
        assertEquals(Duration.ofDays(30), runtime.reuseFreshness());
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
}
