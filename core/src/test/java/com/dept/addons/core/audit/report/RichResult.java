package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.ComponentAnalysis;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.component.Duplicates;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.summary.SampleResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A larger made-up result of four invented projects, always the same: every kind of component, copies that are identical,
 * near-identical and similar, pages of every status, and every kind of finding. Usage is worked out from the content, as the
 * analysis does it.
 */
final class RichResult {

    static final String[] PROJECTS = {"northwind", "bluefern", "harbourside", "lumen"};
    private static final String[] NAMES = {"hero", "teaser", "text", "image", "accordion", "carousel", "promo-banner",
        "product-list", "quote", "video-player", "store-locator", "newsletter-signup", "breadcrumb", "footer-links"};
    private static final String[] TOPICS = {"Coffee", "Teapots", "Mugs", "Recipes", "Stores", "Delivery", "Returns",
        "Careers", "Press", "Contact", "Gift cards", "Sustainability"};
    private static final String CORE = "core/wcm/components/";

    private final Random random = new Random(7);
    private final AuditResult result = new AuditResult();
    /** Template path to the resource types in its structure; fragment variation to its resource types. */
    private final Map<String, List<String>> inTemplates = new TreeMap<String, List<String>>();
    private final Map<String, List<String>> inFragments = new TreeMap<String, List<String>>();

    private RichResult() {
    }

    static AuditResult complete() {
        return of(200);
    }

    /** @param pages how many pages to make */
    static AuditResult of(int pages) {
        RichResult made = new RichResult();
        made.base();
        made.components();
        made.templates();
        made.fragments();
        made.pages(pages);
        made.usage();
        made.missing();
        return made.result;
    }

    private void base() {
        result.runId = "20261130-101500-0000feed";
        result.focus = "complete";
        result.projects.addAll(Arrays.asList(PROJECTS));
        for (String project : PROJECTS) {
            result.contentRoots.add("/content/" + project);
            result.experienceFragmentRoots.add("/content/experience-fragments/" + project);
        }
        result.contentReadAt = "2026-11-30T10:15:00Z";
        result.componentsRead = true;
        result.usageRead = true;
        result.templatesRead = true;
        result.fragmentsRead = true;
        result.warnings.add("Only the selected folders were searched; use anywhere else is not counted.");
    }

