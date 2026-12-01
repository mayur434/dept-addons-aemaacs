package com.dept.addons.core.audit.reuse;

import static com.dept.addons.core.audit.reuse.ReuseRuns.build;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.analyse.KeptData;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.content.ContentFixtures;
import com.dept.addons.core.audit.content.ReuseSites;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Wherever a kept run is said to cover a request, the derived result equals that of a new run on the same content. */
@ExtendWith(AemContextExtension.class)
class ReuseEqualityTest {

    private static final String SITE = "/content/mysite";
    private static final String HOME = SITE + "/en";
    private static final String ABOUT = HOME + "/about";
    private static final String XF = "/content/experience-fragments/mysite";
    private static final String TEMPLATES = "/conf/mysite/settings/wcm/templates/";
    private static final String TYPE = "mysite/components/";

    private final AemContext context = new AemContext();
    private ContentFixtures repository;
    private ReuseRuns runs;

    @BeforeEach
    void site() {
        repository = new ContentFixtures(context);
        ReuseSites.sample(repository);
        // pages above the fragments, as AEM has them, so that fragment folders can be narrowed
        repository.page(XF + "/en", "jcr:title", "English");
        repository.typed(XF, "cq:Page");
        // the same script twice, so that there are duplicates to compare
        repository.file("/apps/mysite/components/hero/hero.html", "<div></div>");
        repository.file("/apps/mysite/components/button/button.html", "<div></div>");
        repository.commit();
        runs = new ReuseRuns(repository);
    }

    private static AuditRequest.Builder in(AuditFocus focus, String... contentRoots) {
        AuditRequest.Builder builder = AuditRequest.builder(focus, "author2").project("mysite");
        for (String root : contentRoots) {
            builder.contentRoot(root);
        }
        return builder;
    }

    private static Map<String, AuditRequest> questions() {
        Map<String, AuditRequest> all = new LinkedHashMap<String, AuditRequest>();
        all.put("complete", build(ReuseSites.complete()));
        all.put("complete-no-xf", build(in(AuditFocus.COMPLETE, SITE)));
        all.put("complete-live", build(ReuseSites.complete().pageStatus(PageStatusFilter.LIVE)));
        all.put("complete-narrow", build(in(AuditFocus.COMPLETE, HOME)));
        all.put("complete-narrow-xf", build(in(AuditFocus.COMPLETE, ABOUT).includeExperienceFragments(true)
                .experienceFragmentRoot(XF + "/en")));
        for (AuditFocus focus : new AuditFocus[] {AuditFocus.COMPONENT_USAGE, AuditFocus.TEMPLATE_USAGE}) {
            for (String root : new String[] {SITE, HOME, ABOUT}) {
                for (PageStatusFilter status : PageStatusFilter.values()) {
                    all.put(focus + " " + root + " " + status, build(in(focus, root).pageStatus(status)));
                }
            }
        }
        for (String component : new String[] {"hero", "base", "card", "text", "neverused", "button"}) {
            all.put("usage of " + component, build(in(AuditFocus.COMPONENT_USAGE, SITE).component(TYPE + component)));
            all.put("code of " + component, build(AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("mysite")
                    .component(TYPE + component)));
        }
        all.put("usage of hero below", build(in(AuditFocus.COMPONENT_USAGE, ABOUT).component(TYPE + "hero")));
        all.put("usage of two", build(in(AuditFocus.COMPONENT_USAGE, SITE).component(TYPE + "hero").component(TYPE + "base")));
        all.put("usage of a group", build(in(AuditFocus.COMPONENT_USAGE, SITE).componentGroup("Cards")));
        for (String template : new String[] {"page-content", "landing", "xf-web-variation"}) {
            all.put("template " + template, build(in(AuditFocus.TEMPLATE_USAGE, SITE).template(TEMPLATES + template)));
        }
        all.put("static template", build(in(AuditFocus.TEMPLATE_USAGE, SITE).template("/apps/mysite/templates/old")));
        all.put("two templates", build(in(AuditFocus.TEMPLATE_USAGE, SITE).template(TEMPLATES + "page-content")
                .template(TEMPLATES + "landing")));
        for (String root : new String[] {XF, XF + "/en", XF + "/en/header"}) {
            all.put("fragments " + root, build(in(AuditFocus.EXPERIENCE_FRAGMENTS, SITE).experienceFragmentRoot(root)));
        }
        all.put("fragments narrow", build(in(AuditFocus.EXPERIENCE_FRAGMENTS, ABOUT).experienceFragmentRoot(XF)
                .pageStatus(PageStatusFilter.NOT_LIVE)));
        all.put("code", build(AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("mysite")));
        return all;
    }

