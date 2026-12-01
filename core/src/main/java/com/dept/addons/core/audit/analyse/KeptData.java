package com.dept.addons.core.audit.analyse;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.component.ComponentAnalysis;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.content.ContentData;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.AddonVersion;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.common.validation.PathPolicy;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * What a run keeps of what it read ({@code reuse-data/} below its record), and the analysis of a narrower question from it.
 * The stored result of a run cannot simply be cut down: counts, duplicates and templates are drawn from everything read. So
 * the records themselves are kept, cut to what a run of the narrower question would have read, and analysed by the same
 * {@link Assembly}. Which questions that is exact for is decided by {@code audit.reuse.Reuse}; this class relies on it.
 */
public final class KeptData {

    private static final String COMPONENTS = "reuse-data/components.json.gz";
    private static final String STATE = "reuse-data/content-state.json.gz";
    private static final String TEMPLATES = "reuse-data/templates.json.gz";
    private static final String PAGES = "reuse-data/pages.ndjson.gz";
    private static final String HITS = "reuse-data/usage.ndjson.gz";
    private static final String REFERENCES = "reuse-data/references.ndjson.gz";
    private static final Type COMPONENT_LIST = new TypeToken<List<ComponentInfo>>() { }.getType();

    /** As {@code content.TemplateReader} looks for configurations and static templates. */
    private static final int TEMPLATE_DEPTH = 3;
    private static final List<String> NOT_TEMPLATE_FOLDERS =
            Arrays.asList("components", "clientlibs", "install", "osgiconfig", "i18n");
    private static final String EDITABLE_TEMPLATES = "/settings/wcm/templates/";

    /** How far below a folder of the request a narrower folder is remembered, and how many at most. */
    private static final int NARROWER_DEPTH = 4;
    private static final int MAX_NARROWER = 5000;

    private KeptData() {
    }

    /** True when this version of the add-on read for the run from its start: only then may its data be reused. */
    static boolean wanted(ResourceResolver resolver, String runId) {
        AuditRun run = RunStore.find(resolver, runId);
        return run != null && run.getBasedOnRunId() == null && AddonVersion.current().equals(run.getAddonVersion());
    }

    /** Before the analysis, which drops the fingerprints of what it reports. */
    static void keepComponents(ResourceResolver resolver, String runId, List<ComponentInfo> components) throws IOException {
        RunFiles.write(resolver, runId, COMPONENTS, components);
    }

    /**
     * Stores the rest and, last, the facts; commits.
     *
     * @param state null for a run that read no content
     */
    static void keep(ResourceResolver resolver, String runId, AuditRequest request, List<ComponentInfo> components,
            ContentData.State state, ContentData.Templates templates, Assembly assembly, List<ContentData.Reference> references)
            throws IOException {
        ReuseFacts facts = new ReuseFacts();
        facts.addonVersion = AddonVersion.current();
        for (ComponentInfo c : components) {
            if ((ComponentTypes.isShipped(c.resourceType) || c.resourceType.startsWith("core/"))
                    && !facts.platformLikeProjects.contains(c.site)) {
                facts.platformLikeProjects.add(c.site);
            }
        }
        if (state == null) {
            AuditRun run = RunStore.find(resolver, runId);
            facts.readAt = run == null || run.getStartedAt() == null ? "" : run.getStartedAt().toString();
        } else {
            facts.readAt = state.contentReadAt;
            describe(facts, request, state, templates, assembly);
            ContentData.State kept = new ContentData.State();
            kept.contentReadAt = state.contentReadAt;
            kept.warnings = state.warnings;
            kept.platformTypes = state.platformTypes;
            kept.otherAppTypes = state.otherAppTypes;
            kept.types = state.types;
            RunFiles.writeLines(resolver, runId, PAGES, assembly.readPages());
            RunFiles.writeLines(resolver, runId, HITS, assembly.readHits());
            RunFiles.writeLines(resolver, runId, REFERENCES, references);
            RunFiles.write(resolver, runId, TEMPLATES, templates);
            RunFiles.write(resolver, runId, STATE, kept);
        }
        RunFiles.write(resolver, runId, ReuseFacts.FILE, facts);
    }

