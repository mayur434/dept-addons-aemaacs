package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;

/**
 * A small project with everything a content run looks at, after the reference engine's content tests (context.md, part 3,
 * section 9.2), plus what only a live repository has: publication status, live copies, /libs components.
 */
final class SampleSite {

    static final String TEMPLATES = "/conf/mysite/settings/wcm/templates";
    static final String PAGE_TEMPLATE = TEMPLATES + "/page-content";
    static final String LANDING_TEMPLATE = TEMPLATES + "/landing";
    static final String XF_TEMPLATE = TEMPLATES + "/xf-web-variation";
    static final String MISSING_TEMPLATE = TEMPLATES + "/gone";
    static final String XF = "/content/experience-fragments/mysite/en";
    static final String HEADER = XF + "/header";
    static final String FOOTER = XF + "/footer";
    static final String NESTED = XF + "/nested";
    static final String HOME = "/content/mysite/en";
    static final String ABOUT = HOME + "/about";
    static final String DRAFT = HOME + "/about/draft";

    private SampleSite() {
    }

    static void build(ContentFixtures r) {
        for (String name : new String[] {"hero", "button", "container", "page", "xf", "neverused", "base"}) {
            r.component("/apps/mysite/components/" + name, "jcr:title", name,
                    "componentGroup", "hero".equals(name) ? "Other" : "mysite - content");
        }
        // a proxy that uses the base component without it ever being placed itself
        r.component("/apps/mysite/components/card", "componentGroup", "Cards",
                "sling:resourceSuperType", "/apps/mysite/components/base");
        r.component("/apps/mysite/components/text", "sling:resourceSuperType", "core/wcm/components/text/v2/text");
        r.node("/libs/vendor/components/banner");
        r.node("/apps/shared/components/promo");

        r.page(HOME, "jcr:title", "Home", "cq:template", PAGE_TEMPLATE, "sling:resourceType", "mysite/components/page",
                "cq:lastReplicationAction", "Activate", "cq:lastReplicated", ContentFixtures.time(5),
                "cq:lastModified", ContentFixtures.time(2), "cq:lastModifiedBy", "jane.doe@example.com",
                "cq:lastReplicatedBy", "john.roe@example.com", "cq:conf", "/conf/mysite");
        String home = HOME + "/jcr:content";
        r.node(home + "/hero", "sling:resourceType", "mysite/components/hero");
        r.node(home + "/hero2", "sling:resourceType", "/apps/mysite/components/hero");
        r.node(home + "/header", "sling:resourceType", "mysite/components/xf", "fragmentVariationPath", HEADER + "/master");
        r.node(home + "/old", "sling:resourceType", "foundation/components/text");
        r.node(home + "/ghost", "sling:resourceType", "othersite/components/ghost");
        r.node(home + "/card", "sling:resourceType", "mysite/components/card");
        r.node(home + "/banner", "sling:resourceType", "vendor/components/banner");
        r.node(home + "/promo", "sling:resourceType", "shared/components/promo");
        r.node(home + "/grid", "sling:resourceType", "wcm/foundation/components/responsivegrid");

        // published and changed since
        r.page(ABOUT, "jcr:title", "About", "cq:template", PAGE_TEMPLATE, "sling:resourceType", "mysite/components/page",
                "cq:lastReplicationAction", "Activate", "cq:lastReplicated", ContentFixtures.time(2),
                "cq:lastModified", ContentFixtures.time(9), "test:liveCopy", Boolean.TRUE);
        r.node(ABOUT + "/jcr:content/root", "sling:resourceType", "mysite/components/container");
        r.node(ABOUT + "/jcr:content/root/hero", "sling:resourceType", "mysite/components/hero");
        r.node(ABOUT + "/jcr:content/root/text", "sling:resourceType", "mysite/components/text");

        // not live, on a template that does not exist, with a header link in a page property
        r.page(DRAFT, "jcr:title", "Draft", "cq:template", MISSING_TEMPLATE, "sling:resourceType", "mysite/components/page",
                "footer", FOOTER + "/master.html?x=1");
        r.node(DRAFT + "/jcr:content/ghost", "sling:resourceType", "othersite/components/ghost");
        r.page(HOME + "/blank", "jcr:title", "No template", "cq:lastReplicationAction", "Deactivate");
        // content that is not a page: its component nodes are not counted
        r.typed("/content/mysite/settings", "sling:Folder");
        r.node("/content/mysite/settings/jcr:content/x", "sling:resourceType", "mysite/components/hero");

        // Experience Fragments: header (on a page and in a template), footer (named by a page property), nested (inside the header)
        r.page(HEADER, "jcr:title", "Header XF", "sling:resourceType", "cq/experience-fragments/components/experiencefragment");
        r.page(HEADER + "/master", "jcr:title", "Master", "cq:xfVariantType", "web", "cq:template", XF_TEMPLATE,
                "sling:resourceType", "cq/experience-fragments/components/xfpage", "cq:lastReplicationAction", "Activate",
                "cq:lastModified", ContentFixtures.time(3));
        r.node(HEADER + "/master/jcr:content/button", "sling:resourceType", "mysite/components/button");
        r.node(HEADER + "/master/jcr:content/nested", "sling:resourceType", "mysite/components/xf",
                "fragmentVariationPath", NESTED + "/master");
        r.page(FOOTER + "/master", "jcr:title", "Footer master", "sling:resourceType", "mysite/components/xfpage",
                "cq:xfMasterVariation", Boolean.TRUE);
        r.page(NESTED + "/master", "jcr:title", "Nested", "cq:xfVariantType", "web");
        r.node(NESTED + "/master/jcr:content/text", "sling:resourceType", "mysite/components/text");
        r.page(XF + "/orphaned/master", "jcr:title", "Orphaned", "cq:xfVariantType", "web");
        // a page among the fragments that is no variation counts for nothing
        r.page(XF + "/folder-page", "jcr:title", "Not a variation");
        r.node(XF + "/folder-page/jcr:content/x", "sling:resourceType", "mysite/components/neverused");

        r.typed("/conf/mysite/settings", "sling:Folder");
        template(r, PAGE_TEMPLATE, "enabled");
        r.node(PAGE_TEMPLATE + "/structure/jcr:content/root", "sling:resourceType", "mysite/components/container");
        r.node(PAGE_TEMPLATE + "/structure/jcr:content/root/header", "sling:resourceType", "mysite/components/xf",
                "fragmentVariationPath", HEADER + "/master");
        r.node(PAGE_TEMPLATE + "/initial/jcr:content/root", "sling:resourceType", "mysite/components/container");
        r.node(PAGE_TEMPLATE + "/policies/jcr:content/root", "cq:policy", "mysite/components/container/policy_1");
        r.node("/conf/mysite/settings/wcm/policies/mysite/components/container/policy_1",
                "components", new String[] {"/apps/mysite/components/hero", "group:MySite - Content"});
        template(r, LANDING_TEMPLATE, "draft");
        template(r, XF_TEMPLATE, "enabled");
        r.node(TEMPLATES + "/rep:policy-like");
        r.typed("/apps/mysite/templates/old", "cq:Template", "jcr:title", "Old static", "allowedPaths", new String[] {"/content/.*"});
        r.node("/apps/mysite/templates/not-a-template");
        r.commit();
    }

    private static void template(ContentFixtures r, String path, String status) {
        r.typed(path, "cq:Template", "jcr:title", path.substring(path.lastIndexOf('/') + 1));
        r.typed(path + "/jcr:content", "cq:PageContent", "status", status);
    }

    static AuditRequest.Builder complete() {
        return AuditRequest.builder(AuditFocus.COMPLETE, "author1").project("mysite").contentRoot("/content/mysite")
                .includeExperienceFragments(true).experienceFragmentRoot("/content/experience-fragments/mysite");
    }

    static AuditRequest.Builder focus(AuditFocus focus) {
        return AuditRequest.builder(focus, "author1").project("mysite").contentRoot("/content/mysite");
    }

    static AuditRequest build(AuditRequest.Builder builder) {
        return builder.build(AuditLimits.DEFAULTS);
    }
}
