package com.dept.addons.core.audit.content;

import com.day.cq.replication.ReplicationStatus;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.query.AuditQuery;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.common.validation.PathPolicy;
import java.io.IOException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ValueMap;

/**
 * The pages of a run: which they are comes from an index, and of each only the {@code jcr:content} node is read. Pages are
 * read in the order of their paths, so a repeated stage goes on after the last one it saved.
 */
final class PageReader {

    private static final Pattern VARIANT_TEMPLATE = Pattern.compile("xf-[a-z]+-variation|xf-web-variation");
    private static final String VARIANT_COMPONENT = "experience-fragments/components/xfpage";

    private final Reading reading;
    private final Partitions partitions;
    private final ContentStages.Environment environment;

    PageReader(Reading reading, Partitions partitions, ContentStages.Environment environment) {
        this.reading = reading;
        this.partitions = partitions;
        this.environment = environment;
    }

    void read() throws RepositoryException, IOException {
        ContentData.State state = reading.data.state;
        if (state.pagesDone) {
            return;
        }
        Samples.choose(reading);
        reading.startListingPages();
        Set<String> templates = new HashSet<String>(reading.request.getTemplates());
        SortedSet<String> paths;
        if (!reading.request.getComponents().isEmpty() || !reading.request.getComponentGroups().isEmpty()) {
            paths = pagesWithTheChosenComponents();
        } else if (!templates.isEmpty()) {
            paths = pagesOfTheChosenTemplates();
        } else {
            paths = allPages();
        }
        reading.endListingPages();
        // the pages that stand for a folder of generated pages are read like the others
        paths.addAll(Samples.pages(state));
        refuseMorePagesThanAllowed(paths);
        for (String path : paths) {
            if (path.compareTo(state.lastPage) <= 0) {
                continue;
            }
            ContentData.Page page = page(path);
            if (page != null && (templates.isEmpty() || templates.contains(page.template))) {
                reading.data.add(StageData.PAGES, page);
                state.pagesRead++;
            }
            state.lastPage = path;
            reading.data.checkpointIfDue();
        }
        for (String folder : reading.folders()) {
            inheritedConfigurations(folder);
        }
        for (String folder : reading.request.getSampleFolders()) {
            inheritedConfigurations(folder);
        }
        state.pagesDone = true;
        reading.data.checkpoint();
    }

    /** The folders of the request are listed with the pages, whether or not they are pages themselves. */
    private void refuseMorePagesThanAllowed(Set<String> paths) {
        if (paths.size() > reading.limits.pages + reading.folders().size()) {
            throw new EndRun("Stopped: the selected folders hold more than "
                    + String.format(Locale.ENGLISH, "%,d", Integer.valueOf(reading.limits.pages))
                    + " pages, which is more than one run may read. Choose smaller folders or fewer projects.");
        }
    }

    private SortedSet<String> allPages() throws RepositoryException, IOException {
        final SortedSet<String> paths = new TreeSet<String>();
        for (String folder : reading.folders()) {
            // a search below a folder leaves the folder itself out, and it may well be a page
            paths.add(folder);
            // listing is quick and is simply repeated with the stage, so its progress is not saved
            partitions.search(AuditQuery.PAGES, folder, null, null, new HashSet<String>(), new HashSet<String>(),
                    new Consumer<List<String>>() {
                        @Override
                        public void accept(List<String> found) {
                            paths.addAll(found);
                            refuseMorePagesThanAllowed(paths);
                        }
                    });
        }
        return paths;
    }

    private SortedSet<String> pagesOfTheChosenTemplates() throws RepositoryException, IOException {
        final SortedSet<String> paths = new TreeSet<String>();
        for (String folder : reading.request.getContentRoots()) {
            paths.add(folder);
            for (String template : reading.request.getTemplates()) {
                partitions.search(AuditQuery.PAGES_OF_TEMPLATE, folder, template, null, new HashSet<String>(), new HashSet<String>(),
                        new Consumer<List<String>>() {
                            @Override
                            public void accept(List<String> found) {
                                for (String content : found) {
                                    String page = Reading.pageOf(content);
                                    if (page != null) {
                                        paths.add(page);
                                    }
                                }
                            }
                        });
            }
        }
        return paths;
    }

