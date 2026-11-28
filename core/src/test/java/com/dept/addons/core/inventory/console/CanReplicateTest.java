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

    /**
     * Found on AEM 6.5 LTS: the administrators group has every right on /conf/dept-addons, so a template update with publishing on was
     * allowed for a person who may not publish the library page, which the follow-up step publishes as the service user.
     */
    @Test
    void aTemplateUpdateThatPublishesNeedsTheRightForTheTemplateAndForThePage() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(session);
        doThrow(new ReplicationException("no permission")).when(replicator).checkPermission(session, ReplicationActionType.ACTIVATE, "/content/dept-addons");
        assertFalse(InventoryConsoleServlet.canPublishTemplateUpdate(replicator, caller, "/content/dept-addons"), "the template alone is not enough");
        verify(replicator).checkPermission(session, ReplicationActionType.ACTIVATE, "/conf/dept-addons/settings/wcm/templates/component-library");
    }

    @Test
    void aTemplateUpdateThatPublishesIsAllowedWithBothRights() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(session);
        assertTrue(InventoryConsoleServlet.canPublishTemplateUpdate(replicator, caller, "/content/dept-addons"));
    }

    @Test
    void aTemplateUpdateThatPublishesIsRefusedWithoutTheTemplateRight() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(session);
        doThrow(new ReplicationException("no permission")).when(replicator).checkPermission(session, ReplicationActionType.ACTIVATE, "/conf/dept-addons/settings/wcm/templates/component-library");
        assertFalse(InventoryConsoleServlet.canPublishTemplateUpdate(replicator, caller, "/content/dept-addons"));
    }

    @Test
    void notPermittedWithoutASession() throws Exception {
        when(caller.adaptTo(Session.class)).thenReturn(null);
        assertFalse(InventoryConsoleServlet.canReplicate(replicator, caller, "/content/x"));
        verify(replicator, never()).checkPermission(session, ReplicationActionType.ACTIVATE, "/content/x");
    }
}
