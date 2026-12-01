package com.dept.addons.core.audit.content;

import static com.dept.addons.core.audit.content.SampleSite.ABOUT;
import static com.dept.addons.core.audit.content.SampleSite.DRAFT;
import static com.dept.addons.core.audit.content.SampleSite.FOOTER;
import static com.dept.addons.core.audit.content.SampleSite.HEADER;
import static com.dept.addons.core.audit.content.SampleSite.HOME;
import static com.dept.addons.core.audit.content.SampleSite.LANDING_TEMPLATE;
import static com.dept.addons.core.audit.content.SampleSite.MISSING_TEMPLATE;
import static com.dept.addons.core.audit.content.SampleSite.NESTED;
import static com.dept.addons.core.audit.content.SampleSite.PAGE_TEMPLATE;
import static com.dept.addons.core.audit.content.SampleSite.XF;
import static com.dept.addons.core.audit.content.SampleSite.XF_TEMPLATE;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.analyse.AnalyseStage;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.google.gson.Gson;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** The usage rules on a repository, through whole runs of every focus and filter. */
@ExtendWith(AemContextExtension.class)
class ContentRulesTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private ContentFixtures repository;

    @BeforeEach
    void site() {
        repository = new ContentFixtures(context);
        SampleSite.build(repository);
    }

    private AuditResult run(com.dept.addons.core.audit.AuditRequest.Builder request) throws IOException {
        String id = repository.run(SampleSite.build(request));
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        AuditResult result = repository.result(id);
        assertEquals(result.counts, repository.record(id).getCounts());
        return result;
    }

    private static ComponentUsage usage(AuditResult result, String name) {
        String type = name.contains("/") ? name : "mysite/components/" + name;
        return result.usage.stream().filter(u -> u.resourceType.equals(type)).findFirst()
                .orElseThrow(() -> new AssertionError("no usage of " + type));
    }

    private static PageInfo page(AuditResult result, String path) {
        return result.pages.stream().filter(p -> p.path.equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("no page " + path));
    }

    private static TemplateInfo template(AuditResult result, String path) {
        return result.templates.stream().filter(t -> t.path.equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("no template " + path));
    }

    private static FragmentInfo fragment(AuditResult result, String path) {
        return result.fragments.stream().filter(f -> f.path.equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("no fragment " + path));
    }

    private static int count(AuditResult result, String name) {
        return result.counts.get(name).intValue();
    }

    @Test
    void instancesAreCountedPerNodeOnPagesInFragmentsAndInTemplates() throws IOException {
        AuditResult result = run(SampleSite.complete());

        ComponentUsage hero = usage(result, "hero");
        assertEquals(3, hero.instances, "the /apps spelling is the same component; content that is not a page is not counted");
        assertEquals(asList(HOME, ABOUT), hero.pages);
        assertEquals(2, hero.livePages);
        assertEquals(0, hero.notLivePages);
        assertTrue(hero.policyAllowed, "allowed by name");

        ComponentUsage button = usage(result, "button");
        assertEquals(1, button.instances);
        assertEquals(emptyList(), button.pages, "what is in a fragment is credited to the fragment");
        assertEquals(singletonList(HEADER), button.experienceFragments);
        assertTrue(button.policyAllowed, "allowed through its group, whatever the case");

        ComponentUsage container = usage(result, "container");
        assertEquals(3, container.instances, "one on a page, one each in structure and initial content");
        assertEquals(singletonList(PAGE_TEMPLATE), container.templates);

        assertEquals(ComponentUsage.UNUSED, usage(result, "neverused").status);
        ComponentUsage base = usage(result, "base");
        assertEquals(ComponentUsage.INDIRECT, base.status);
        assertEquals(0, base.instances);
        assertEquals(1, base.indirectInstances);
        assertFalse(usage(result, "card").policyAllowed);

        assertEquals(1, usage(result, "vendor/components/banner").instances, "/libs defines it, so it ships with AEM");
        assertEquals(1, usage(result, "wcm/foundation/components/responsivegrid").instances);
        assertTrue(result.usage.stream().noneMatch(u -> u.resourceType.equals("othersite/components/ghost")));
        assertTrue(result.usage.stream().map(u -> u.resourceType).collect(Collectors.toList())
                .equals(result.usage.stream().map(u -> u.resourceType).sorted().collect(Collectors.toList())));

        assertEquals(9, count(result, "components"));
        assertEquals(1, count(result, "unusedComponents"));
        assertEquals(1, count(result, "indirectComponents"));
        assertEquals(7, count(result, "usedComponents"));
    }

    @Test
    void typesThatNothingDefinesAndDeprecatedOnesAreListed() throws IOException {
        AuditResult result = run(SampleSite.complete());
        List<String> found = result.unresolvedTypes.stream()
                .map(t -> t.resourceType + " " + t.kind + " " + t.count + " " + t.pageCount).collect(Collectors.toList());
        assertEquals(asList("othersite/components/ghost unresolved 2 2",
                "foundation/components/text legacy 1 1",
                "mysite/components/xfpage unresolved 1 1",
                "shared/components/promo unresolved 1 1"), found);
        assertEquals(3, count(result, "unresolvedTypes"));
        assertEquals(1, count(result, "legacyTypes"));
        assertEquals(asList("othersite/components/ghost", "shared/components/promo"), page(result, HOME).unresolvedComponents,
                "deprecated ones are not unresolved");
        assertEquals(singletonList(FOOTER), result.unresolvedTypes.stream()
                .filter(t -> t.resourceType.equals("mysite/components/xfpage")).findFirst().get().pages);
        assertTrue(result.warnings.stream().anyMatch(w -> w.contains("exist under /apps") && w.contains("shared/components/promo")),
                result.warnings.toString());
        assertTrue(result.warnings.stream().anyMatch(w -> w.startsWith("1 component node(s) are stored below content that is not a page")),
                result.warnings.toString());
    }

    @Test
    void pagesCarryTheirStatusLanguageAndFragments() throws IOException {
        AuditResult result = run(SampleSite.complete());
        assertEquals(asList(HOME, ABOUT, DRAFT, HOME + "/blank"), result.pages.stream().map(p -> p.path).collect(Collectors.toList()));
        PageInfo home = page(result, HOME);
        assertEquals("live", home.status);
        assertEquals("mysite", home.site);
        assertEquals("en", home.language);
        assertEquals("2026-03-02T12:00:00Z", home.lastModified);
        assertEquals(10, home.componentCount, "the page's own content node counts");
        assertEquals(Integer.valueOf(2), home.components.get("mysite/components/hero"));
        assertEquals(singletonList(HEADER), home.experienceFragments);
        assertEquals("live-changed", page(result, ABOUT).status);
        assertTrue(page(result, ABOUT).liveCopy);
        assertFalse(home.liveCopy);
        assertEquals("not-live", page(result, DRAFT).status);
        assertEquals(singletonList(FOOTER), page(result, DRAFT).experienceFragments, "named by a property of the page itself");
        assertEquals("not-live", page(result, HOME + "/blank").status);
        assertEquals(2, count(result, "livePages"));
        assertEquals(2, count(result, "notLivePages"));
        assertEquals(1, count(result, "pagesWithoutTemplate"));
        assertFalse(result.contentReadAt.isEmpty());
        assertEquals(4 + 6, result.volume.pages, "pages and pages of the fragment folder");
        assertTrue(result.volume.indexHits > 20);
        assertTrue(result.volume.resourceTypes > 5);
    }

    @Test
    void noUserEverReachesTheResultOrTheStageFiles() throws IOException {
        String id = repository.create(SampleSite.build(SampleSite.complete()));
        StringBuilder stored = new StringBuilder();
        repository.drive(id, (resolver, runId, stage, request, stop) -> {
            repository.stages().run(resolver, runId, stage, request, stop);
            if (stage == AuditStage.FRAGMENTS) {
                ContentData.State state = StageData.state(resolver, runId);
                StageData.each(resolver, runId, state, StageData.PAGES, Object.class, stored::append);
                stored.append(new Gson().toJson(StageData.templates(resolver, runId)));
            }
        }, AuditStage.PREPARE);
        stored.append(new Gson().toJson(repository.result(id)));
        assertTrue(stored.toString().contains("About"));
        assertFalse(stored.toString().contains("example.com"));
        assertNull(context.resourceResolver().getResource(RunStore.ROOT + "/" + id + "/stage-data"));
    }

    @Test
    void templatesAreReadWithTheirPoliciesAndPages() throws IOException {
        AuditResult result = run(SampleSite.complete());
        assertEquals(asList("/apps/mysite/templates/old", LANDING_TEMPLATE, PAGE_TEMPLATE, XF_TEMPLATE),
                result.templates.stream().map(t -> t.path).collect(Collectors.toList()));
        TemplateInfo content = template(result, PAGE_TEMPLATE);
        assertEquals("editable", content.kind);
        assertEquals("enabled", content.status);
        assertEquals(asList("mysite/components/container", "mysite/components/xf"), content.structureComponents);
        assertEquals(singletonList("mysite/components/container"), content.initialComponents);
        assertEquals(singletonList("mysite/components/container/policy_1"), content.policies);
        assertEquals(singletonList("mysite/components/hero"), content.allowedComponents);
        assertEquals(singletonList("MySite - Content"), content.allowedGroups);
        assertEquals(singletonList(HEADER), content.experienceFragments);
        assertEquals(asList(HOME, ABOUT), content.usedByPages);
        assertEquals(2, content.livePages);
        TemplateInfo old = template(result, "/apps/mysite/templates/old");
        assertEquals("static", old.kind);
        assertEquals("n/a", old.status);
        assertEquals("Old static", old.title);
        assertEquals(singletonList("/content/.*"), old.allowedPaths);
        assertEquals(MISSING_TEMPLATE, result.unresolvedTemplates.get(0).path);
        assertEquals(1, result.unresolvedTemplates.get(0).pageCount);
        assertEquals(4, count(result, "templates"));
        assertEquals(2, count(result, "unusedTemplates"), "a template that fragment variations are made from is in use");
        assertEquals(1, count(result, "draftTemplates"));
        assertEquals(0, count(result, "disabledTemplates"));
        assertTrue(result.warnings.stream().anyMatch(w -> w.contains("used by Experience Fragment variations only") && w.contains(XF_TEMPLATE)),
                result.warnings.toString());
    }

    @Test
    void fragmentsAreUsedByPagesTemplatesAndOtherFragments() throws IOException {
        AuditResult result = run(SampleSite.complete());
        assertEquals(asList(FOOTER, HEADER, NESTED, XF + "/orphaned"),
                result.fragments.stream().map(f -> f.path).collect(Collectors.toList()));
        FragmentInfo header = fragment(result, HEADER);
        assertEquals("Header XF", header.title);
        assertEquals("mysite", header.site);
        assertEquals("live", header.variants.get(HEADER + "/master"));
        assertEquals(singletonList(HOME), header.usedOnPages);
        assertEquals(1, header.usedOnLivePages);
        assertEquals(singletonList(PAGE_TEMPLATE), header.usedInTemplates);
        assertTrue(header.components.contains("mysite/components/button"));
        assertEquals("2026-03-03T12:00:00Z", header.lastModified);
        assertEquals(singletonList(HEADER), fragment(result, NESTED).usedInFragments);
        assertEquals("Footer master", fragment(result, FOOTER).title, "no fragment page: the master variation names it");
        assertEquals(1, fragment(result, FOOTER).usedOnNotLivePages);
        assertEquals(4, count(result, "fragments"));
        assertEquals(1, count(result, "unusedFragments"));
    }

    @Test
    void aComponentUsageRunSaysThatFragmentsWereNotRead() throws IOException {
        AuditResult result = run(SampleSite.focus(AuditFocus.COMPONENT_USAGE));
        assertTrue(result.usageRead);
        assertFalse(result.templatesRead);
        assertFalse(result.fragmentsRead);
        assertTrue(result.templates.isEmpty());
        assertEquals(ComponentUsage.UNUSED, usage(result, "button").status);
        assertEquals(singletonList(PAGE_TEMPLATE), usage(result, "container").templates, "templates still count for usage");
        assertTrue(usage(result, "hero").policyAllowed);
        assertTrue(result.warnings.stream().anyMatch(w -> w.startsWith("Experience Fragments were not read")));
        assertNull(result.counts.get("templates"));
        assertNull(result.counts.get("fragments"));
        assertTrue(repository.search.calls.stream().noneMatch(c -> c.startsWith("FRAGMENT") || c.contains("experience-fragments")));
    }

    @Test
    void aTemplateRunReadsNoComponentNodes() throws IOException {
        AuditResult result = run(SampleSite.focus(AuditFocus.TEMPLATE_USAGE));
        assertTrue(result.templatesRead);
        assertFalse(result.usageRead);
        assertFalse(result.componentsRead);
        assertNull(result.components);
        assertTrue(result.usage.isEmpty());
        assertTrue(result.unresolvedTypes.isEmpty());
        assertEquals(asList(HOME, ABOUT), template(result, PAGE_TEMPLATE).usedByPages);
        assertEquals(0, page(result, HOME).componentCount);
        assertEquals(3, count(result, "unusedTemplates"), "fragments were not read, so their templates cannot be seen in use");
        assertTrue(result.warnings.stream().anyMatch(w -> w.contains("a template used only by fragments")));
        assertTrue(repository.search.calls.stream().allMatch(c -> c.startsWith("PAGES ")), repository.search.calls.toString());
    }

    @Test
    void aTemplateFilterAsksOnlyForTheChosenTemplates() throws IOException {
        AuditResult result = run(SampleSite.focus(AuditFocus.TEMPLATE_USAGE).template(PAGE_TEMPLATE).template(LANDING_TEMPLATE));
        assertEquals(asList(LANDING_TEMPLATE, PAGE_TEMPLATE),
                result.templates.stream().map(t -> t.path).collect(Collectors.toList()));
        assertEquals(asList(HOME, ABOUT), result.pages.stream().map(p -> p.path).collect(Collectors.toList()));
        assertEquals(2, result.volume.pages);
        assertEquals(1, count(result, "unusedTemplates"));
        assertTrue(result.unresolvedTemplates.isEmpty());
        assertNull(result.counts.get("pagesWithoutTemplate"));
        assertEquals(asList("PAGES_OF_TEMPLATE /content/mysite " + PAGE_TEMPLATE,
                "PAGES_OF_TEMPLATE /content/mysite " + LANDING_TEMPLATE), repository.search.calls);
    }

    @Test
    void aFragmentRunFindsUseInPagesAndTemplates() throws IOException {
        AuditResult result = run(SampleSite.focus(AuditFocus.EXPERIENCE_FRAGMENTS)
                .experienceFragmentRoot("/content/experience-fragments/mysite"));
        assertTrue(result.fragmentsRead);
        assertFalse(result.usageRead);
        assertFalse(result.templatesRead);
        assertTrue(result.usage.isEmpty());
        assertTrue(result.templates.isEmpty());
        assertEquals(singletonList(PAGE_TEMPLATE), fragment(result, HEADER).usedInTemplates);
        assertEquals(asList("mysite/components/button", "mysite/components/xf"), fragment(result, HEADER).components.stream()
                .filter(c -> c.startsWith("mysite/")).collect(Collectors.toList()));
        assertEquals(singletonList(HOME), fragment(result, HEADER).usedOnPages);
        assertEquals(1, count(result, "unusedFragments"));
        assertTrue(repository.search.calls.stream().filter(c -> c.startsWith("NODES_OF_TYPE"))
                .allMatch(c -> c.contains("/content/experience-fragments/mysite")), "no component nodes of the sites");
    }

    @Test
    void aComponentFilterNarrowsTheQueriesAndKeepsIndirectUse() throws IOException {
        AuditResult result = run(SampleSite.focus(AuditFocus.COMPONENT_USAGE).component("mysite/components/base")
                .component("mysite/components/neverused"));
        assertEquals(asList("mysite/components/base", "mysite/components/neverused"),
                result.usage.stream().map(u -> u.resourceType).collect(Collectors.toList()));
        assertEquals(ComponentUsage.INDIRECT, usage(result, "base").status);
        assertEquals(ComponentUsage.UNUSED, usage(result, "neverused").status);
        assertEquals(singletonList(HOME), result.pages.stream().map(p -> p.path).collect(Collectors.toList()),
                "only pages with a chosen component, or one built on it, are read");
        assertEquals(1, result.volume.pages);
        List<String> asked = new ArrayList<String>();
        for (String call : repository.search.calls) {
            if (call.startsWith("NODES_OF_TYPE")) {
                asked.add(call.substring(call.lastIndexOf(' ') + 1));
            }
        }
        assertEquals(singletonList("mysite/components/card"), asked,
                "of the chosen components and those built on them, only the ones the facets found; nothing else is asked for");
        assertTrue(repository.search.calls.stream().noneMatch(c -> c.startsWith("PAGES ")));
        assertTrue(result.unresolvedTypes.isEmpty());
        assertNull(result.counts.get("unresolvedTypes"));
        assertTrue(result.warnings.stream().anyMatch(w -> w.startsWith("A component filter was used")));
    }

    @Test
    void aGroupFilterNarrowsTheQueriesToo() throws IOException {
        AuditResult result = run(SampleSite.focus(AuditFocus.COMPONENT_USAGE).componentGroup("Cards"));
        assertEquals(singletonList("mysite/components/card"),
                result.usage.stream().map(u -> u.resourceType).collect(Collectors.toList()));
        assertEquals(1, repository.search.calls.stream().filter(c -> c.startsWith("NODES_OF_TYPE")).count());
    }

    @Test
    void theStatusFilterNarrowsThePageListsButNeverCallsUsedThingsUnused() throws IOException {
        AuditResult result = run(SampleSite.complete().pageStatus(PageStatusFilter.NOT_LIVE));
        assertEquals(asList(DRAFT, HOME + "/blank"), result.pages.stream().map(p -> p.path).collect(Collectors.toList()));
        ComponentUsage hero = usage(result, "hero");
        assertEquals(ComponentUsage.USED, hero.status);
        assertTrue(hero.pages.isEmpty());
        assertEquals(2, hero.livePages);
        assertTrue(template(result, PAGE_TEMPLATE).usedByPages.isEmpty());
        assertEquals(2, template(result, PAGE_TEMPLATE).livePages);
        assertTrue(fragment(result, HEADER).usedOnPages.isEmpty());
        assertEquals(1, fragment(result, HEADER).usedOnLivePages);
        UnresolvedType ghost = result.unresolvedTypes.get(0);
        assertEquals(2, ghost.pageCount);
        assertEquals(singletonList(DRAFT), ghost.pages);
        assertEquals(2, count(result, "pages"));
        assertEquals(2, count(result, "unusedTemplates"));
        assertEquals(1, count(result, "unusedFragments"));
        assertEquals(1, count(result, "unusedComponents"));

        AuditResult live = run(SampleSite.complete().pageStatus(PageStatusFilter.LIVE));
        assertEquals(asList(HOME, ABOUT), live.pages.stream().map(p -> p.path).collect(Collectors.toList()),
                "changed since publishing still counts as live");
    }

    @Test
    void theAnalyseStageReadsNoContent() throws Exception {
        String id = repository.create(SampleSite.build(SampleSite.complete()));
        repository.drive(id, (resolver, runId, stage, request, stop) -> {
            if (stage == AuditStage.ANALYSE) {
                for (String gone : new String[] {"/content", "/conf", "/apps", "/libs"}) {
                    resolver.delete(resolver.getResource(gone));
                }
                resolver.commit();
                new AnalyseStage().run(resolver, runId, stage, request, stop);
                // a repeated stage replaces its result
                new AnalyseStage().run(resolver, runId, stage, request, stop);
            } else {
                repository.stages().run(resolver, runId, stage, request, stop);
            }
        }, AuditStage.PREPARE);
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        AuditResult result = RunFiles.read(context.resourceResolver(), id, AuditResult.FILE, AuditResult.class);
        assertEquals(4, result.pages.size());
        assertEquals(4, result.templates.size());
        assertEquals(3, usage(result, "hero").instances);
    }
}
