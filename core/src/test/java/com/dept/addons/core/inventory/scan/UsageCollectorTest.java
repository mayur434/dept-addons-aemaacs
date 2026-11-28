package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.ReplicationStatusProvider;
import com.dept.addons.core.inventory.settings.WhereUsedMode;
import org.apache.sling.api.resource.Resource;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class UsageCollectorTest {

    private static final String RT = "acme/components/content/hero";
    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);

    @BeforeEach
    void pages() {
        TestAem.registerReplicationStatus(context);
        page("/content/acme/home", "Home", "Activate");
        page("/content/acme/draft", "Draft", null);
        page("/content/acme/news", "News", "Activate");
        hit("/content/acme/home/jcr:content/root/a");
        hit("/content/acme/home/jcr:content/root/b"); // the same component twice on one page
        hit("/content/acme/draft/jcr:content/root/a");
        hit("/content/acme/news/jcr:content/root/a");
    }

    private void page(String path, String title, String action) {
        Map<String, Object> props = new HashMap<String, Object>();
        props.put("jcr:title", title);
        if (action != null) {
            props.put("cq:lastReplicationAction", action);
        }
        context.create().page(path, "/conf/acme/settings/wcm/templates/x", props);
    }

    private void hit(String path) {
        context.create().resource(path, "sling:resourceType", RT);
    }

    private UsageCollector.Usage lookup(WhereUsedMode mode, int cap) {
        Map<String, List<String>> hits = new HashMap<String, List<String>>();
        hits.put(RT, Arrays.asList("/content/acme/home/jcr:content/root/a", "/content/acme/home/jcr:content/root/b",
                "/content/acme/draft/jcr:content/root/a", "/content/acme/news/jcr:content/root/a"));
        TestAem.registerQueryHits(context, hits);
        return UsageCollector.lookup(context.resourceResolver(), context.pageManager(), null, Collections.singletonList("/content/acme"), RT, mode,
                cap, TestAem.unlimited());
    }

    @Test
    void publishedModeCountsEachActivatedPageOnce() {
        UsageCollector.Usage u = lookup(WhereUsedMode.PUBLISHED, 10);
        assertEquals(2, u.total, "home (twice on the page, counted once) and news; the draft is not activated");
        assertEquals(Arrays.asList("/content/acme/home", "/content/acme/news"), Arrays.asList(u.pages.get(0).path, u.pages.get(1).path));
        assertEquals("Home", u.pages.get(0).title);
    }

    @Test
    void theStatusOfAllPagesIsReadInOneBatchCallWhenAProviderIsGiven() {
        Map<String, List<String>> hits = new HashMap<String, List<String>>();
        hits.put(RT, Arrays.asList("/content/acme/home/jcr:content/root/a", "/content/acme/draft/jcr:content/root/a",
                "/content/acme/news/jcr:content/root/a"));
        TestAem.registerQueryHits(context, hits);
        final int[] calls = {0};
        final int[] sizes = {0};
        ReplicationStatusProvider provider = mock(ReplicationStatusProvider.class, invocation -> {
            if (!invocation.getMethod().getName().equals("getBatchReplicationStatus")) {
                return null;
            }
            calls[0]++;
            Map<String, ReplicationStatus> out = new HashMap<String, ReplicationStatus>();
            for (Object arg : invocation.getArguments()) {
                Resource r = (Resource) arg;
                sizes[0]++;
                ReplicationStatus st = mock(ReplicationStatus.class);
                String action = r.getChild("jcr:content") == null ? null : r.getChild("jcr:content").getValueMap().get("cq:lastReplicationAction", String.class);
                when(st.isActivated()).thenReturn("Activate".equals(action));
                out.put(r.getPath(), st);
            }
            return out;
        });
        UsageCollector.Usage u = UsageCollector.lookup(context.resourceResolver(), context.pageManager(), provider,
                Collections.singletonList("/content/acme"), RT, WhereUsedMode.PUBLISHED, 10, TestAem.unlimited());
        assertEquals(1, calls[0], "one call for all pages of the component");
        assertEquals(3, sizes[0]);
        assertEquals(2, u.total);
        assertEquals(Arrays.asList("/content/acme/home", "/content/acme/news"), Arrays.asList(u.pages.get(0).path, u.pages.get(1).path));
    }

    /**
     * Found on AEM 6.5 LTS: the provider's cached status reads from a session of an earlier run, which is closed, so a second
     * refresh failed with "This session has been closed". The pages are then read one by one and the answer is the same.
     */
    @Test
    void aStatusThatCannotBeReadFallsBackToReadingEachPage() {
        Map<String, List<String>> hits = new HashMap<String, List<String>>();
        hits.put(RT, Arrays.asList("/content/acme/home/jcr:content/root/a", "/content/acme/draft/jcr:content/root/a",
                "/content/acme/news/jcr:content/root/a"));
        TestAem.registerQueryHits(context, hits);
        ReplicationStatusProvider closed = mock(ReplicationStatusProvider.class, invocation -> {
            if (!invocation.getMethod().getName().equals("getBatchReplicationStatus")) {
                return null;
            }
            Map<String, ReplicationStatus> out = new HashMap<String, ReplicationStatus>();
            for (Object arg : invocation.getArguments()) {
                ReplicationStatus st = mock(ReplicationStatus.class);
                when(st.isActivated()).thenThrow(new IllegalStateException("This session has been closed"));
                out.put(((Resource) arg).getPath(), st);
            }
            return out;
        });
        UsageCollector.Usage u = UsageCollector.lookup(context.resourceResolver(), context.pageManager(), closed,
                Collections.singletonList("/content/acme"), RT, WhereUsedMode.PUBLISHED, 10, TestAem.unlimited());
        assertEquals(2, u.total, "the same answer as with a working provider: home and news");
        assertEquals(Arrays.asList("/content/acme/home", "/content/acme/news"), Arrays.asList(u.pages.get(0).path, u.pages.get(1).path));
    }

    @Test
    void aProviderThatFailsOutrightFallsBackToo() {
        Map<String, List<String>> hits = new HashMap<String, List<String>>();
        hits.put(RT, Arrays.asList("/content/acme/home/jcr:content/root/a", "/content/acme/draft/jcr:content/root/a"));
        TestAem.registerQueryHits(context, hits);
        ReplicationStatusProvider broken = mock(ReplicationStatusProvider.class, invocation -> {
            throw new IllegalStateException("This session has been closed");
        });
        UsageCollector.Usage u = UsageCollector.lookup(context.resourceResolver(), context.pageManager(), broken,
                Collections.singletonList("/content/acme"), RT, WhereUsedMode.PUBLISHED, 10, TestAem.unlimited());
        assertEquals(1, u.total, "only home is activated");
    }

    @Test
    void theBatchIsNotAskedForInAllMode() {
        Map<String, List<String>> hits = new HashMap<String, List<String>>();
        hits.put(RT, Arrays.asList("/content/acme/home/jcr:content/root/a"));
        TestAem.registerQueryHits(context, hits);
        ReplicationStatusProvider provider = mock(ReplicationStatusProvider.class);
        UsageCollector.Usage u = UsageCollector.lookup(context.resourceResolver(), context.pageManager(), provider,
                Collections.singletonList("/content/acme"), RT, WhereUsedMode.ALL, 10, TestAem.unlimited());
        assertEquals(1, u.total);
        org.mockito.Mockito.verifyNoInteractions(provider);
    }

    @Test
    void allModeCountsEveryPage() {
        assertEquals(3, lookup(WhereUsedMode.ALL, 10).total);
    }

    @Test
    void countsOnlyKeepsNoPageList() {
        UsageCollector.Usage u = lookup(WhereUsedMode.COUNTS_ONLY, 10);
        assertEquals(2, u.total);
        assertTrue(u.pages.isEmpty());
    }

    @Test
    void theListIsCappedButTheTotalIsNot() {
        UsageCollector.Usage u = lookup(WhereUsedMode.ALL, 1);
        assertEquals(3, u.total);
        assertEquals(1, u.pages.size());
        assertEquals("/content/acme/home", u.pages.get(0).path);
    }

    @Test
    void aHitOutsideAnyPageIsIgnored() {
        context.create().resource("/content/acme/loose/x", "sling:resourceType", RT);
        Map<String, List<String>> hits = new HashMap<String, List<String>>();
        hits.put(RT, Arrays.asList("/content/acme/loose/x"));
        TestAem.registerQueryHits(context, hits);
        UsageCollector.Usage u = UsageCollector.lookup(context.resourceResolver(), context.pageManager(), null,
                Collections.singletonList("/content/acme"), RT, WhereUsedMode.ALL, 10, TestAem.unlimited());
        assertEquals(0, u.total);
    }

    @Test
    void noHitsMeansUnused() {
        TestAem.registerQueryHits(context, new HashMap<String, List<String>>());
        assertEquals(0, UsageCollector.lookup(context.resourceResolver(), context.pageManager(), null, Collections.singletonList("/content/acme"),
                RT, WhereUsedMode.PUBLISHED, 10, TestAem.unlimited()).total);
    }

    @Test
    void theQueryNamesEveryRootAndBothSpellingsOfTheResourceType() {
        assertEquals("SELECT * FROM [nt:unstructured] AS s WHERE (ISDESCENDANTNODE(s, '/content/a') OR ISDESCENDANTNODE(s, '/content/b')) "
                + "AND (s.[sling:resourceType] = 'acme/c/hero' OR s.[sling:resourceType] = '/apps/acme/c/hero')",
                UsageCollector.statement(Arrays.asList("/content/a", "/content/b"), "acme/c/hero"));
    }

    @Test
    void quotesInAValueCannotBreakOutOfTheStatement() {
        String s = UsageCollector.statement(Collections.singletonList("/content/o'brien"), "a'b");
        assertTrue(s.contains("'/content/o''brien'"), s);
        assertTrue(s.contains("= 'a''b'") && s.contains("= '/apps/a''b'"), s);
    }
}
