package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.day.cq.replication.ReplicationActionType;
import com.day.cq.replication.ReplicationOptions;
import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.Replicator;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.List;
import javax.jcr.Session;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;

@ExtendWith(AemContextExtension.class)
class PublishServiceTest {

    private static final String ROOT = SnapshotStore.ROOT;
    private static final String PAGE = "/content/dept-addons/component-library";
    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);
    private final Replicator replicator = mock(Replicator.class);
    private Session session;
    private PublishService service;

    @BeforeEach
    void setUp() {
        session = context.resourceResolver().adaptTo(Session.class);
        service = new PublishService(replicator);
        context.create().resource(PAGE);
        file(SnapshotStore.LIBRARY);
    }

    private String file(String name) {
        context.create().resource(ROOT + "/" + name, "jcr:primaryType", "dam:Asset");
        return ROOT + "/" + name;
    }

    private void activated(String path, boolean yes) {
        ReplicationStatus st = mock(ReplicationStatus.class);
        when(st.isActivated()).thenReturn(yes);
        when(replicator.getReplicationStatus(session, path)).thenReturn(st);
    }

    /** n usage files, as the store keeps them; returns their paths. */
    private List<String> usageFiles(int n) {
        List<String> paths = new ArrayList<String>();
        for (int i = 0; i < n; i++) {
            paths.add(file("usage-p" + i + ".json"));
        }
        return paths;
    }

    private static String[] arr(String... s) {
        return s;
    }

    @Test
    void publishSendsTheUsageFilesFirstThenThePageAndTheLibraryLast() throws Exception {
        List<String> usage = usageFiles(2);
        service.publish(context.resourceResolver(), PAGE);
        InOrder order = inOrder(replicator);
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), aryEq(usage.toArray(new String[0])), isNull(ReplicationOptions.class));
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), aryEq(arr(PAGE)), isNull(ReplicationOptions.class));
        order.verify(replicator).replicate(session, ReplicationActionType.ACTIVATE, ROOT + "/" + SnapshotStore.LIBRARY);
    }

    @Test
    void manyUsageFilesGoInBulkCallsOfAtMostOneHundredPaths() throws Exception {
        usageFiles(250);
        service.publish(context.resourceResolver(), PAGE);
        org.mockito.ArgumentCaptor<String[]> captor = org.mockito.ArgumentCaptor.forClass(String[].class);
        verify(replicator, org.mockito.Mockito.atLeastOnce()).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), captor.capture(), isNull(ReplicationOptions.class));
        List<String[]> calls = captor.getAllValues();
        assertEquals(4, calls.size(), "100 + 100 + 50 usage files, then the page");
        assertEquals(100, calls.get(0).length);
        assertEquals(100, calls.get(1).length);
        assertEquals(50, calls.get(2).length);
        assertEquals(1, calls.get(3).length);
    }

    @Test
    void theFilesAreOverwrittenByEveryRunSoTheyAreSentAgainEvenWhenActivated() throws Exception {
        List<String> usage = usageFiles(2);
        for (String p : usage) {
            activated(p, true);
        }
        activated(PAGE, true);
        activated(ROOT + "/" + SnapshotStore.LIBRARY, true);
        service.publish(context.resourceResolver(), PAGE);
        verify(replicator).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), aryEq(usage.toArray(new String[0])), isNull(ReplicationOptions.class));
        verify(replicator, never()).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), aryEq(arr(PAGE)), isNull(ReplicationOptions.class));
        verify(replicator).replicate(session, ReplicationActionType.ACTIVATE, ROOT + "/" + SnapshotStore.LIBRARY);
    }

    @Test
    void withoutUsageFilesOnlyThePageAndTheLibraryAreSent() throws Exception {
        List<String> done = service.publish(context.resourceResolver(), PAGE);
        assertEquals(java.util.Arrays.asList(PAGE, ROOT + "/" + SnapshotStore.LIBRARY), done);
    }

    @Test
    void unpublishTakesTheLibraryOffFirstThenThePageThenTheRest() throws Exception {
        List<String> usage = usageFiles(2);
        String library = ROOT + "/" + SnapshotStore.LIBRARY;
        activated(library, true);
        activated(PAGE, true);
        for (String p : usage) {
            activated(p, true);
        }
        List<String> done = service.unpublish(context.resourceResolver(), PAGE);
        assertEquals(library, done.get(0));
        assertEquals(PAGE, done.get(1));
        assertEquals(4, done.size());
        InOrder order = inOrder(replicator);
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.DEACTIVATE), aryEq(arr(library)), isNull(ReplicationOptions.class));
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.DEACTIVATE), aryEq(arr(PAGE)), isNull(ReplicationOptions.class));
    }

    @Test
    void unpublishingWhatIsNotOnPublishDoesNothing() throws Exception {
        usageFiles(2);
        assertTrue(service.unpublish(context.resourceResolver(), PAGE).isEmpty());
        verify(replicator, never()).replicate(any(Session.class), any(ReplicationActionType.class), any(String[].class), any());
    }

    @Test
    void retiringTakesOnlyTheActivatedFilesOffPublishInOneCall() throws Exception {
        List<String> paths = usageFiles(3);
        activated(paths.get(0), true);
        activated(paths.get(2), true);
        service.retire(context.resourceResolver(), paths);
        verify(replicator).replicate(eq(session), eq(ReplicationActionType.DEACTIVATE), aryEq(arr(paths.get(0), paths.get(2))), isNull(ReplicationOptions.class));
    }
}