    private static void describe(ReuseFacts facts, AuditRequest request, ContentData.State state, ContentData.Templates templates,
            Assembly assembly) {
        facts.readWarnings = !state.warnings.isEmpty();
        facts.ownConfigurations = true;
        for (String configuration : state.configurations) {
            facts.ownConfigurations &= isOwnConfiguration(configuration, request.getProjects());
        }
        facts.ownTemplates = true;
        for (ContentData.Template template : templates.templates) {
            facts.templates.add(template.path);
            facts.ownTemplates &= isOwnTemplate(template.path, request.getProjects());
            facts.platformTypesInTemplates |= !Collections.disjoint(template.structure.keySet(), state.platformTypes)
                    || !Collections.disjoint(template.initial.keySet(), state.platformTypes);
        }
        SortedSet<String> pages = new TreeSet<String>();
        for (ContentData.Page page : assembly.readPages()) {
            pages.add(page.path);
        }
        List<String> folders = folders(request);
        // sorted, so the folder above a page comes before the page
        for (String page : pages) {
            String parent = page.substring(0, page.lastIndexOf('/'));
            for (String folder : folders) {
                boolean below = page.startsWith(folder + "/")
                        && page.substring(folder.length() + 1).split("/").length <= NARROWER_DEPTH;
                if (below && (parent.equals(folder) || facts.narrowerFolders.contains(parent))
                        && facts.narrowerFolders.size() < MAX_NARROWER) {
                    facts.narrowerFolders.add(page);
                }
            }
        }
    }

    /** {@code /conf/<project>} of a selected project, or a folder at most three levels below it. */
    static boolean isOwnConfiguration(String path, List<String> projects) {
        String[] parts = path.split("/", -1);
        if (parts.length < 3 || parts.length > 3 + TEMPLATE_DEPTH || !parts[0].isEmpty() || !"conf".equals(parts[1])
                || !projects.contains(parts[2])) {
            return false;
        }
        for (int i = 3; i < parts.length; i++) {
            if ("settings".equals(parts[i]) || parts[i].contains(":")) {
                return false;
            }
        }
        return true;
    }

    /** An editable template of such a configuration, or a static template where a project keeps them. */
    static boolean isOwnTemplate(String path, List<String> projects) {
        int editable = path.indexOf(EDITABLE_TEMPLATES);
        if (editable >= 0) {
            String name = path.substring(editable + EDITABLE_TEMPLATES.length());
            return name.indexOf('/') < 0 && !name.contains(":") && isOwnConfiguration(path.substring(0, editable), projects);
        }
        // /apps/<project>/[folder/[folder/]]templates/<name>
        String[] parts = path.split("/", -1);
        int folder = parts.length - 2;
        if (folder < 3 || folder > 2 + TEMPLATE_DEPTH || !parts[0].isEmpty() || !"apps".equals(parts[1])
                || !projects.contains(parts[2]) || !"templates".equals(parts[folder]) || parts[folder + 1].contains(":")) {
            return false;
        }
        for (int i = 3; i < folder; i++) {
            if (NOT_TEMPLATE_FOLDERS.contains(parts[i]) || "templates".equals(parts[i]) || parts[i].contains(":")) {
                return false;
            }
        }
        return true;
    }

    private static List<String> folders(AuditRequest request) {
        List<String> folders = new ArrayList<String>(request.getContentRoots());
        folders.addAll(request.getExperienceFragmentRoots());
        return folders;
    }