    private SortedSet<String> pagesWithTheChosenComponents() throws IOException {
        final SortedSet<String> paths = new TreeSet<String>();
        reading.data.each(StageData.USAGE, ContentData.Hit.class, new Consumer<ContentData.Hit>() {
            @Override
            public void accept(ContentData.Hit hit) {
                paths.add(hit.page);
            }
        });
        return paths;
    }

    /** The page at this path, or null when there is none: a node with content that is not a page does not count. */
    private ContentData.Page page(String path) {
        reading.read();
        Resource resource = reading.resolver.getResource(path);
        if (resource == null || !"cq:Page".equals(resource.getValueMap().get("jcr:primaryType", String.class))) {
            return null;
        }
        Resource content = resource.getChild("jcr:content");
        if (content == null) {
            return null;
        }
        ValueMap values = content.getValueMap();
        ContentData.Page page = new ContentData.Page();
        page.path = path;
        page.title = values.get("jcr:title", "");
        page.template = values.get("cq:template", "");
        page.resourceType = ComponentTypes.normalise(values.get("sling:resourceType", ""));
        Calendar modified = values.get("cq:lastModified", Calendar.class);
        // whole seconds, so that the texts sort as the times do
        page.lastModified = modified == null ? "" : modified.toInstant().truncatedTo(ChronoUnit.SECONDS).toString();
        page.status = status(content, modified).getId();
        Locale language = environment.languages.apply(resource);
        page.language = language == null ? "" : language.toString();
        page.liveCopy = environment.liveCopies.hasLiveRelationship(content);
        for (String folder : reading.request.getExperienceFragmentRoots()) {
            page.fragment |= PathPolicy.isUnder(path, folder);
        }
        page.variant = page.fragment && (values.containsKey("cq:xfVariantType") || values.containsKey("cq:xfMasterVariation")
                || page.resourceType.contains(VARIANT_COMPONENT) || VARIANT_TEMPLATE.matcher(page.template).find());
        page.references = references(values);
        configuration(values);
        configuration(resource.getValueMap());
        return page;
    }

    /** "Live" is the last publication action recorded on Author; Publish is never asked, and no user is read. */
    private static PublishStatus status(Resource content, Calendar modified) {
        ReplicationStatus replication = content.adaptTo(ReplicationStatus.class);
        if (replication == null || !replication.isActivated()) {
            return PublishStatus.NOT_LIVE;
        }
        Calendar published = replication.getLastPublished();
        return modified != null && published != null && modified.after(published) ? PublishStatus.LIVE_CHANGED : PublishStatus.LIVE;
    }

    private static List<String> references(ValueMap values) {
        Set<String> references = new LinkedHashSet<String>();
        for (Map.Entry<String, Object> property : values.entrySet()) {
            String name = property.getKey();
            if ("sling:resourceType".equals(name) || "sling:resourceSuperType".equals(name)) {
                continue;
            }
            Object value = property.getValue();
            for (Object one : value instanceof Object[] ? (Object[]) value : new Object[] {value}) {
                if (one instanceof String) {
                    String reference = Reading.fragmentReference((String) one);
                    if (reference != null) {
                        references.add(reference);
                    }
                }
            }
        }
        return new ArrayList<String>(references);
    }

    private void configuration(ValueMap values) {
        String configuration = values.get("cq:conf", String.class);
        if (configuration != null && PathPolicy.check(configuration, PathPolicy.Kind.CONF) == null) {
            reading.data.state.configurations.add(configuration);
        }
    }

    /** A site folder usually inherits its configuration from a page above it. */
    private void inheritedConfigurations(String folder) {
        for (String path = folder; path.lastIndexOf('/') > 0; path = path.substring(0, path.lastIndexOf('/'))) {
            reading.read();
            Resource resource = reading.resolver.getResource(path);
            if (resource != null) {
                configuration(resource.getValueMap());
                Resource content = resource.getChild("jcr:content");
                if (content != null) {
                    configuration(content.getValueMap());
                }
            }
        }
    }
}
