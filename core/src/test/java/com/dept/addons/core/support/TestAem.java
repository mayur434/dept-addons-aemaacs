package com.dept.addons.core.support;

import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.day.cq.dam.api.AssetManager;
import com.day.cq.replication.ReplicationStatus;
import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.components.Component;
import com.day.cq.wcm.api.components.ComponentManager;
import com.dept.addons.core.inventory.scan.RunBudget;
import io.wcm.testing.mock.aem.junit5.AemContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.jcr.Binary;
import javax.jcr.Node;
import javax.jcr.Session;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.jcr.MockJcr;
import org.apache.sling.testing.mock.jcr.MockQueryResult;

/**
 * What the AEM Mocks do not provide for the APIs the add-on uses, added with Mockito the way the AEM Mock documentation
 * suggests: {@code ComponentManager#getComponents()} (unsupported in the mock, real in AEM), the replication status of a page,
 * and the result of a query. Everything else in the tests is the mock's own implementation of the AEM API.
 */
public final class TestAem {

    private TestAem() {
    }

    /**
     * A resolver whose {@code ComponentManager} also answers {@code getComponents()} with every {@code cq:Component} under /apps
     * and /libs (the mock does not implement it; real AEM does). Everything else is the mock resolver itself. Call it again after
     * adding components.
     */
    public static ResourceResolver resolverWithComponentList(AemContext context) {
        ResourceResolver real = context.resourceResolver();
        ComponentManager realManager = real.adaptTo(ComponentManager.class);
        List<Component> all = new ArrayList<Component>();
        for (String root : new String[] {"/apps", "/libs"}) {
            collect(real.getResource(root), realManager, all);
        }
        ComponentManager manager = mock(ComponentManager.class, delegatesTo(realManager));
        doReturn(all).when(manager).getComponents(); // not when(...): that would call the unsupported real method
        ResourceResolver wrapper = mock(ResourceResolver.class, delegatesTo(real));
        doReturn(manager).when(wrapper).adaptTo(ComponentManager.class);
        return wrapper;
    }

    private static void collect(Resource r, ComponentManager real, List<Component> out) {
        if (r == null) {
            return;
        }
        if ("cq:Component".equals(r.getValueMap().get("jcr:primaryType", String.class))) {
            out.add(real.getComponent(r.getPath()));
        }
        for (Resource c : r.getChildren()) {
            collect(c, real, out);
        }
    }

    /** A page counts as activated when its {@code cq:lastReplicationAction} is {@code Activate}, as the real status reads it. */
    public static void registerReplicationStatus(AemContext context) {
        Function<Page, ReplicationStatus> status = page -> {
            ReplicationStatus s = mock(ReplicationStatus.class);
            when(s.isActivated()).thenReturn("Activate".equals(page.getProperties().get("cq:lastReplicationAction", String.class)));
            return s;
        };
        context.registerAdapter(Page.class, ReplicationStatus.class, status);
    }

    /**
     * Answers each query with the nodes registered for the resource type it asks about (found in the statement), and records
     * every statement. The mock does not evaluate JCR-SQL2; the statement's text is checked by its own test.
     */
    public static List<String> registerQueryHits(AemContext context, final Map<String, List<String>> hitPathsByResourceType) {
        final Session session = context.resourceResolver().adaptTo(Session.class);
        final List<String> statements = new ArrayList<String>();
        MockJcr.addQueryResultHandler(session, query -> {
            statements.add(query.getStatement());
            List<Node> nodes = new ArrayList<Node>();
            for (Map.Entry<String, List<String>> e : hitPathsByResourceType.entrySet()) {
                if (query.getStatement().contains("= '" + e.getKey() + "'")) {
                    for (String path : e.getValue()) {
                        try {
                            nodes.add(session.getNode(path));
                        } catch (javax.jcr.RepositoryException ex) {
                            throw new IllegalStateException("The test registered a hit that does not exist: " + path, ex);
                        }
                    }
                }
            }
            return new MockQueryResult(nodes);
        });
        return statements;
    }

    /**
     * A resolver whose {@code AssetManager} can create or update an asset from a {@code Binary} (the mock's own
     * {@code createOrUpdateAsset} is not implemented), by creating the asset the way the mock does. Everything else is the mock.
     */
    public static ResourceResolver resolverWithAssetWrites(AemContext context) {
        final ResourceResolver real = context.resourceResolver();
        AssetManager assets = mock(AssetManager.class);
        try {
            doAnswer(invocation -> {
                String path = invocation.getArgument(0);
                Binary binary = invocation.getArgument(1);
                String mimeType = invocation.getArgument(2);
                Resource existing = real.getResource(path);
                if (existing != null) {
                    real.delete(existing);
                }
                return context.create().asset(path, binary.getStream(), mimeType);
            }).when(assets).createOrUpdateAsset(any(String.class), any(Binary.class), any(String.class), anyBoolean());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        ResourceResolver wrapper = mock(ResourceResolver.class, delegatesTo(real));
        doReturn(assets).when(wrapper).adaptTo(AssetManager.class);
        return wrapper;
    }

    /** A budget that never stops and never sleeps. */
    public static RunBudget unlimited() {
        return new RunBudget(600_000, Long.MAX_VALUE, 0, 0, System::nanoTime, millis -> { });
    }
}
