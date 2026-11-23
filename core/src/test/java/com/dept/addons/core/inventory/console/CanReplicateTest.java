package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.day.cq.replication.ReplicationActionType;
import com.day.cq.replication.ReplicationException;
import com.day.cq.replication.Replicator;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.Test;

/** The permission check is the replication API's own; this checks how its answer is used. */
class CanReplicateTest {

    private final Replicator replicator = mock(Replicator.class);
    private final ResourceResolver caller = mock(ResourceResolver.class);
    private final Session session = mock(Session.class);

    @Test
    void permittedWhenTheReplicatorAcceptsTheActivation() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(session);
        assertTrue(InventoryConsoleServlet.canReplicate(replicator, caller, "/content/dept-addons"));
        verify(replicator).checkPermission(session, ReplicationActionType.ACTIVATE, "/content/dept-addons");
    }

    @Test
    void notPermittedWhenTheReplicatorRefuses() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(session);
        doThrow(new ReplicationException("no permission")).when(replicator).checkPermission(session, ReplicationActionType.ACTIVATE, "/content/x");
        assertFalse(InventoryConsoleServlet.canReplicate(replicator, caller, "/content/x"));
    }

    @Test
    void notPermittedWithoutASession() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(null);
        assertFalse(InventoryConsoleServlet.canReplicate(replicator, caller, "/content/x"));
        verify(replicator, never()).checkPermission(session, ReplicationActionType.ACTIVATE, "/content/x");
    }
}
