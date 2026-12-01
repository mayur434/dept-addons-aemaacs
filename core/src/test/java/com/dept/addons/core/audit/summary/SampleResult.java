package com.dept.addons.core.audit.summary;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.ComponentAnalysis;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.component.CrossSiteEntry;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A made-up complete result of two invented projects, used by the summary and report tests and for the sample reports.
 * The usage figures are derived from the pages, so that they agree with each other.
 */
public final class SampleResult {

    public static final String READ_AT = "2026-11-30T10:15:00Z";
    public static final String HERO = "northwind/components/content/hero";
    public static final String TEASER = "northwind/components/content/teaser";
    public static final String TEXT = "northwind/components/content/text";
    public static final String PAGE = "northwind/components/structure/page";
    public static final String BANNER = "northwind/components/content/legacy-banner";
    public static final String PROMO = "northwind/components/content/promo";
    public static final String FERN_HERO = "bluefern/components/content/hero";
    public static final String QUOTE = "bluefern/components/content/quote";
    public static final String LIST = "bluefern/components/content/offer-list";
    public static final String GONE = "northwind/components/content/countdown";

    public static final String ARTICLE = "/conf/northwind/settings/wcm/templates/article-page";
    public static final String LANDING = "/conf/northwind/settings/wcm/templates/landing-page";
    public static final String OLD = "/apps/northwind/templates/campaign";
    public static final String FERN_PAGE = "/conf/bluefern/settings/wcm/templates/content-page";
    public static final String SPARE = "/conf/bluefern/settings/wcm/templates/spare-page";
    public static final String REMOVED = "/conf/bluefern/settings/wcm/templates/removed-page";

    private static final String XF = "/content/experience-fragments/northwind/en/header";
    private static final String OLD_XF = "/content/experience-fragments/northwind/en/summer-footer";

    private SampleResult() {
    }

    public static AuditResult complete() {
        AuditResult r = new AuditResult();
        r.runId = "20261130-101500-0000abcd";
        r.focus = "complete";
        r.projects.addAll(Arrays.asList("northwind", "bluefern"));
        r.contentRoots.addAll(Arrays.asList("/content/northwind", "/content/bluefern"));
        r.experienceFragmentRoots.add("/content/experience-fragments/northwind");
        r.contentReadAt = READ_AT;
        r.componentsRead = true;
        r.usageRead = true;
        r.templatesRead = true;
        r.fragmentsRead = true;
        components(r);
        pages(r);
        templates(r);
        fragments(r);
        usage(r);
        unresolved(r);
        return r;
    }

    private static void components(AuditResult r) {
        ComponentAnalysis analysis = new ComponentAnalysis();
        ComponentInfo hero = component(analysis, HERO, "Hero banner", "Northwind - Content", Classification.CUSTOM);
        hero.description = "Large image with a headline";
        hero.hasReadme = true;
        dialog(hero, 7, 2);
        ComponentInfo teaser = component(analysis, TEASER, "Teaser", "Northwind - Content", Classification.PROXIED,
                "core/wcm/components/teaser/v1/teaser");
        teaser.dialogInherited = true;
        teaser.coreVersionHint = ComponentTypes.coreVersionHint(teaser.superType);
        ComponentInfo text = component(analysis, TEXT, "Text", "Northwind - Content", Classification.PROXIED,
                "core/wcm/components/text/v2/text");
        text.dialogInherited = true;
        ComponentInfo page = component(analysis, PAGE, "Northwind page", ".hidden", Classification.PROXIED_CUSTOMIZED,
                "core/wcm/components/page/v3/page");
        page.dialogInherited = true;
        page.hasClientLib = true;
        page.customizations.addAll(Arrays.asList("custom HTL", "custom clientlib"));
        ComponentInfo banner = component(analysis, BANNER, "Campaign banner", "", Classification.CUSTOM);
        banner.hasHtl = false;
        banner.hasJsp = true;
        banner.hasClassicDialog = true;
        ComponentInfo promo = component(analysis, PROMO, "Promo box", "Northwind - Content", Classification.CUSTOM);
        promo.hasReadme = false;
        ComponentInfo fernHero = component(analysis, FERN_HERO, "Hero banner", "Bluefern", Classification.CUSTOM);
        dialog(fernHero, 7, 2);
        ComponentInfo quote = component(analysis, QUOTE, "Customer quote", "Bluefern", Classification.PROXIED_CUSTOMIZED, TEASER,
                "core/wcm/components/teaser/v1/teaser");
        dialog(quote, 3, 1);
        quote.description = "A quote with a portrait";
        quote.customizations.add("custom dialog");
        ComponentInfo list = component(analysis, LIST, "Offer list", "Bluefern", Classification.PROXIED,
                "foundation/components/list");
        list.dialogInherited = true;

        Duplicate exact = new Duplicate();
        exact.componentA = FERN_HERO;
        exact.siteA = "bluefern";
        exact.componentB = HERO;
        exact.siteB = "northwind";
        exact.similarity = 100;
        exact.kind = "exact";
        exact.scope = "cross-site";
        exact.recommendation = "remove-duplicate";
        exact.matchingFiles.addAll(Arrays.asList(".content.xml", "__NAME__.html", "_cq_dialog/.content.xml"));
        analysis.duplicates.add(exact);
        Duplicate near = new Duplicate();
        near.componentA = PROMO;
        near.siteA = "northwind";
        near.componentB = BANNER;
        near.siteB = "northwind";
        near.similarity = 83;
        near.kind = "near";
        near.scope = "same-site";
        near.recommendation = "merge";
        near.matchingFiles.addAll(Arrays.asList("a.js", "b.css", "c.html", "d.html", "e.html"));
        near.differingFiles.add(".content.xml");
        analysis.duplicates.add(near);
        analysis.duplicatesChecked = true;
        CrossSiteEntry shared = new CrossSiteEntry();
        shared.leafName = "hero";
        shared.sites.addAll(Arrays.asList("northwind", "bluefern"));
        shared.identical = true;
        shared.similarity = 100;
        analysis.crossSiteReuse.add(shared);
        r.components = analysis;
    }