    @Test
    void everyCoveredQuestionGivesTheResultOfANewRun() throws IOException {
        Map<String, AuditRequest> questions = questions();
        Map<String, String> sources = new LinkedHashMap<String, String>();
        for (String name : new String[] {"complete", "complete-no-xf", "complete-live", "usage of two", "two templates",
                "COMPONENT_USAGE " + SITE + " ALL", "TEMPLATE_USAGE " + SITE + " NOT_LIVE", "fragments " + XF, "code"}) {
            sources.put(name, runs.read(questions.get(name)));
        }
        List<String> covered = new ArrayList<String>();
        for (Map.Entry<String, AuditRequest> question : questions.entrySet()) {
            List<String> from = new ArrayList<String>();
            for (Map.Entry<String, String> source : sources.entrySet()) {
                if (runs.covers(source.getValue(), question.getValue())) {
                    from.add(source.getKey());
                }
            }
            if (from.isEmpty()) {
                continue;
            }
            String fresh = runs.comparable(runs.read(question.getValue()));
            for (String source : from) {
                String pair = question.getKey() + " from " + source;
                String derived = runs.derive(question.getValue(), sources.get(source));
                assertEquals(runs.repository.result(sources.get(source)).contentReadAt.isEmpty()
                        || !question.getValue().getFocus().readsContent() ? ""
                        : runs.repository.result(sources.get(source)).contentReadAt,
                        runs.repository.result(derived).contentReadAt, pair);
                assertEquals(fresh, runs.comparable(derived), pair);
                covered.add(pair);
            }
        }
        for (String expected : new String[] {
                "complete from complete", "complete-live from complete", "complete from complete-live",
                "complete-no-xf from complete", "complete-narrow from complete", "complete-narrow-xf from complete",
                "COMPONENT_USAGE " + SITE + " LIVE from complete", "COMPONENT_USAGE " + ABOUT + " ALL from complete",
                "TEMPLATE_USAGE " + HOME + " NOT_LIVE from complete", "TEMPLATE_USAGE " + SITE + " ALL from complete-no-xf",
                "TEMPLATE_USAGE " + SITE + " ALL from TEMPLATE_USAGE " + SITE + " NOT_LIVE",
                "COMPONENT_USAGE " + HOME + " ALL from COMPONENT_USAGE " + SITE + " ALL",
                "usage of base from complete", "usage of a group from complete", "usage of hero below from complete",
                "usage of hero from usage of two", "template landing from two templates", "template landing from complete",
                "static template from complete", "fragments " + XF + " from complete", "fragments " + XF + "/en from complete",
                "fragments narrow from fragments " + XF, "code from complete", "code of hero from complete-no-xf"}) {
            assertTrue(covered.contains(expected), expected + " should be covered; covered are " + covered);
        }
        for (String refused : new String[] {
                "complete from complete-no-xf", "code from COMPONENT_USAGE " + SITE + " ALL",
                "COMPONENT_USAGE " + SITE + " ALL from usage of two", "usage of card from usage of two",
                "TEMPLATE_USAGE " + SITE + " ALL from two templates", "template xf-web-variation from two templates",
                "TEMPLATE_USAGE " + SITE + " ALL from COMPONENT_USAGE " + SITE + " ALL",
                "COMPONENT_USAGE " + SITE + " ALL from TEMPLATE_USAGE " + SITE + " NOT_LIVE",
                "fragments " + XF + " from complete-no-xf", "complete from code", "complete-no-xf from complete-narrow"}) {
            assertFalse(covered.contains(refused), refused + " must not be covered");
        }
    }

    /** Shows that the refusals are needed: what a cut of the kept data would say differs from a new run. */
    private void assertRefusedForAReason(AuditRequest wide, AuditRequest narrow) throws IOException {
        String source = runs.read(wide);
        assertFalse(runs.covers(source, narrow));
        String cut = runs.comparable(KeptData.replay(runs.resolver, source, "x", narrow, () -> false));
        assertNotEquals(runs.comparable(runs.read(narrow)), cut);
    }

    @Test
    void aConfigurationOutsideTheProjectsBindsTheResultsToTheirFolders() throws IOException {
        // only the home page names it, so a run of the folder below would not look at its templates
        repository.typed(HOME + "/jcr:content", "cq:PageContent", "cq:conf", "/conf/shared");
        repository.typed("/conf/shared/settings", "sling:Folder");
        repository.typed("/conf/shared/settings/wcm/templates/extra", "cq:Template");
        repository.node("/conf/shared/settings/wcm/templates/extra/structure/jcr:content/root",
                "sling:resourceType", TYPE + "hero");
        // pages without a cq:conf of their own between them and the root of the site
        repository.page(SITE + "/other", "jcr:title", "Other");
        repository.commit();
        assertRefusedForAReason(build(in(AuditFocus.COMPLETE, SITE)), build(in(AuditFocus.COMPONENT_USAGE, SITE + "/other")));
        // the same folders need no condition
        String source = runs.read(build(in(AuditFocus.COMPLETE, SITE)));
        AuditRequest same = build(in(AuditFocus.TEMPLATE_USAGE, SITE));
        assertTrue(runs.covers(source, same));
        assertEquals(runs.comparable(runs.read(same)), runs.comparable(runs.derive(same, source)));
    }

