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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
        file(SnapshotStore.MANIFEST);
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

    private Set<String> dataFiles(int n) {
        Set<String> names = new LinkedHashSet<String>();
        for (int i = 0; i < n; i++) {
            String name = String.format("detail-%02d.%016x.json", i % 100, i);
            file(name);
            names.add(name);
        }
        return names;
    }

    private static String[] arr(String... s) {
        return s;
    }

    @Test
    void publishSendsDataFirstThenThePageAndTheManifestLast() throws Exception {
        Set<String> names = dataFiles(2);
        service.publish(context.resourceResolver(), PAGE, names);
        InOrder order = inOrder(replicator);
        List<String> expected = new ArrayList<String>();
        for (String n : names) {
            expected.add(ROOT + "/" + n);
        }
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), aryEq(expected.toArray(new String[0])), isNull(ReplicationOptions.class));
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), aryEq(arr(PAGE)), isNull(ReplicationOptions.class));
        order.verify(replicator).replicate(session, ReplicationActionType.ACTIVATE, ROOT + "/" + SnapshotStore.MANIFEST);
    }

    @Test
    void manyFilesGoInBulkCallsOfAtMostOneHundredPaths() throws Exception {
        service.publish(context.resourceResolver(), PAGE, dataFiles(250));
        org.mockito.ArgumentCaptor<String[]> captor = org.mockito.ArgumentCaptor.forClass(String[].class);
        verify(replicator, org.mockito.Mockito.atLeastOnce()).replicate(eq(session), eq(ReplicationActionType.ACTIVATE), captor.capture(), isNull(ReplicationOptions.class));
        List<String[]> calls = captor.getAllValues();
        assertEquals(4, calls.size(), "100 + 100 + 50 data files, then the page");
        assertEquals(100, calls.get(0).length);
        assertEquals(100, calls.get(1).length);
        assertEquals(50, calls.get(2).length);
        assertEquals(1, calls.get(3).length);
    }

    @Test
    void whatIsAlreadyOnPublishIsNotSentAgainExceptTheManifest() throws Exception {
        Set<String> names = dataFiles(2);
        for (String n : names) {
            activated(ROOT + "/" + n, true);
        }
        activated(PAGE, true);
        service.publish(context.resourceResolver(), PAGE, names);
        verify(replicator, never()).replicate(any(Session.class), any(ReplicationActionType.class), any(String[].class), any());
        verify(replicator).replicate(session, ReplicationActionType.ACTIVATE, ROOT + "/" + SnapshotStore.MANIFEST);
    }

    @Test
    void aFileThatIsNotInTheRepositoryIsSkipped() throws Exception {
        List<String> done = service.publish(context.resourceResolver(), PAGE, new LinkedHashSet<String>(java.util.Arrays.asList("catalog.0123456789abcdef.json")));
        assertEquals(java.util.Arrays.asList(PAGE, ROOT + "/" + SnapshotStore.MANIFEST), done);
    }

    @Test
    void unpublishTakesTheManifestOffFirstThenThePageThenTheRest() throws Exception {
        Set<String> names = dataFiles(2);
        String manifest = ROOT + "/" + SnapshotStore.MANIFEST;
        activated(manifest, true);
        activated(PAGE, true);
        for (String n : names) {
            activated(ROOT + "/" + n, true);
        }
        List<String> done = service.unpublish(context.resourceResolver(), PAGE);
        assertEquals(manifest, done.get(0));
        assertEquals(PAGE, done.get(1));
        assertEquals(4, done.size());
        InOrder order = inOrder(replicator);
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.DEACTIVATE), aryEq(arr(manifest)), isNull(ReplicationOptions.class));
        order.verify(replicator).replicate(eq(session), eq(ReplicationActionType.DEACTIVATE), aryEq(arr(PAGE)), isNull(ReplicationOptions.class));
    }

    @Test
    void unpublishingWhatIsNotOnPublishDoesNothing() throws Exception {
        dataFiles(2);
        assertTrue(service.unpublish(context.resourceResolver(), PAGE).isEmpty());
        verify(replicator, never()).replicate(any(Session.class), any(ReplicationActionType.class), any(String[].class), any());
    }

    @Test
    void retiringTakesOnlyTheActivatedFilesOffPublishInOneCall() throws Exception {
        Set<String> names = dataFiles(3);
        List<String> paths = new ArrayList<String>();
        for (String n : names) {
            paths.add(ROOT + "/" + n);
        }
        activated(paths.get(0), true);
        activated(paths.get(2), true);
        service.retire(context.resourceResolver(), paths);
        verify(replicator).replicate(eq(session), eq(ReplicationActionType.DEACTIVATE), aryEq(arr(paths.get(0), paths.get(2))), isNull(ReplicationOptions.class));
    }
}