    public static ComponentInfo component(ComponentAnalysis analysis, String resourceType, String title, String group,
            Classification kind, String... chain) {
        ComponentInfo c = new ComponentInfo();
        c.resourceType = resourceType;
        c.site = resourceType.substring(0, resourceType.indexOf('/'));
        c.name = resourceType.substring(resourceType.indexOf("components/") + "components/".length());
        c.baseName = ComponentTypes.baseName(c.name);
        c.title = title;
        c.group = group;
        c.classification = kind.getId();
        c.classificationDetail = chain.length == 0 ? "No OOTB ancestor in super type chain" : "Extends " + chain[chain.length - 1];
        c.superTypeChain = new ArrayList<String>(Arrays.asList(chain));
        c.superType = chain.length == 0 ? "" : chain[0];
        c.ootbBase = chain.length == 0 ? "" : chain[chain.length - 1];
        c.hasHtl = true;
        analysis.components.add(c);
        return c;
    }

    private static void dialog(ComponentInfo c, int fields, int tabs) {
        c.hasDialog = true;
        c.dialogFieldCount = fields;
        c.dialogTabCount = tabs;
    }

    private static void pages(AuditResult r) {
        page(r, "/content/northwind/en", "Home", ARTICLE, PublishStatus.LIVE, PAGE, HERO, TEASER, TEXT, TEXT).experienceFragments.add(XF);
        page(r, "/content/northwind/en/products", "Products", ARTICLE, PublishStatus.LIVE, PAGE, HERO, TEASER);
        page(r, "/content/northwind/en/products/kettles", "Kettles", ARTICLE, PublishStatus.LIVE_CHANGED, PAGE, HERO, TEXT);
        page(r, "/content/northwind/en/about", "About us", LANDING, PublishStatus.NOT_LIVE, PAGE, TEXT, GONE);
        page(r, "/content/northwind/en/summer", "Summer campaign", OLD, PublishStatus.LIVE, PAGE, BANNER,
                "foundation/components/parbase");
        page(r, "/content/northwind/en/notes", "Notes", "", PublishStatus.NOT_LIVE, PAGE);
        page(r, "/content/bluefern/de", "Startseite", FERN_PAGE, PublishStatus.LIVE, PAGE, FERN_HERO, QUOTE);
        page(r, "/content/bluefern/de/angebote", "Angebote", FERN_PAGE, PublishStatus.NOT_LIVE, PAGE, LIST, TEASER);
        page(r, "/content/bluefern/de/archiv", "Archiv", REMOVED, PublishStatus.NOT_LIVE, PAGE, TEXT);
    }

    public static PageInfo page(AuditResult r, String path, String title, String template, PublishStatus status, String pageType,
            String... components) {
        PageInfo p = new PageInfo();
        p.path = path;
        p.title = title;
        p.site = path.split("/")[2];
        p.language = path.split("/")[3];
        p.template = template;
        p.resourceType = pageType;
        p.status = status.getId();
        p.lastModified = "2026-10-12T08:30:00.000Z";
        p.liveCopy = path.contains("/de");
        List<String> all = new ArrayList<String>(Arrays.asList(components));
        all.add(pageType);
        for (String type : all) {
            Integer before = p.components.get(type);
            p.components.put(type, Integer.valueOf(before == null ? 1 : before.intValue() + 1));
            p.componentCount++;
            if (GONE.equals(type)) {
                p.unresolvedComponents.add(type);
            }
        }
        r.pages.add(p);
        return p;
    }