    @Test
    void aPlatformTypeInATemplateForbidsNarrowerFolders() throws IOException {
        repository.node(TEMPLATES + "landing/structure/jcr:content/root", "sling:resourceType", "vendor/components/banner");
        repository.commit();
        assertRefusedForAReason(build(in(AuditFocus.COMPLETE, SITE)), build(in(AuditFocus.COMPONENT_USAGE, ABOUT)));
        String source = runs.read(ReuseRuns.build(ReuseSites.complete()));
        // leaving out the fragments of the same content folders stays exact
        AuditRequest usage = build(in(AuditFocus.COMPONENT_USAGE, SITE));
        assertTrue(runs.covers(source, usage));
        assertEquals(runs.comparable(runs.read(usage)), runs.comparable(runs.derive(usage, source)));
    }

    @Test
    void aFolderThatIsNotAPageTheRunReadCannotBeNarrowedTo() throws IOException {
        repository.typed(SITE + "/plain", "sling:Folder", "cq:conf", "/conf/elsewhere");
        repository.page(SITE + "/plain/page", "jcr:title", "Below a folder");
        repository.commit();
        String source = runs.read(build(in(AuditFocus.COMPLETE, SITE)));
        assertFalse(runs.covers(source, build(in(AuditFocus.COMPONENT_USAGE, SITE + "/plain"))));
        assertFalse(runs.covers(source, build(in(AuditFocus.COMPONENT_USAGE, SITE + "/plain/page"))));
        assertFalse(runs.covers(source, build(in(AuditFocus.COMPONENT_USAGE, "/content/other"))));
    }

    /** Another project, whose components look like those of the first, plus enough of one script to hide pairs. */
    private void secondProject() {
        repository.component("/apps/other/components/hero", "jcr:title", "hero");
        repository.file("/apps/other/components/hero/hero.html", "<div></div>");
        repository.component("/apps/other/components/child", "sling:resourceSuperType", "mysite/components/hero");
        repository.component("/apps/mysite/components/borrowed", "sling:resourceSuperType", "other/components/child");
        // with these, more than 25 components share one script: a run of both projects does not pair them by it
        for (int i = 0; i < 25; i++) {
            repository.component("/apps/other/components/copy" + i);
            repository.file("/apps/other/components/copy" + i + "/copy" + i + ".html", "<div></div>");
        }
        repository.page("/content/other/en", "jcr:title", "Other");
        repository.node("/content/other/en/jcr:content/x", "sling:resourceType", "other/components/child");
        // the first project's content uses a component of the second
        repository.node(HOME + "/jcr:content/foreign", "sling:resourceType", "other/components/child");
        repository.commit();
    }

    @Test
    void codeHealthOfSomeProjectsComparesAsANewRunWould() throws IOException {
        secondProject();
        String both = runs.read(AuditRequest.builder(AuditFocus.COMPLETE, "a").project("other").project("mysite")
                .contentRoot(SITE).contentRoot("/content/other").build(AuditLimits.DEFAULTS));
        for (AuditRequest.Builder question : new AuditRequest.Builder[] {
                AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("mysite"),
                AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("other"),
                AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("mysite").project("other")}) {
            AuditRequest request = build(question);
            assertTrue(runs.covers(both, request));
            assertEquals(runs.comparable(runs.read(request)), runs.comparable(runs.derive(request, both)),
                    request.getProjects().toString());
        }
        // the subset finds pairs the wide run did not, so cutting its list of pairs would not have done
        String subset = runs.derive(build(AuditRequest.builder(AuditFocus.CODE_HEALTH, "b").project("mysite")), both);
        assertFalse(paired(both, TYPE + "button", TYPE + "hero"));
        assertTrue(paired(subset, TYPE + "button", TYPE + "hero"));
    }

    private boolean paired(String runId, String a, String b) throws IOException {
        for (Duplicate pair : repository.result(runId).components.duplicates) {
            if (a.equals(pair.componentA) && b.equals(pair.componentB)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void contentQuestionsNeedTheSameProjects() throws IOException {
        secondProject();
        String both = runs.read(AuditRequest.builder(AuditFocus.COMPLETE, "a").project("mysite").project("other")
                .contentRoot(SITE).contentRoot("/content/other").build(AuditLimits.DEFAULTS));
        assertRefusedForAReason(build(in(AuditFocus.COMPLETE, SITE).project("other")), build(in(AuditFocus.COMPONENT_USAGE, SITE)));
        // some of the source's content folders, with the same projects, are exact
        AuditRequest one = build(in(AuditFocus.COMPONENT_USAGE, "/content/other").project("other"));
        assertTrue(runs.covers(both, one));
        assertEquals(runs.comparable(runs.read(one)), runs.comparable(runs.derive(one, both)));
        AuditRequest reordered = build(AuditRequest.builder(AuditFocus.COMPLETE, "a").project("other").project("mysite")
                .contentRoot("/content/other").contentRoot(SITE));
        assertTrue(runs.covers(both, reordered));
        assertEquals(runs.comparable(runs.read(reordered)), runs.comparable(runs.derive(reordered, both)));
    }

    @Test
    void aProjectWithComponentsNamedLikeAemsCannotBeLeftOut() throws IOException {
        repository.component("/apps/core/components/thing");
        repository.commit();
        String both = runs.read(build(AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("mysite").project("core")));
        assertFalse(runs.covers(both, build(AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("mysite"))));
        assertTrue(runs.covers(both, build(AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project("core"))));
    }
}