    private static String words(String name) {
        String text = name.replace('-', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private void components() {
        ComponentAnalysis analysis = new ComponentAnalysis();
        for (int p = 0; p < PROJECTS.length; p++) {
            String project = PROJECTS[p];
            for (int n = 0; n < NAMES.length; n++) {
                if ((p == 2 && n % 3 == 0) || (p == 3 && n % 2 == 0)) {
                    continue;
                }
                String type = project + "/components/content/" + NAMES[n];
                Classification kind = n % 5 == 0 ? Classification.CUSTOM : n % 5 == 1 || n % 5 == 2 ? Classification.PROXIED
                        : n % 5 == 3 ? Classification.PROXIED_CUSTOMIZED : Classification.CUSTOM;
                String[] chain = kind == Classification.CUSTOM ? new String[0]
                        : new String[] {CORE + NAMES[n] + "/v1/" + NAMES[n]};
                ComponentInfo c = SampleResult.component(analysis, type, words(NAMES[n]),
                        n == 6 && p > 1 ? "" : words(project) + " - Content", kind, chain);
                c.hasDialog = n % 7 != 4;
                c.dialogInherited = !c.hasDialog && kind != Classification.CUSTOM;
                c.hasReadme = n % 3 == 0;
                c.description = n % 4 == 0 ? "Shows the " + words(NAMES[n]).toLowerCase(Locale.ROOT) + " of a page" : "";
                if (n == 10) {
                    c.hasHtl = false;
                    c.hasJsp = true;
                    c.hasClassicDialog = true;
                }
                if (n == 11) {
                    c.superType = "foundation/components/parbase";
                    c.superTypeChain = new ArrayList<String>(Collections.singletonList(c.superType));
                }
                if (n == 1) {
                    c.coreVersionHint = ComponentTypes.coreVersionHint(c.superType);
                }
                // identical for most projects, one file apart for the third, half apart for the fourth
                boolean shared = n < 9;
                String own = shared ? NAMES[n] : project + NAMES[n];
                c.fileHashes.put(".content.xml", own + "-a");
                c.fileHashes.put("__NAME__.html", own + "-b");
                c.fileHashes.put("_cq_dialog/.content.xml", own + "-c" + (p == 2 && n % 2 == 1 ? "-changed" : ""));
                c.fileHashes.put("clientlib/css/styles.css", own + "-d" + (p == 3 ? "-changed" : ""));
                c.fileHashes.put("clientlib/js/script.js", own + "-e" + (p == 3 ? "-changed" : ""));
                c.fileHashes.put("README.md", own + "-f");
            }
        }
        ComponentInfo overlay = SampleResult.component(analysis, "northwind/components/content/overlaid-title", "Title",
                "Northwind - Content", Classification.OOTB);
        overlay.hasDialog = true;
        // a chain deeper than three, and an unused component that policies still allow
        ComponentInfo deep = SampleResult.component(analysis, "bluefern/components/content/campaign-teaser", "Campaign teaser",
                "Bluefern - Content", Classification.PROXIED_CUSTOMIZED, "bluefern/components/content/quote",
                "bluefern/components/content/teaser", "northwind/components/content/teaser", CORE + "teaser/v1/teaser");
        deep.dialogInherited = true;
        SampleResult.component(analysis, "lumen/components/content/retired-widget", "Retired widget", "Lumen - Content",
                Classification.CUSTOM);
        analysis.duplicates.addAll(Duplicates.detect(analysis.components, Duplicates.THRESHOLD));
        analysis.crossSiteReuse.addAll(Duplicates.acrossSites(analysis.components));
        analysis.duplicatesChecked = true;
        result.components = analysis;
    }

    private String template(String project, String name) {
        return "/conf/" + project + "/settings/wcm/templates/" + name;
    }

    private void templates() {
        for (String project : PROJECTS) {
            addTemplate(template(project, "article-page"), "Article page", TemplateInfo.EDITABLE, "enabled", project);
            addTemplate(template(project, "landing-page"), "Landing page", TemplateInfo.EDITABLE,
                    "bluefern".equals(project) ? "draft" : "enabled", project);
            addTemplate(template(project, "spare-page"), "Spare page", TemplateInfo.EDITABLE, "disabled", project);
        }
        addTemplate("/apps/lumen/templates/campaign", "Campaign (old)", TemplateInfo.STATIC, "n/a", "lumen");
    }

    private void addTemplate(String path, String title, String kind, String status, String project) {
        TemplateInfo t = new TemplateInfo();
        t.path = path;
        t.name = path.substring(path.lastIndexOf('/') + 1);
        t.title = title;
        t.kind = kind;
        t.status = status;
        if (TemplateInfo.EDITABLE.equals(kind)) {
            List<String> structure = Collections.singletonList(project + "/components/content/text");
            t.structureComponents.addAll(structure);
            inTemplates.put(path, structure);
            t.policies.add("/conf/" + project + "/settings/wcm/policies/" + t.name);
            t.allowedGroups.add(words(project) + " - Content");
            t.allowedComponents.add(project + "/components/content/hero");
        }
        result.templates.add(t);
    }

    private void fragments() {
        for (int p = 0; p < PROJECTS.length; p++) {
            for (String name : new String[] {"header", "footer", "old-offer"}) {
                if (p > 1 && "footer".equals(name)) {
                    continue;
                }
                FragmentInfo f = new FragmentInfo();
                f.path = "/content/experience-fragments/" + PROJECTS[p] + "/en/" + name;
                f.title = words(name);
                f.site = PROJECTS[p];
                f.variants.put(f.path + "/master", (p % 2 == 0 ? PublishStatus.LIVE : PublishStatus.NOT_LIVE).getId());
                f.lastModified = "2026-09-0" + (p + 1) + "T07:45:00.000+02:00";
                String type = PROJECTS[p] + "/components/content/teaser";
                f.components.add(type);
                inFragments.put(f.path, Collections.singletonList(type));
                if ("footer".equals(name)) {
                    f.usedInTemplates.add(template(PROJECTS[p], "article-page"));
                }
                result.fragments.add(f);
            }
        }
    }

    private void pages(int count) {
        List<String> types = new ArrayList<String>();
        for (ComponentInfo c : result.components.components) {
            // the rarely used ones are left off the pages
            if (!c.name.endsWith("retired-widget") && !c.name.endsWith("footer-links") && !c.name.endsWith("overlaid-title")) {
                types.add(c.resourceType);
            }
        }
        for (int i = 0; i < count; i++) {
            String project = PROJECTS[i % 7 % PROJECTS.length];
            PageInfo page = new PageInfo();
            String topic = TOPICS[i % TOPICS.length];
            page.path = "/content/" + project + "/en/" + topic.toLowerCase(Locale.ROOT).replace(' ', '-') + "-" + i;
            page.title = topic + " " + i;
            page.site = project;
            page.language = "en";
            page.template = i % 41 == 0 ? "" : i % 29 == 0 ? template(project, "removed-page")
                    : i % 23 == 0 && "lumen".equals(project) ? "/apps/lumen/templates/campaign"
                    : template(project, i % 3 == 0 ? "landing-page" : "article-page");
            page.status = (i % 5 == 0 ? PublishStatus.NOT_LIVE : i % 11 == 0 ? PublishStatus.LIVE_CHANGED : PublishStatus.LIVE)
                    .getId();
            page.lastModified = i % 13 == 0 ? "" : "2026-10-" + (10 + i % 18) + "T08:30:00.000Z";
            page.liveCopy = i % 17 == 0;
            add(page, project + "/components/content/text", 1 + random.nextInt(3));
            List<String> own = new ArrayList<String>();
            for (String type : types) {
                if (type.startsWith(project + "/")) {
                    own.add(type);
                }
            }
            for (int c = 0; c < 4; c++) {
                add(page, own.get(random.nextInt(own.size())), 1);
            }
            if (i % 19 == 0) {
                add(page, "northwind/components/content/teaser", 1);
            }
            if (i % 31 == 0) {
                add(page, project + "/components/content/countdown", 2);
                page.unresolvedComponents.add(project + "/components/content/countdown");
            }
            if (i % 37 == 0) {
                add(page, "foundation/components/parbase", 1);
            }
            add(page, CORE + "container/v1/container", 1);
            if (i % 4 == 0) {
                page.experienceFragments.add("/content/experience-fragments/" + project + "/en/header");
            }
            result.pages.add(page);
        }
        Collections.sort(result.pages, (a, b) -> a.path.compareTo(b.path));
        Collections.sort(result.templates, (a, b) -> a.path.compareTo(b.path));
        Map<String, UnresolvedTemplate> missing = new TreeMap<String, UnresolvedTemplate>();
        for (PageInfo page : result.pages) {
            boolean live = PublishStatus.isLive(page.status);
            boolean found = false;
            for (TemplateInfo t : result.templates) {
                if (t.path.equals(page.template)) {
                    found = true;
                    t.usedByPages.add(page.path);
                    t.livePages += live ? 1 : 0;
                    t.notLivePages += live ? 0 : 1;
                }
            }
            if (!found && !page.template.isEmpty()) {
                UnresolvedTemplate one = missing.computeIfAbsent(page.template, path -> {
                    UnresolvedTemplate made = new UnresolvedTemplate();
                    made.path = path;
                    return made;
                });
                one.pageCount++;
                one.pages.add(page.path);
            }
            for (FragmentInfo f : result.fragments) {
                if (page.experienceFragments.contains(f.path)) {
                    f.usedOnPages.add(page.path);
                    f.usedOnLivePages += live ? 1 : 0;
                    f.usedOnNotLivePages += live ? 0 : 1;
                }
            }
        }
        result.unresolvedTemplates.addAll(missing.values());
    }

    private static void add(PageInfo page, String type, int count) {
        page.components.merge(type, Integer.valueOf(count), Integer::sum);
        page.componentCount += count;
    }

    private void usage() {
        TreeSet<String> types = new TreeSet<String>();
        for (ComponentInfo c : result.components.components) {
            types.add(c.resourceType);
        }
        types.add(CORE + "container/v1/container");
        types.add("foundation/components/parbase");
        for (String type : types) {
            ComponentUsage u = new ComponentUsage();
            u.resourceType = type;
            for (PageInfo page : result.pages) {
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
            for (Map.Entry<String, List<String>> t : inTemplates.entrySet()) {
                if (t.getValue().contains(type)) {
                    u.instances++;
                    u.templates.add(t.getKey());
                }
            }
            for (Map.Entry<String, List<String>> f : inFragments.entrySet()) {
                if (f.getValue().contains(type)) {
                    u.instances++;
                    u.experienceFragments.add(f.getKey());
                }
            }
            result.usage.add(u);
        }
        for (ComponentUsage u : result.usage) {
            for (ComponentInfo c : result.components.components) {
                if (c.superTypeChain.contains(u.resourceType)) {
                    for (ComponentUsage child : result.usage) {
                        u.indirectInstances += child.resourceType.equals(c.resourceType) ? child.instances : 0;
                    }
                }
            }
            u.status = u.instances > 0 ? ComponentUsage.USED
                    : u.indirectInstances > 0 ? ComponentUsage.INDIRECT : ComponentUsage.UNUSED;
            u.policyAllowed = u.resourceType.endsWith("retired-widget") || u.resourceType.endsWith("/hero");
        }
    }

    private void missing() {
        Map<String, UnresolvedType> found = new TreeMap<String, UnresolvedType>();
        for (PageInfo page : result.pages) {
            for (Map.Entry<String, Integer> type : page.components.entrySet()) {
                boolean legacy = ComponentTypes.isLegacy(type.getKey());
                if (legacy || page.unresolvedComponents.contains(type.getKey())) {
                    UnresolvedType one = found.computeIfAbsent(type.getKey(), name -> {
                        UnresolvedType made = new UnresolvedType();
                        made.resourceType = name;
                        made.kind = legacy ? UnresolvedType.LEGACY : UnresolvedType.UNRESOLVED;
                        return made;
                    });
                    one.count += type.getValue().intValue();
                    one.pageCount++;
                    one.pages.add(page.path);
                }
            }
        }
        // one of the missing components is also inside a fragment, which counts as a place of use
        UnresolvedType first = found.values().stream().filter(type -> UnresolvedType.UNRESOLVED.equals(type.kind))
                .findFirst().orElseThrow(IllegalStateException::new);
        first.pages.add(result.fragments.get(0).path);
        first.count++;
        first.pageCount++;
        Collections.sort(first.pages);
        result.unresolvedTypes.addAll(found.values());
    }
}