    private static void templates(AuditResult r) {
        TemplateInfo article = template(r, ARTICLE, "Article page", TemplateInfo.EDITABLE, "enabled");
        article.structureComponents.addAll(Arrays.asList(PAGE, TEXT));
        article.initialComponents.add(HERO);
        article.policies.add("/conf/northwind/settings/wcm/policies/article");
        article.allowedComponents.addAll(Arrays.asList(HERO, PROMO, TEXT));
        article.allowedGroups.add("Northwind - Content");
        article.allowedPaths.add("/content/northwind(/.*)?");
        template(r, LANDING, "Landing page", TemplateInfo.EDITABLE, "draft");
        template(r, OLD, "Campaign (old)", TemplateInfo.STATIC, "n/a");
        template(r, FERN_PAGE, "Content page", TemplateInfo.EDITABLE, "enabled");
        template(r, SPARE, "Spare page", TemplateInfo.EDITABLE, "disabled");
        UnresolvedTemplate removed = new UnresolvedTemplate();
        removed.path = REMOVED;
        removed.pageCount = 1;
        removed.pages.add("/content/bluefern/de/archiv");
        r.unresolvedTemplates.add(removed);
    }

    private static TemplateInfo template(AuditResult r, String path, String title, String kind, String status) {
        TemplateInfo t = new TemplateInfo();
        t.path = path;
        t.name = path.substring(path.lastIndexOf('/') + 1);
        t.title = title;
        t.kind = kind;
        t.status = status;
        for (PageInfo page : r.pages) {
            if (page.template.equals(path)) {
                t.usedByPages.add(page.path);
                if (PublishStatus.isLive(page.status)) {
                    t.livePages++;
                } else {
                    t.notLivePages++;
                }
            }
        }
        r.templates.add(t);
        return t;
    }

    private static void fragments(AuditResult r) {
        FragmentInfo header = new FragmentInfo();
        header.path = XF;
        header.title = "Header";
        header.site = "northwind";
        header.variants.put(XF + "/master", PublishStatus.LIVE.getId());
        header.variants.put(XF + "/mobile", PublishStatus.NOT_LIVE.getId());
        header.components.add(TEXT);
        header.usedOnPages.add("/content/northwind/en");
        header.usedOnLivePages = 1;
        r.fragments.add(header);
        FragmentInfo old = new FragmentInfo();
        old.path = OLD_XF;
        old.title = "Summer footer";
        old.site = "northwind";
        old.variants.put(OLD_XF + "/master", PublishStatus.NOT_LIVE.getId());
        r.fragments.add(old);
    }

    /** Usage from the pages: instances, pages by status, and use through components that inherit. */
    public static void usage(AuditResult r) {
        r.usage.clear();
        List<String> types = new ArrayList<String>();
        for (ComponentInfo c : r.components.components) {
            types.add(c.resourceType);
        }
        types.add("core/wcm/components/container/v1/container");
        for (String type : types) {
            ComponentUsage u = new ComponentUsage();
            u.resourceType = type;
            for (PageInfo page : r.pages) {
                Integer count = page.components.get(type);
                if (count != null) {
                    u.instances += count.intValue();
                    u.pages.add(page.path);
                    if (PublishStatus.isLive(page.status)) {
                        u.livePages++;
                    } else {
                        u.notLivePages++;
                    }
                }
            }
            for (ComponentInfo c : r.components.components) {
                if (c.superTypeChain.contains(type)) {
                    for (PageInfo page : r.pages) {
                        Integer count = page.components.get(c.resourceType);
                        u.indirectInstances += count == null ? 0 : count.intValue();
                    }
                }
            }
            if (HERO.equals(type)) {
                u.templates.add(ARTICLE);
            }
            if (TEXT.equals(type)) {
                u.templates.add(ARTICLE);
                u.experienceFragments.add(XF);
            }
            u.status = u.instances > 0 ? ComponentUsage.USED
                    : u.indirectInstances > 0 ? ComponentUsage.INDIRECT : ComponentUsage.UNUSED;
            u.policyAllowed = PROMO.equals(type) || HERO.equals(type) || TEXT.equals(type);
            r.usage.add(u);
        }
    }

    private static void unresolved(AuditResult r) {
        unresolved(r, GONE, UnresolvedType.UNRESOLVED, "/content/northwind/en/about");
        unresolved(r, "foundation/components/parbase", UnresolvedType.LEGACY, "/content/northwind/en/summer");
    }

    private static void unresolved(AuditResult r, String type, String kind, String page) {
        UnresolvedType t = new UnresolvedType();
        t.resourceType = type;
        t.kind = kind;
        t.count = 1;
        t.pageCount = 1;
        t.pages.add(page);
        r.unresolvedTypes.add(t);
    }
}
