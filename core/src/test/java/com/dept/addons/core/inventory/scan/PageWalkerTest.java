package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class PageWalkerTest {

    private static RunBudget unlimited() {
        return new RunBudget(600_000, Long.MAX_VALUE, 0, 0, new java.util.function.LongSupplier() {
            @Override
            public long getAsLong() {
                return System.nanoTime();
            }
        }, new RunBudget.Sleeper() {
            @Override
            public void sleep(long millis) {
            }
        });
    }

    private static final class Collector implements PageWalker.Visitor {
        final Map<String, Set<String>> types = new HashMap<String, Set<String>>();
        final Map<String, PageInfo> infos = new HashMap<String, PageInfo>();
        final List<String> order = new ArrayList<String>();

        @Override
        public void page(PageInfo page, Set<String> resourceTypes) {
            types.put(page.path, new HashSet<String>(resourceTypes));
            infos.put(page.path, page);
            order.add(page.path);
        }
    }

    @Test
    void reportsEachPageWithTheDistinctResourceTypesInsideIt() {
        MemNode home = MemNode.page("/content/acme/en", "Home", "Activate")
                .component("hero", "acme/components/hero").component("hero2", "acme/components/hero")
                .component("text", "acme/components/text");
        MemNode root = new MemNode("/content/acme", "cq:Page").add(new MemNode("/content/acme/jcr:content", "cq:PageContent")).add(home);
        Collector c = new Collector();
        assertEquals(2, PageWalker.walk(root, unlimited(), c));
        assertEquals(new HashSet<String>(java.util.Arrays.asList("acme/components/hero", "acme/components/text")), c.types.get("/content/acme/en"));
        assertEquals("Home", c.infos.get("/content/acme/en").title);
    }

    @Test
    void findsNestedComponentsAtAnyDepthInsideTheContent() {
        MemNode page = MemNode.page("/content/acme/en", "Home", null);
        MemNode container = new MemNode("/content/acme/en/jcr:content/root", "nt:unstructured").prop("sling:resourceType", "acme/components/container");
        MemNode inner = new MemNode("/content/acme/en/jcr:content/root/col", "nt:unstructured").prop("sling:resourceType", "acme/components/column");
        MemNode deep = new MemNode("/content/acme/en/jcr:content/root/col/x", "nt:unstructured").prop("sling:resourceType", "acme/components/deep");
        inner.add(deep);
        container.add(inner);
        ((MemNode) page.child("jcr:content")).add(container);
        Collector c = new Collector();
        PageWalker.walk(page, unlimited(), c);
        assertEquals(3, c.types.get("/content/acme/en").size());
    }

    @Test
    void publishedMeansTheLastReplicationActionIsActivate() {
        MemNode root = new MemNode("/content/acme", "sling:Folder")
                .add(MemNode.page("/content/acme/a", "A", "Activate"))
                .add(MemNode.page("/content/acme/b", "B", "Deactivate"))
                .add(MemNode.page("/content/acme/c", "C", null));
        MemNode specific = MemNode.page("/content/acme/d", "D", "Deactivate");
        ((MemNode) specific.child("jcr:content")).prop("cq:lastReplicationAction_publish", "Activate");
        root.add(specific);
        Collector c = new Collector();
        PageWalker.walk(root, unlimited(), c);
        assertTrue(c.infos.get("/content/acme/a").published);
        assertFalse(c.infos.get("/content/acme/b").published);
        assertFalse(c.infos.get("/content/acme/c").published);
        assertTrue(c.infos.get("/content/acme/d").published, "the publish-specific property wins over the generic one");
    }

    @Test
    void foldersAreEnteredButAssetsAndOtherNodesAreNot() {
        MemNode root = new MemNode("/content/acme", "sling:OrderedFolder")
                .add(new MemNode("/content/acme/f", "nt:folder").add(MemNode.page("/content/acme/f/p", "P", "Activate")))
                .add(new MemNode("/content/acme/asset", "dam:Asset").add(MemNode.page("/content/acme/asset/hidden", "H", "Activate")))
                .add(new MemNode("/content/acme/rep:policy", "rep:ACL"));
        Collector c = new Collector();
        assertEquals(1, PageWalker.walk(root, unlimited(), c));
        assertEquals(java.util.Collections.singletonList("/content/acme/f/p"), c.order);
    }

    @Test
    void aPageWithoutContentIsStillReported() {
        Collector c = new Collector();
        PageWalker.walk(new MemNode("/content/acme/x", "cq:Page"), unlimited(), c);
        assertTrue(c.types.get("/content/acme/x").isEmpty());
        assertFalse(c.infos.get("/content/acme/x").published);
    }

    @Test
    void aVeryDeepTreeDoesNotOverflowTheStack() {
        MemNode top = new MemNode("/content/a", "cq:Page");
        MemNode cur = top;
        for (int i = 0; i < 20000; i++) {
            MemNode next = new MemNode(cur.path() + "/p", "cq:Page");
            cur.add(next);
            cur = next;
        }
        Collector c = new Collector();
        assertEquals(20001, PageWalker.walk(top, unlimited(), c));
    }

    @Test
    void everyNodeCostsOneCheckpointSoTheBudgetSeesTheRealWork() {
        MemNode root = new MemNode("/content/acme", "sling:Folder");
        for (int i = 0; i < 100; i++) {
            MemNode p = MemNode.page("/content/acme/p" + i, "P", "Activate");
            for (int k = 0; k < 9; k++) {
                p.component("c" + k, "acme/components/c" + k);
            }
            root.add(p);
        }
        RunBudget b = unlimited();
        PageWalker.walk(root, b, new Collector());
        // 1 folder + 100 pages + 100 jcr:content + 900 components
        assertEquals(1101, b.visited());
    }

    @Test
    void aBudgetStopEndsTheWalkAtOnce() {
        MemNode root = new MemNode("/content/acme", "sling:Folder");
        for (int i = 0; i < 50; i++) {
            root.add(MemNode.page("/content/acme/p" + i, "P", "Activate"));
        }
        final RunBudget b = new RunBudget(600_000, 30, 0, 0, new java.util.function.LongSupplier() {
            @Override
            public long getAsLong() {
                return 0;
            }
        }, new RunBudget.Sleeper() {
            @Override
            public void sleep(long millis) {
            }
        });
        final Collector c = new Collector();
        final MemNode r = root;
        assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                PageWalker.walk(r, b, c);
            }
        });
        assertTrue(c.order.size() < 50);
    }

    @Test
    void eachNodesChildrenAreAskedForOnlyOnce() {
        MemNode page = MemNode.page("/content/acme/en", "Home", "Activate").component("a", "acme/components/a");
        PageWalker.walk(page, unlimited(), new Collector());
        assertEquals(1, page.childrenCalls);
    }
}
