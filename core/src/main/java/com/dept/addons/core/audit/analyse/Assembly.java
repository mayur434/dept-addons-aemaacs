package com.dept.addons.core.audit.analyse;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.component.ComponentAnalysis;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.component.Duplicates;
import com.dept.addons.core.audit.content.ContentData;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Turns what the stages stored into the result of a run, by the reference engine's rules (context.md, part 3, section 5).
 * Plain Java: it never sees the repository. Records are added first, then {@link #result()} draws the conclusions.
 */
final class Assembly {

    private static final String XF_TREE = "/content/experience-fragments/";
    private static final int NAMED = 5;

    private final AuditRequest request;
    private final AuditResult result = new AuditResult();
    private final boolean usageRead;
    private final boolean templatesRead;
    private final boolean fragmentsRead;
    private final boolean componentFilter;

    private List<ComponentInfo> allComponents = new ArrayList<ComponentInfo>();
    private ContentData.State state;
    private ContentData.Templates templates;
    /** Pages of the content folders, and pages of the Experience Fragment folders, by path. */
    private final SortedMap<String, ContentData.Page> pages = new TreeMap<String, ContentData.Page>();
    private final SortedMap<String, ContentData.Page> fragmentPages = new TreeMap<String, ContentData.Page>();
    /** Page path to resource type to number of nodes. */
    private final Map<String, Map<String, Integer>> nodes = new HashMap<String, Map<String, Integer>>();
    /** Page path to the fragment paths it names. */
    private final Map<String, Set<String>> references = new HashMap<String, Set<String>>();
    /** A string is kept once, however many records name it. */
    private final Map<String, String> strings = new HashMap<String, String>();

    /** What is known about the use of one resource type. */
    private static final class Use {
        int instances;
        final List<String> pages = new ArrayList<String>();
        int livePages;
        int notLivePages;
        final SortedSet<String> templates = new TreeSet<String>();
        final SortedSet<String> fragments = new TreeSet<String>();
    }

    private static final class Unresolved {
        int count;
        /** Every page and fragment it is on, and those the page status filter lets a report name. */
        final Set<String> pages = new HashSet<String>();
        final SortedSet<String> listed = new TreeSet<String>();
    }

    private final Map<String, Use> uses = new TreeMap<String, Use>();
    private final Map<String, Unresolved> unresolved = new TreeMap<String, Unresolved>();
    /** Fragment folder to the fragment, and variation path to its fragment folder. */
    private final SortedMap<String, FragmentInfo> fragments = new TreeMap<String, FragmentInfo>();
    private final Map<String, String> variationToFragment = new HashMap<String, String>();
    private final Set<String> projectTypes = new HashSet<String>();

    Assembly(String runId, AuditRequest request) {
        this.request = request;
        List<AuditStage> plan = request.plan();
        usageRead = plan.contains(AuditStage.USAGE);
        templatesRead = plan.contains(AuditStage.TEMPLATES);
        fragmentsRead = plan.contains(AuditStage.FRAGMENTS);
        componentFilter = !request.getComponents().isEmpty() || !request.getComponentGroups().isEmpty();
        result.runId = runId;
        result.focus = request.getFocus().getId();
        result.projects.addAll(request.getProjects());
        result.contentRoots.addAll(request.getContentRoots());
        result.experienceFragmentRoots.addAll(request.getExperienceFragmentRoots());
        result.leaveOutFolders.addAll(request.getLeaveOutFolders());
        result.componentFilter.addAll(request.getComponents());
        result.componentGroupFilter.addAll(request.getComponentGroups());
        result.templateFilter.addAll(request.getTemplates());
        result.pageStatus = request.getPageStatus().getId();
        result.componentsRead = plan.contains(AuditStage.COMPONENTS);
        result.usageRead = usageRead;
        result.templatesRead = templatesRead;
        result.fragmentsRead = fragmentsRead;
    }

    /** Every component the run read. */
    void components(List<ComponentInfo> components) {
        allComponents = components;
        for (ComponentInfo c : components) {
            projectTypes.add(c.resourceType);
        }
        result.components = ComponentAnalysis.of(components, request.getComponents(), request.getComponentGroups(),
                request.getFocus().fingerprintsComponents());
    }

    void content(ContentData.State read, ContentData.Templates found) {
        state = read;
        templates = found;
        result.contentReadAt = read.contentReadAt;
        for (Map.Entry<String, ContentData.Sample> sample : read.samples.entrySet()) {
            result.sampledFolders.add(String.format(java.util.Locale.ENGLISH, "%s (%d of %,d pages read)", sample.getKey(),
                    Integer.valueOf(sample.getValue().read.size()), Integer.valueOf(sample.getValue().pages)));
        }
        result.volume.indexHits = read.indexHits;
        result.volume.pages = read.pagesRead;
        result.volume.resourceTypes = read.queriedTypes.size();
        result.volume.pauses = read.pauses;
        result.volume.millisPaused = read.millisPaused;
        result.volume.incremental = !read.baseRun.isEmpty();
        result.volume.pagesReread = read.pagesReread;
        result.volume.pagesCarried = read.pagesCarried;
        result.volume.fullReadAt = read.baseRun.isEmpty() ? "" : read.fullReadAt;
    }

    void page(ContentData.Page page) {
        (page.fragment ? fragmentPages : pages).put(page.path, page);
        for (String target : page.references) {
            reference(new ContentData.Reference(page.path, target));
        }
    }

    void hit(ContentData.Hit hit) {
        String page = once(hit.page);
        Map<String, Integer> types = nodes.get(page);
        if (types == null) {
            types = new TreeMap<String, Integer>();
            nodes.put(page, types);
        }
        add(types, once(hit.type), hit.count);
    }

    void reference(ContentData.Reference reference) {
        Set<String> targets = references.get(reference.page);
        if (targets == null) {
            targets = new TreeSet<String>();
            references.put(once(reference.page), targets);
        }
        targets.add(once(reference.target));
    }

    /** Every page that was read, of the content folders and of the Experience Fragment folders. */
    List<ContentData.Page> readPages() {
        List<ContentData.Page> all = new ArrayList<ContentData.Page>(pages.values());
        all.addAll(fragmentPages.values());
        return all;
    }

    /** The nodes found, one record per page and type; made one at a time, as they are written. */
    Iterable<ContentData.Hit> readHits() {
        return () -> nodes.entrySet().stream()
                .flatMap(page -> page.getValue().entrySet().stream()
                        .map(type -> new ContentData.Hit(page.getKey(), type.getKey(), type.getValue().intValue())))
                .iterator();
    }

    AuditResult result() {
        if (state != null) {
            findFragments();
            countUse();
            describePages();
            if (usageRead) {
                describeUsage();
                describeUnresolved();
            }
            if (templatesRead) {
                describeTemplates();
            }
            if (fragmentsRead) {
                describeFragments();
            }
            explain();
        }
        if (result.components != null) {
            Map<String, Integer> instances = null;
            if (usageRead) {
                instances = new HashMap<String, Integer>();
                for (Map.Entry<String, Use> use : uses.entrySet()) {
                    instances.put(use.getKey(), Integer.valueOf(use.getValue().instances));
                }
            }
            Duplicates.advise(result.components.duplicates, instances);
        }
        count();
        return result;
    }

    /** Variations roll up to their fragment, the folder that holds them. */
    private void findFragments() {
        Map<String, List<ContentData.Page>> variations = new TreeMap<String, List<ContentData.Page>>();
        for (ContentData.Page page : fragmentPages.values()) {
            String folder = page.path.substring(0, page.path.lastIndexOf('/'));
            if (page.variant && folder.startsWith(XF_TREE) && folder.length() > XF_TREE.length()) {
                List<ContentData.Page> same = variations.get(folder);
                if (same == null) {
                    same = new ArrayList<ContentData.Page>();
                    variations.put(folder, same);
                }
                same.add(page);
                variationToFragment.put(page.path, folder);
            }
        }
        for (Map.Entry<String, List<ContentData.Page>> folder : variations.entrySet()) {
            FragmentInfo fragment = new FragmentInfo();
            fragment.path = folder.getKey();
            fragment.site = segment(fragment.path, XF_TREE);
            ContentData.Page master = folder.getValue().get(0);
            for (ContentData.Page variation : folder.getValue()) {
                fragment.variants.put(variation.path, variation.status);
                if (variation.path.endsWith("/master")) {
                    master = variation;
                }
                if (variation.lastModified.compareTo(fragment.lastModified) > 0) {
                    fragment.lastModified = variation.lastModified;
                }
            }
            ContentData.Page own = fragmentPages.get(fragment.path);
            fragment.title = firstText(own == null ? "" : own.title, master.title,
                    fragment.path.substring(fragment.path.lastIndexOf('/') + 1));
            fragments.put(fragment.path, fragment);
        }
    }

    /** The fragment a path points into: the path itself or the closest folder above it that is a fragment or a variation. */
    private String fragmentOf(String reference) {
        String path = reference;
        while (path.startsWith(XF_TREE)) {
            if (fragments.containsKey(path)) {
                return path;
            }
            String fragment = variationToFragment.get(path);
            if (fragment != null) {
                return fragment;
            }
            path = path.substring(0, path.lastIndexOf('/'));
        }
        return null;
    }

    private SortedSet<String> fragmentsNamed(Iterable<String> targets) {
        SortedSet<String> named = new TreeSet<String>();
        if (targets != null) {
            for (String target : targets) {
                String fragment = fragmentOf(target);
                if (fragment != null) {
                    named.add(fragment);
                }
            }
        }
        return named;
    }

    /** One instance per node: on pages, in fragment variations, and in the structure and initial content of templates. */
    private void countUse() {
        for (ContentData.Page page : pages.values()) {
            Map<String, Integer> types = nodes.get(page.path);
            if (types == null) {
                continue;
            }
            for (Map.Entry<String, Integer> type : types.entrySet()) {
                Use use = use(type.getKey());
                use.instances += type.getValue().intValue();
                if (shown(page.status)) {
                    use.pages.add(page.path);
                }
                if (PublishStatus.isLive(page.status)) {
                    use.livePages++;
                } else {
                    use.notLivePages++;
                }
                noteUnresolved(type.getKey(), type.getValue().intValue(), page.path, shown(page.status));
            }
        }
        for (Map.Entry<String, String> variation : variationToFragment.entrySet()) {
            Map<String, Integer> types = nodes.get(variation.getKey());
            if (types == null) {
                continue;
            }
            for (Map.Entry<String, Integer> type : types.entrySet()) {
                Use use = use(type.getKey());
                use.instances += type.getValue().intValue();
                use.fragments.add(variation.getValue());
                noteUnresolved(type.getKey(), type.getValue().intValue(), variation.getValue(), true);
            }
        }
        for (ContentData.Template template : templates.templates) {
            for (Map<String, Integer> part : parts(template)) {
                for (Map.Entry<String, Integer> type : part.entrySet()) {
                    Use use = use(type.getKey());
                    use.instances += type.getValue().intValue();
                    use.templates.add(template.path);
                }
            }
        }
    }

    private static List<Map<String, Integer>> parts(ContentData.Template template) {
        List<Map<String, Integer>> parts = new ArrayList<Map<String, Integer>>();
        parts.add(template.structure);
        parts.add(template.initial);
        return parts;
    }

    private Use use(String type) {
        Use use = uses.get(type);
        if (use == null) {
            use = new Use();
            uses.put(type, use);
        }
        return use;
    }

    private boolean isUnresolved(String type) {
        return !ComponentTypes.isLegacy(type) && !projectTypes.contains(type) && !isShipped(type);
    }

    /** Ships with AEM: by the reference engine's list, or because /libs defines it. */
    private boolean isShipped(String type) {
        return ComponentTypes.isShipped(type) || state.platformTypes.contains(type);
    }

    private void noteUnresolved(String type, int count, String page, boolean listed) {
        if (!usageRead || componentFilter || !(ComponentTypes.isLegacy(type) || isUnresolved(type))) {
            return;
        }
        Unresolved found = unresolved.get(type);
        if (found == null) {
            found = new Unresolved();
            unresolved.put(type, found);
        }
        found.count += count;
        found.pages.add(page);
        if (listed) {
            found.listed.add(page);
        }
    }

    private boolean shown(String status) {
        PageStatusFilter filter = request.getPageStatus();
        return filter == PageStatusFilter.ALL || PublishStatus.isLive(status) == (filter == PageStatusFilter.LIVE);
    }

    private void describePages() {
        for (ContentData.Page read : pages.values()) {
            if (!shown(read.status)) {
                continue;
            }
            PageInfo page = new PageInfo();
            page.path = read.path;
            page.title = read.title;
            page.site = segment(read.path, "/content/");
            page.language = read.language;
            page.template = read.template;
            page.resourceType = read.resourceType;
            page.status = read.status;
            page.lastModified = read.lastModified;
            page.liveCopy = read.liveCopy;
            Map<String, Integer> types = nodes.get(read.path);
            if (types != null) {
                page.components.putAll(types);
                for (Map.Entry<String, Integer> type : types.entrySet()) {
                    page.componentCount += type.getValue().intValue();
                    if (usageRead && !componentFilter && isUnresolved(type.getKey())) {
                        page.unresolvedComponents.add(type.getKey());
                    }
                }
            }
            if (fragmentsRead) {
                page.experienceFragments.addAll(fragmentsNamed(references.get(read.path)));
            }
            result.pages.add(page);
        }
    }

    private void describeUsage() {
        // a component receives the instances of every component built on it
        Map<String, Integer> indirect = new HashMap<String, Integer>();
        for (ComponentInfo c : allComponents) {
            Use use = uses.get(c.resourceType);
            if (use != null) {
                for (String ancestor : c.superTypeChain) {
                    add(indirect, ancestor, use.instances);
                }
            }
        }
        Set<String> allowedGroups = new HashSet<String>();
        for (String group : templates.policyGroups) {
            allowedGroups.add(group.toLowerCase(Locale.ROOT));
        }
        SortedMap<String, ComponentInfo> reported = new TreeMap<String, ComponentInfo>();
        for (ComponentInfo c : result.components.components) {
            reported.put(c.resourceType, c);
        }
        SortedSet<String> types = new TreeSet<String>(reported.keySet());
        if (!componentFilter) {
            for (String type : uses.keySet()) {
                if (isShipped(type)) {
                    types.add(type);
                }
            }
        }
        for (String type : types) {
            ComponentUsage usage = new ComponentUsage();
            usage.resourceType = type;
            Use use = uses.get(type);
            if (use != null) {
                usage.instances = use.instances;
                usage.pages.addAll(use.pages);
                usage.livePages = use.livePages;
                usage.notLivePages = use.notLivePages;
                usage.templates.addAll(use.templates);
                usage.experienceFragments.addAll(use.fragments);
            }
            Integer through = indirect.get(type);
            usage.indirectInstances = through == null ? 0 : through.intValue();
            usage.status = usage.instances > 0 ? ComponentUsage.USED
                    : usage.indirectInstances > 0 ? ComponentUsage.INDIRECT : ComponentUsage.UNUSED;
            ComponentInfo component = reported.get(type);
            String group = component == null ? "" : component.group;
            usage.policyAllowed = templates.policyComponents.contains(type)
                    || !group.isEmpty() && allowedGroups.contains(group.toLowerCase(Locale.ROOT));
            result.usage.add(usage);
        }
    }

    private void describeUnresolved() {
        for (Map.Entry<String, Unresolved> found : unresolved.entrySet()) {
            UnresolvedType type = new UnresolvedType();
            type.resourceType = found.getKey();
            type.kind = ComponentTypes.isLegacy(found.getKey()) ? UnresolvedType.LEGACY : UnresolvedType.UNRESOLVED;
            type.count = found.getValue().count;
            type.pageCount = found.getValue().pages.size();
            type.pages.addAll(found.getValue().listed);
            result.unresolvedTypes.add(type);
        }
        Collections.sort(result.unresolvedTypes, new Comparator<UnresolvedType>() {
            @Override
            public int compare(UnresolvedType a, UnresolvedType b) {
                int byCount = Integer.compare(b.count, a.count);
                return byCount != 0 ? byCount : a.resourceType.compareTo(b.resourceType);
            }
        });
    }

    private void describeTemplates() {
        SortedMap<String, TemplateInfo> found = new TreeMap<String, TemplateInfo>();
        for (ContentData.Template read : templates.templates) {
            TemplateInfo template = new TemplateInfo();
            template.path = read.path;
            template.name = read.name;
            template.title = read.title;
            template.kind = read.kind;
            template.status = read.status;
            template.templateType = read.templateType;
            template.allowedPaths.addAll(read.allowedPaths);
            template.structureComponents.addAll(read.structure.keySet());
            template.initialComponents.addAll(read.initial.keySet());
            template.policies.addAll(new TreeSet<String>(read.policies));
            template.allowedComponents.addAll(new TreeSet<String>(read.allowedComponents));
            template.allowedGroups.addAll(new TreeSet<String>(read.allowedGroups));
            template.experienceFragments.addAll(fragmentsNamed(read.references));
            found.put(template.path, template);
        }
        SortedMap<String, UnresolvedTemplate> missing = new TreeMap<String, UnresolvedTemplate>();
        for (ContentData.Page page : pages.values()) {
            if (page.template.isEmpty()) {
                continue;
            }
            TemplateInfo template = found.get(page.template);
            if (template != null) {
                if (shown(page.status)) {
                    template.usedByPages.add(page.path);
                }
                if (PublishStatus.isLive(page.status)) {
                    template.livePages++;
                } else {
                    template.notLivePages++;
                }
            } else {
                UnresolvedTemplate one = missing.get(page.template);
                if (one == null) {
                    one = new UnresolvedTemplate();
                    one.path = page.template;
                    missing.put(one.path, one);
                }
                one.pageCount++;
                if (shown(page.status)) {
                    one.pages.add(page.path);
                }
            }
        }
        result.templates.addAll(found.values());
        for (TemplateInfo template : result.templates) {
            template.fragmentVariations = variationsOf(template.path);
        }
        result.unresolvedTemplates.addAll(missing.values());
        // a stable sort: templates with as many pages stay in the order of their paths
        Collections.sort(result.unresolvedTemplates, new Comparator<UnresolvedTemplate>() {
            @Override
            public int compare(UnresolvedTemplate a, UnresolvedTemplate b) {
                return Integer.compare(b.pageCount, a.pageCount);
            }
        });
    }

    private void describeFragments() {
        for (ContentData.Page page : pages.values()) {
            for (String named : fragmentsNamed(references.get(page.path))) {
                FragmentInfo fragment = fragments.get(named);
                if (shown(page.status)) {
                    fragment.usedOnPages.add(page.path);
                }
                if (PublishStatus.isLive(page.status)) {
                    fragment.usedOnLivePages++;
                } else {
                    fragment.usedOnNotLivePages++;
                }
            }
        }
        for (ContentData.Template template : templates.templates) {
            for (String named : fragmentsNamed(template.references)) {
                fragments.get(named).usedInTemplates.add(template.path);
            }
        }
        Map<String, SortedSet<String>> inside = new HashMap<String, SortedSet<String>>();
        Map<String, SortedSet<String>> includedBy = new HashMap<String, SortedSet<String>>();
        for (Map.Entry<String, String> variation : variationToFragment.entrySet()) {
            Map<String, Integer> types = nodes.get(variation.getKey());
            if (types != null) {
                addAll(inside, variation.getValue(), types.keySet());
            }
            for (String named : fragmentsNamed(references.get(variation.getKey()))) {
                if (!named.equals(variation.getValue())) {
                    addAll(includedBy, named, Collections.singleton(variation.getValue()));
                }
            }
        }
        for (FragmentInfo fragment : fragments.values()) {
            Collections.sort(fragment.usedInTemplates);
            if (inside.containsKey(fragment.path)) {
                fragment.components.addAll(inside.get(fragment.path));
            }
            if (includedBy.containsKey(fragment.path)) {
                fragment.usedInFragments.addAll(includedBy.get(fragment.path));
            }
            result.fragments.add(fragment);
        }
    }

    /** The sentences about anything that limits what the result says. */
    private void explain() {
        result.warnings.addAll(state.warnings);
        if (request.getPageStatus() != PageStatusFilter.ALL) {
            result.warnings.add("Only pages that are " + (request.getPageStatus() == PageStatusFilter.LIVE ? "live" : "not live")
                    + " are listed. Whether something is used, and the counts, still cover every page that was read.");
        }
        if (usageRead) {
            result.warnings.add("Only the selected folders were searched; use anywhere else is not counted.");
            if (!fragmentsRead) {
                result.warnings.add("Experience Fragments were not read, so a component used only inside a fragment can show as unused.");
            }
            if (componentFilter) {
                result.warnings.add("A component filter was used: only the chosen components, and those built on them, were looked up. "
                        + "Pages without them are not listed, and unresolved and deprecated resource types were not looked for.");
            }
            int outside = 0;
            for (Map.Entry<String, Map<String, Integer>> page : nodes.entrySet()) {
                if (!pages.containsKey(page.getKey()) && !fragmentPages.containsKey(page.getKey())) {
                    for (Integer count : page.getValue().values()) {
                        outside += count.intValue();
                    }
                }
            }
            if (outside > 0) {
                result.warnings.add(outside + " component node(s) are stored below content that is not a page and were not counted.");
            }
            List<String> elsewhere = new ArrayList<String>();
            for (UnresolvedType type : result.unresolvedTypes) {
                if (state.otherAppTypes.contains(type.resourceType)) {
                    elsewhere.add(type.resourceType);
                }
            }
            if (!elsewhere.isEmpty()) {
                result.warnings.add(elsewhere.size() + " resource type(s) listed as unresolved exist under /apps but are not "
                        + "components of the selected projects: " + named(elsewhere) + ".");
            }
        }
        if (templatesRead && !fragmentsRead) {
            result.warnings.add("Experience Fragments were not read, so a template used only by fragments shows without pages.");
        }
        if (!request.getTemplates().isEmpty()) {
            result.warnings.add("A template filter was used: only pages made from the chosen templates were read.");
        }
        if (!result.unresolvedTemplates.isEmpty()) {
            int affected = 0;
            for (UnresolvedTemplate template : result.unresolvedTemplates) {
                affected += template.pageCount;
            }
            result.warnings.add(result.unresolvedTemplates.size() + " template(s) used by " + affected
                    + " page(s) were not found, so their structure and policies are not analysed. They are listed as issues.");
        }
        List<String> onlyFragments = new ArrayList<String>();
        for (TemplateInfo template : result.templates) {
            if (template.livePages + template.notLivePages == 0 && template.fragmentVariations > 0) {
                onlyFragments.add(template.path);
            }
        }
        if (!onlyFragments.isEmpty()) {
            result.warnings.add(onlyFragments.size() + " template(s) have no pages and are used by Experience Fragment variations only; "
                    + "they are not counted as unused: " + named(onlyFragments) + ".");
        }
    }

    private int variationsOf(String template) {
        int made = 0;
        for (String variation : variationToFragment.keySet()) {
            made += template.equals(fragmentPages.get(variation).template) ? 1 : 0;
        }
        return made;
    }

    private static String named(List<String> all) {
        String first = String.join(", ", all.subList(0, Math.min(NAMED, all.size())));
        return all.size() > NAMED ? first + " and " + (all.size() - NAMED) + " more" : first;
    }

    /** The headline counts. What the run did not look for has no count at all. */
    private void count() {
        Map<String, Integer> counts = result.counts;
        if (result.components != null) {
            counts.putAll(result.components.counts);
        }
        if (state == null) {
            return;
        }
        int live = 0;
        int withoutTemplate = 0;
        for (ContentData.Page page : pages.values()) {
            live += PublishStatus.isLive(page.status) ? 1 : 0;
            withoutTemplate += page.template.isEmpty() ? 1 : 0;
        }
        put(counts, "pages", result.pages.size());
        put(counts, "livePages", live);
        put(counts, "notLivePages", pages.size() - live);
        if (usageRead) {
            Map<String, Integer> statuses = new LinkedHashMap<String, Integer>();
            Map<String, ComponentUsage> byType = new HashMap<String, ComponentUsage>();
            for (ComponentUsage usage : result.usage) {
                byType.put(usage.resourceType, usage);
            }
            // components of the selected projects only: a component of AEM that content uses is not one of them
            for (ComponentInfo c : result.components.components) {
                add(statuses, byType.get(c.resourceType).status, 1);
            }
            put(counts, "usedComponents", statuses.get(ComponentUsage.USED));
            put(counts, "indirectComponents", statuses.get(ComponentUsage.INDIRECT));
            put(counts, "unusedComponents", statuses.get(ComponentUsage.UNUSED));
            if (!componentFilter) {
                int legacy = 0;
                for (UnresolvedType type : result.unresolvedTypes) {
                    legacy += UnresolvedType.LEGACY.equals(type.kind) ? 1 : 0;
                }
                put(counts, "unresolvedTypes", result.unresolvedTypes.size() - legacy);
                put(counts, "legacyTypes", legacy);
            }
        }
        if (templatesRead) {
            int unused = 0;
            int draft = 0;
            int disabled = 0;
            for (TemplateInfo template : result.templates) {
                unused += template.livePages + template.notLivePages == 0 && template.fragmentVariations == 0 ? 1 : 0;
                draft += "draft".equals(template.status) ? 1 : 0;
                disabled += "disabled".equals(template.status) ? 1 : 0;
            }
            put(counts, "templates", result.templates.size());
            put(counts, "unusedTemplates", unused);
            put(counts, "draftTemplates", draft);
            put(counts, "disabledTemplates", disabled);
            put(counts, "unresolvedTemplates", result.unresolvedTemplates.size());
            if (request.getTemplates().isEmpty()) {
                put(counts, "pagesWithoutTemplate", withoutTemplate);
            }
        }
        if (fragmentsRead) {
            int unused = 0;
            for (FragmentInfo fragment : result.fragments) {
                unused += fragment.usedOnLivePages + fragment.usedOnNotLivePages + fragment.usedInTemplates.size()
                        + fragment.usedInFragments.size() == 0 ? 1 : 0;
            }
            put(counts, "fragments", result.fragments.size());
            put(counts, "unusedFragments", unused);
        }
    }

    private static void put(Map<String, Integer> counts, String name, Integer value) {
        counts.put(name, value == null ? Integer.valueOf(0) : value);
    }

    private static void add(Map<String, Integer> counts, String key, int more) {
        Integer before = counts.get(key);
        counts.put(key, Integer.valueOf(more + (before == null ? 0 : before.intValue())));
    }

    private static void addAll(Map<String, SortedSet<String>> map, String key, java.util.Collection<String> values) {
        SortedSet<String> set = map.get(key);
        if (set == null) {
            set = new TreeSet<String>();
            map.put(key, set);
        }
        set.addAll(values);
    }

    private String once(String value) {
        String known = strings.get(value);
        if (known != null) {
            return known;
        }
        strings.put(value, value);
        return value;
    }

    /** The first name below a tree, such as the site of a page. */
    private static String segment(String path, String tree) {
        if (!path.startsWith(tree)) {
            return "";
        }
        String rest = path.substring(tree.length());
        int slash = rest.indexOf('/');
        return slash < 0 ? rest : rest.substring(0, slash);
    }

    private static String firstText(String... texts) {
        for (String text : texts) {
            if (!text.isEmpty()) {
                return text;
            }
        }
        return "";
    }
}
