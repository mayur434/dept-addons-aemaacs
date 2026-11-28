package com.dept.addons.core.inventory.template;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class TemplateUpdaterTest {

    private final AemContext context = new AemContext();
    private ResourceResolver resolver;

    @BeforeEach
    void resolver() {
        resolver = context.resourceResolver();
    }

    /** An instance that installed the first version of the product: no version number, the old structure, a project's own choices. */
    private void oldInstall() {
        context.create().resource(TemplateUpdater.TEMPLATE, "jcr:primaryType", "cq:Template", "ranking", 5L);
        context.create().resource(TemplateUpdater.TEMPLATE + "/jcr:content", "jcr:primaryType", "cq:PageContent",
                "jcr:title", "Old title", "status", "disabled");
        context.create().resource(TemplateUpdater.TEMPLATE + "/structure/jcr:content/root/container", "sling:resourceType", "old/container");
        context.create().resource(TemplateUpdater.TEMPLATE + "/structure/jcr:content/root/library", "sling:resourceType", "old/library");
        context.create().resource(TemplateUpdater.TEMPLATE + "/initial/jcr:content/root");
        context.create().resource(TemplateUpdater.TEMPLATE + "/policies/jcr:content", "cq:policy", "myproject/components/page/policy_mine");
        context.create().resource(TemplateUpdater.TEMPLATE + "/policies/jcr:content/root/container", "cq:policy", "old/policy");
        String c = TemplateUpdater.POLICIES + "/dept-addons/components";
        context.create().resource(c + "/container/policy_hero", "jcr:title", "Old hero policy");
        context.create().resource(c + "/container/policy_mine", "jcr:title", "A policy the project made");
        context.create().resource(c + "/page/policy", "jcr:title", "Component Library page");
        context.create().resource(c + "/page/policy/jcr:content", "clientlibs", new String[] {"myproject.site"});
    }

    private Resource at(String path) {
        return resolver.getResource(path);
    }

    private static int count(Resource parent) {
        return (int) java.util.stream.StreamSupport.stream(parent.getChildren().spliterator(), false).count();
    }

    @Test
    void anInstanceWithoutAVersionNumberIsOutOfDate() {
        oldInstall();
        TemplateUpdater.Status s = TemplateUpdater.status(resolver);
        assertTrue(s.exists);
        assertEquals(0L, s.installed);
        assertEquals(TemplateSource.version(), s.shipped);
        assertFalse(s.upToDate());
    }

    @Test
    void anInstanceWithNoTemplateIsNotUpToDateEither() {
        TemplateUpdater.Status s = TemplateUpdater.status(resolver);
        assertFalse(s.exists);
        assertFalse(s.upToDate());
    }

    @Test
    void theUpdateReplacesWhatIsOurs() throws Exception {
        oldInstall();
        TemplateUpdater.Result r = TemplateUpdater.update(resolver);

        assertEquals(0L, r.from);
        assertEquals(TemplateSource.version(), r.to);
        assertTrue(TemplateUpdater.status(resolver).upToDate());

        String root = TemplateUpdater.TEMPLATE + "/structure/jcr:content/root/";
        assertNotNull(at(root + "hero"));
        assertNotNull(at(root + "footer"));
        assertEquals("dept-addons/components/library", at(root + "library").getValueMap().get("sling:resourceType", String.class));
        assertNull(at(root + "container"), "the old area is gone");
        assertEquals(Boolean.TRUE, at(root + "hero").getValueMap().get("editable", Boolean.class));
        assertEquals(Long.valueOf(1), Long.valueOf(at(TemplateUpdater.TEMPLATE + "/jcr:content").getValueMap().get("templateVersion", 0L)));
        assertEquals("dept-addons/components/container/policy_footer",
                at(TemplateUpdater.TEMPLATE + "/policies/jcr:content/root/footer").getValueMap().get("cq:policy", String.class));
        assertNull(at(TemplateUpdater.TEMPLATE + "/policies/jcr:content/root/container"));
        assertEquals("dept-lib-slot dept-lib-slot--hero",
                at(TemplateUpdater.POLICIES + "/dept-addons/components/container/policy_hero").getValueMap().get("cq:styleDefaultClasses", String.class));
        assertEquals("Library page footer",
                at(TemplateUpdater.POLICIES + "/dept-addons/components/container/policy_footer").getValueMap().get("jcr:title", String.class));
        assertNotNull(at(TemplateUpdater.POLICIES + "/dept-addons/components/title/policy_default"));
        assertFalse(r.replaced.isEmpty());
    }

    @Test
    void whatTheProjectChoseIsKept() throws Exception {
        oldInstall();
        TemplateUpdater.Result r = TemplateUpdater.update(resolver);

        assertEquals("myproject/components/page/policy_mine",
                at(TemplateUpdater.TEMPLATE + "/policies/jcr:content").getValueMap().get("cq:policy", String.class), "the page policy the template uses");
        assertEquals("disabled", at(TemplateUpdater.TEMPLATE + "/jcr:content").getValueMap().get("status", String.class), "enabled or disabled is the project's call");
        assertArrayEquals(new String[] {"myproject.site"},
                at(TemplateUpdater.POLICIES + "/dept-addons/components/page/policy/jcr:content").getValueMap().get("clientlibs", String[].class), "the project's client libraries");
        assertEquals("A policy the project made",
                at(TemplateUpdater.POLICIES + "/dept-addons/components/container/policy_mine").getValueMap().get("jcr:title", String.class), "a policy under another name");
        assertTrue(r.kept.stream().anyMatch(k -> k.contains("page policy the template uses")), r.kept.toString());
        assertTrue(r.kept.stream().anyMatch(k -> k.contains("client libraries")), r.kept.toString());
        assertTrue(r.kept.stream().anyMatch(k -> k.contains("status")), r.kept.toString());
    }

    @Test
    void nothingIsReportedAsKeptWhenTheProjectChangedNothing() throws Exception {
        TemplateUpdater.update(resolver); // a clean install
        TemplateUpdater.Result again = TemplateUpdater.update(resolver);
        assertTrue(again.kept.isEmpty(), again.kept.toString());
        assertEquals(TemplateSource.version(), again.from);
    }

    @Test
    void aCopyOfWhatWasThereIsSavedFirst() throws Exception {
        oldInstall();
        TemplateUpdater.Result r = TemplateUpdater.update(resolver);
        assertNotNull(r.backup);
        assertTrue(r.backup.startsWith(TemplateUpdater.BACKUPS + "/"));
        assertNotNull(at(r.backup + "/template/structure/jcr:content/root/container"), "the old structure");
        assertEquals("disabled", at(r.backup + "/template/jcr:content").getValueMap().get("status", String.class));
        assertEquals("Old hero policy", at(r.backup + "/policies/dept-addons/components/container/policy_hero").getValueMap().get("jcr:title", String.class));
        assertArrayEquals(new String[] {"myproject.site"},
                at(r.backup + "/policies/dept-addons/components/page/policy/jcr:content").getValueMap().get("clientlibs", String[].class));
    }

    /**
     * Found by reading the log of a 6.5 instance: a backed-up cq:Page is a new page to the platform, and its page events failed in
     * Adobe Campaign's handler (an ERROR with a stack trace) and logged a lock-status warning. A page is stored as plain nodes instead.
     */
    @Test
    void aBackedUpPageIsNotAPageToThePlatform() throws Exception {
        oldInstall();
        context.create().resource(TemplateUpdater.POLICIES + "/dept-addons/aPage", "jcr:primaryType", "cq:Page");
        context.create().resource(TemplateUpdater.POLICIES + "/dept-addons/aPage/jcr:content", "jcr:primaryType", "cq:PageContent", "jcr:title", "Kept");
        TemplateUpdater.Result r = TemplateUpdater.update(resolver);
        Resource page = at(r.backup + "/policies/dept-addons/aPage");
        assertEquals("nt:unstructured", page.getValueMap().get("jcr:primaryType", String.class), "not a cq:Page");
        assertEquals(Boolean.TRUE, page.getValueMap().get(TemplateUpdater.BACKED_UP_PAGE, Boolean.class), "and it says what it was");
        assertEquals("Kept", at(r.backup + "/policies/dept-addons/aPage/jcr:content").getValueMap().get("jcr:title", String.class), "the content is there");
        assertEquals("cq:Template", at(r.backup + "/template").getValueMap().get("jcr:primaryType", String.class), "what is not a page keeps its type");
    }

    /** Found on a real instance: once published, the template and the policies carry replication status, and the copy must cope. */
    @Test
    void aTemplateThatWasPublishedCanBeUpdatedAndSaved() throws Exception {
        oldInstall();
        for (String path : new String[] {TemplateUpdater.TEMPLATE, TemplateUpdater.POLICIES}) {
            org.apache.sling.api.resource.ModifiableValueMap m = at(path).adaptTo(org.apache.sling.api.resource.ModifiableValueMap.class);
            m.put("cq:lastReplicationAction", "Activate");
            m.put("cq:lastReplicationAction_publish", "Activate");
            m.put("cq:lastReplicatedBy", "admin");
            m.put("cq:lastReplicated", java.util.Calendar.getInstance());
        }
        resolver.commit();

        TemplateUpdater.Result r = TemplateUpdater.update(resolver);

        assertNotNull(r.backup);
        assertNull(at(r.backup + "/template").getValueMap().get("cq:lastReplicationAction", String.class), "replication status is not copied");
        assertNull(at(r.backup + "/policies").getValueMap().get("cq:lastReplicated_publish"));
        assertEquals(5L, at(r.backup + "/template").getValueMap().get("ranking", Long.class).longValue(), "what the template had is copied");
        assertTrue(TemplateUpdater.status(resolver).upToDate());
    }

    @Test
    void aMissingTemplateIsCreatedAndHasNothingToSave() throws Exception {
        TemplateUpdater.Result r = TemplateUpdater.update(resolver);
        assertNull(r.backup);
        assertTrue(TemplateUpdater.status(resolver).upToDate());
        assertNotNull(at(TemplateUpdater.TEMPLATE + "/structure/jcr:content/root/footer"));
        assertNotNull(at(TemplateUpdater.POLICIES + "/dept-addons/components/page/policy"));
        assertEquals("dept-addons/components/library",
                at(TemplateUpdater.TEMPLATE + "/structure/jcr:content/root/library").getValueMap().get("sling:resourceType", String.class));
    }

    @Test
    void onlyTheNewestCopiesAreKept() throws Exception {
        oldInstall();
        List<String> made = new ArrayList<String>();
        for (int i = 0; i < TemplateUpdater.KEEP_BACKUPS + 3; i++) {
            made.add(TemplateUpdater.update(resolver).backup);
        }
        assertEquals(TemplateUpdater.KEEP_BACKUPS, count(at(TemplateUpdater.BACKUPS)));
        assertNotNull(at(made.get(made.size() - 1)), "the newest copy stays");
        assertNull(at(made.get(0)), "the oldest copy went");
    }

    @Test
    void theUpdateCanBeRepeated() throws Exception {
        oldInstall();
        TemplateUpdater.update(resolver);
        TemplateUpdater.update(resolver);
        Resource root = at(TemplateUpdater.TEMPLATE + "/structure/jcr:content/root");
        assertEquals(3, count(root), "hero, library and footer, once each");
        assertEquals("myproject/components/page/policy_mine",
                at(TemplateUpdater.TEMPLATE + "/policies/jcr:content").getValueMap().get("cq:policy", String.class));
    }

    @Test
    void thePathsToPublishAreTheTemplateAndThePolicies() throws Exception {
        TemplateUpdater.update(resolver);
        List<String> paths = TemplateUpdater.publishPaths(resolver);
        assertEquals(TemplateUpdater.TEMPLATE, paths.get(0), "the template before what is inside it");
        assertTrue(paths.contains(TemplateUpdater.TEMPLATE + "/structure"));
        assertTrue(paths.contains(TemplateUpdater.TEMPLATE + "/policies"));
        assertTrue(paths.contains(TemplateUpdater.POLICIES));
    }
}