    private static boolean isUnder(String path, List<String> folders) {
        for (String folder : folders) {
            if (PathPolicy.isUnder(path, folder)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The result a run of {@code request} would have produced from what the source run read, except for the read volume,
     * which is nothing. The repository is read below the source run's record only.
     *
     * @return null when stopped before it was complete
     * @throws IOException if the kept data is missing or cannot be read
     */
    public static AuditResult replay(ResourceResolver resolver, String sourceRunId, String runId, final AuditRequest request,
            BooleanSupplier stop) throws IOException {
        final Assembly assembly = new Assembly(runId, request);
        final List<AuditStage> plan = request.plan();
        List<ComponentInfo> components = new ArrayList<ComponentInfo>();
        if (plan.contains(AuditStage.COMPONENTS)) {
            List<ComponentInfo> kept = required(RunFiles.<List<ComponentInfo>>read(resolver, sourceRunId, COMPONENTS, COMPONENT_LIST),
                    sourceRunId);
            // project by project in the order of the request, as the components stage reads them
            for (String project : request.getProjects()) {
                for (ComponentInfo c : kept) {
                    if (project.equals(c.site)) {
                        components.add(c);
                    }
                }
            }
            assembly.components(components);
        }
        if (stop.getAsBoolean()) {
            return null;
        }
        if (request.getFocus().readsContent() && !content(resolver, sourceRunId, request, assembly, components, stop)) {
            return null;
        }
        return assembly.result();
    }

    private static boolean content(ResourceResolver resolver, String sourceRunId, final AuditRequest request,
            final Assembly assembly, List<ComponentInfo> components, BooleanSupplier stop) throws IOException {
        List<AuditStage> plan = request.plan();
        final boolean usage = plan.contains(AuditStage.USAGE);
        final boolean fragments = plan.contains(AuditStage.FRAGMENTS);
        final List<String> folders = folders(request);
        final Set<String> wanted = usage ? wantedTypes(request, components) : null;
        ContentData.State kept = required(RunFiles.<ContentData.State>read(resolver, sourceRunId, STATE, ContentData.State.class),
                sourceRunId);
        ContentData.Templates templates = required(
                RunFiles.<ContentData.Templates>read(resolver, sourceRunId, TEMPLATES, ContentData.Templates.class), sourceRunId);

        // nothing is read now, so the read volume stays at nothing
        ContentData.State state = new ContentData.State();
        state.contentReadAt = kept.contentReadAt;
        state.warnings = kept.warnings;
        // only the usage of every component looks up where the types it finds are defined
        if (usage && wanted == null) {
            state.platformTypes = platformTypes(kept, folders);
            state.otherAppTypes = kept.otherAppTypes;
        }
        if (!request.getTemplates().isEmpty()) {
            List<ContentData.Template> chosen = new ArrayList<ContentData.Template>();
            for (ContentData.Template template : templates.templates) {
                if (request.getTemplates().contains(template.path)) {
                    chosen.add(template);
                }
            }
            templates.templates = chosen;
        }
        assembly.content(state, templates);

        final Set<String> pagesWithWanted = new HashSet<String>();
        // without usage, only what is inside the fragments themselves is looked up, and without fragments nothing
        final List<String> searched = usage ? folders : request.getExperienceFragmentRoots();
        if (usage || fragments) {
            lines(resolver, sourceRunId, HITS, ContentData.Hit.class, new Consumer<ContentData.Hit>() {
                @Override
                public void accept(ContentData.Hit hit) {
                    if (isUnder(hit.page, searched) && (wanted == null || wanted.contains(hit.type))) {
                        pagesWithWanted.add(hit.page);
                        assembly.hit(hit);
                    }
                }
            });
        }
        if (stop.getAsBoolean()) {
            return false;
        }
        lines(resolver, sourceRunId, PAGES, ContentData.Page.class, new Consumer<ContentData.Page>() {
            @Override
            public void accept(ContentData.Page page) {
                if (isUnder(page.path, folders) && (wanted == null || pagesWithWanted.contains(page.path))
                        && (request.getTemplates().isEmpty() || request.getTemplates().contains(page.template))) {
                    page.fragment = isUnder(page.path, request.getExperienceFragmentRoots());
                    page.variant &= page.fragment;
                    assembly.page(page);
                }
            }
        });
        if (fragments) {
            lines(resolver, sourceRunId, REFERENCES, ContentData.Reference.class, new Consumer<ContentData.Reference>() {
                @Override
                public void accept(ContentData.Reference reference) {
                    if (isUnder(reference.page, folders)) {
                        assembly.reference(reference);
                    }
                }
            });
        }
        return !stop.getAsBoolean();
    }

    /** With a component filter, the chosen components and those built on them, as the usage stage; null without one. */
    private static Set<String> wantedTypes(AuditRequest request, List<ComponentInfo> components) {
        if (request.getComponents().isEmpty() && request.getComponentGroups().isEmpty()) {
            return null;
        }
        Set<String> chosen = new HashSet<String>();
        for (ComponentInfo c : components) {
            if (ComponentAnalysis.selected(c, request.getComponents(), request.getComponentGroups())) {
                chosen.add(c.resourceType);
            }
        }
        Set<String> wanted = new HashSet<String>(chosen);
        for (ComponentInfo c : components) {
            if (!Collections.disjoint(chosen, c.superTypeChain)) {
                wanted.add(c.resourceType);
            }
        }
        return wanted;
    }

    /**
     * The types under /libs a run of these folders would have found. Where the source run counted the types of exactly these
     * folders, only those; for narrower folders all of them, which coverage allows only while no template holds one.
     */
    private static Set<String> platformTypes(ContentData.State kept, List<String> folders) {
        if (!kept.types.keySet().containsAll(folders)) {
            return kept.platformTypes;
        }
        Set<String> found = new HashSet<String>();
        for (String folder : folders) {
            for (Map.Entry<String, Long> type : kept.types.get(folder).entrySet()) {
                found.add(ComponentTypes.normalise(type.getKey()));
            }
        }
        Set<String> types = new LinkedHashSet<String>(kept.platformTypes);
        types.retainAll(found);
        return types;
    }

    private static <T> T required(T value, String sourceRunId) throws IOException {
        if (value == null) {
            throw new IOException("The kept data of run " + sourceRunId + " is incomplete");
        }
        return value;
    }

    private static <T> void lines(ResourceResolver resolver, String sourceRunId, String name, Class<T> type, Consumer<? super T> each)
            throws IOException {
        if (!RunFiles.readLines(resolver, sourceRunId, name, type, each)) {
            throw new IOException("The kept data of run " + sourceRunId + " is incomplete: " + name);
        }
    }
}
