package com.dept.addons.core.audit.content;

import com.day.cq.wcm.api.PageManager;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.result.TemplateInfo;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ValueMap;

/**
 * Templates and policies, by direct reads: the templates of the selected projects' configurations, of the configurations the
 * content names, the static templates of the projects, and every template a page was made from that can be found. With a
 * template filter, only the chosen ones. Templates are few, so a repeated stage simply reads them again.
 */
final class TemplateReader {

    private static final String TEMPLATES = "/settings/wcm/templates";
    private static final String POLICIES = "/settings/wcm/policies";
    /** How far below {@code /conf/<project>} and {@code /apps/<project>} template folders are looked for. */
    private static final int DEPTH = 3;
    private static final List<String> NOT_TEMPLATE_FOLDERS =
            Arrays.asList("components", "clientlibs", "install", "osgiconfig", "i18n");

    private final Reading reading;
    private final ContentData.Templates found = new ContentData.Templates();

    TemplateReader(Reading reading) {
        this.reading = reading;
    }

    void read() throws IOException {
        if (reading.data.state.templatesDone) {
            return;
        }
        reading.data.checkpoint();
        reading.betweenBatches();
        List<String> chosen = reading.request.getTemplates();
        Set<String> paths = new LinkedHashSet<String>(chosen);
        if (chosen.isEmpty()) {
            Set<String> configurations = configurations();
            for (String configuration : configurations) {
                addEditable(configuration, paths);
                collectPolicies(reading.resolver.getResource(configuration + POLICIES));
            }
            for (String project : reading.request.getProjects()) {
                addStatic(reading.resolver.getResource("/apps/" + project), 0, paths);
            }
            addThoseOfThePages(paths);
        }
        for (String path : paths) {
            reading.betweenBatches();
            ContentData.Template template = template(path);
            if (template != null) {
                found.templates.add(template);
            }
        }
        reading.data.writeTemplates(found);
    }

    private Set<String> configurations() {
        SortedSet<String> configurations = new TreeSet<String>(reading.data.state.configurations);
        for (String project : reading.request.getProjects()) {
            findConfigurations(reading.resolver.getResource("/conf/" + project), 0, configurations);
        }
        return configurations;
    }

    private void findConfigurations(Resource folder, int depth, Set<String> configurations) {
        if (folder == null) {
            return;
        }
        reading.read();
        if (folder.getChild("settings") != null) {
            configurations.add(folder.getPath());
        }
        if (depth < DEPTH) {
            for (Resource child : folder.getChildren()) {
                if (!"settings".equals(child.getName()) && !child.getName().contains(":")) {
                    findConfigurations(child, depth + 1, configurations);
                }
            }
        }
    }

    private void addEditable(String configuration, Set<String> paths) {
        Resource folder = reading.resolver.getResource(configuration + TEMPLATES);
        if (folder != null) {
            for (Resource child : folder.getChildren()) {
                reading.read();
                if (!child.getName().contains(":") && (isTemplateNode(child) || child.getChild("jcr:content") != null)) {
                    paths.add(child.getPath());
                }
            }
        }
    }

    private void addStatic(Resource folder, int depth, Set<String> paths) {
        if (folder == null) {
            return;
        }
        reading.read();
        if ("templates".equals(folder.getName()) && depth > 0) {
            for (Resource child : folder.getChildren()) {
                reading.read();
                if (isTemplateNode(child)) {
                    paths.add(child.getPath());
                }
            }
        } else if (depth < DEPTH) {
            for (Resource child : folder.getChildren()) {
                if (!NOT_TEMPLATE_FOLDERS.contains(child.getName()) && !child.getName().contains(":")) {
                    addStatic(child, depth + 1, paths);
                }
            }
        }
    }

    /** A template a page names exists as far as AEM's page manager finds one at that path, wherever it is. */
    private void addThoseOfThePages(final Set<String> paths) throws IOException {
        final Set<String> named = new TreeSet<String>();
        reading.data.each(StageData.PAGES, ContentData.Page.class, new Consumer<ContentData.Page>() {
            @Override
            public void accept(ContentData.Page page) {
                if (!page.fragment && !page.template.isEmpty()) {
                    named.add(page.template);
                }
            }
        });
        PageManager pages = reading.resolver.adaptTo(PageManager.class);
        for (String path : named) {
            if (!paths.contains(path) && !path.contains("..")) {
                reading.read();
                if (pages != null && pages.getTemplate(path) != null) {
                    paths.add(path);
                }
            }
        }
    }

    private static boolean isTemplateNode(Resource node) {
        return "cq:Template".equals(node.getValueMap().get("jcr:primaryType", String.class));
    }

    private ContentData.Template template(String path) {
        reading.read();
        Resource root = reading.resolver.getResource(path);
        if (root == null) {
            return null;
        }
        Resource contentNode = root.getChild("jcr:content");
        ValueMap own = root.getValueMap();
        ValueMap content = contentNode == null ? ValueMap.EMPTY : contentNode.getValueMap();
        ContentData.Template template = new ContentData.Template();
        template.path = path;
        template.name = root.getName();
        template.title = content.get("jcr:title", own.get("jcr:title", template.name));
        boolean editable = path.contains(TEMPLATES + "/");
        template.kind = editable ? TemplateInfo.EDITABLE : TemplateInfo.STATIC;
        template.status = content.get("status", editable ? "" : "n/a");
        template.templateType = content.get("cq:templateType", "");
        String[] allowed = content.get("allowedPaths", String[].class);
        allowed = allowed != null ? allowed : own.get("allowedPaths", String[].class);
        allowed = allowed != null ? allowed : own.get("cq:allowedPaths", new String[0]);
        for (String one : allowed) {
            if (!one.isEmpty()) {
                template.allowedPaths.add(one);
            }
        }
        walk(root.getChild("structure"), template, template.structure);
        walk(root.getChild("initial"), template, template.initial);
        policyMappings(root.getChild("policies"), template);
        for (String policy : template.policies) {
            allowances(policyResource(path, policy), template.allowedComponents, template.allowedGroups);
        }
        found.policyComponents.addAll(template.allowedComponents);
        found.policyGroups.addAll(template.allowedGroups);
        return template;
    }

    /** The components placed in a template's structure or initial content, and the fragments they name. */
    private void walk(Resource node, ContentData.Template template, Map<String, Integer> components) {
        if (node == null) {
            return;
        }
        reading.read();
        ValueMap values = node.getValueMap();
        String type = ComponentTypes.normalise(values.get("sling:resourceType", ""));
        if (!type.isEmpty()) {
            Integer before = components.get(type);
            components.put(type, Integer.valueOf(before == null ? 1 : before.intValue() + 1));
        }
        for (Map.Entry<String, Object> property : values.entrySet()) {
            if ("sling:resourceType".equals(property.getKey()) || "sling:resourceSuperType".equals(property.getKey())) {
                continue;
            }
            Object value = property.getValue();
            for (Object one : value instanceof Object[] ? (Object[]) value : new Object[] {value}) {
                String reference = one instanceof String ? Reading.fragmentReference((String) one) : null;
                if (reference != null) {
                    template.references.add(reference);
                }
            }
        }
        for (Resource child : node.getChildren()) {
            walk(child, template, components);
        }
    }

    private void policyMappings(Resource node, ContentData.Template template) {
        if (node == null) {
            return;
        }
        reading.read();
        String policy = node.getValueMap().get("cq:policy", String.class);
        if (policy != null && !policy.isEmpty()) {
            template.policies.add(policy);
        }
        for (Resource child : node.getChildren()) {
            policyMappings(child, template);
        }
    }

    /**
     * The policy a mapping names, looked up as configurations are inherited: the template's own configuration, the ones above
     * it, then {@code /conf/global}, {@code /apps} and {@code /libs}.
     */
    private Resource policyResource(String template, String policy) {
        if (policy.contains("..")) {
            return null;
        }
        if (policy.startsWith("/")) {
            return reading.resolver.getResource(policy);
        }
        List<String> places = new ArrayList<String>();
        int at = template.indexOf(TEMPLATES + "/");
        for (String place = at < 0 ? "" : template.substring(0, at); place.lastIndexOf('/') > 0;
                place = place.substring(0, place.lastIndexOf('/'))) {
            places.add(place);
        }
        places.add("/conf/global");
        places.add("/apps");
        places.add("/libs");
        for (String place : places) {
            reading.read();
            Resource resource = reading.resolver.getResource(place + POLICIES + "/" + policy);
            if (resource != null) {
                return resource;
            }
        }
        return null;
    }

    private void collectPolicies(Resource node) {
        if (node == null) {
            return;
        }
        reading.read();
        allowances(node, found.policyComponents, found.policyGroups);
        for (Resource child : node.getChildren()) {
            collectPolicies(child);
        }
    }

    /** The {@code components} of a policy: resource types, and groups written as {@code group:<name>}. */
    private static void allowances(Resource policy, Set<String> components, Set<String> groups) {
        if (policy == null) {
            return;
        }
        for (String member : policy.getValueMap().get("components", new String[0])) {
            if (member.startsWith("group:")) {
                groups.add(member.substring("group:".length()).trim());
            } else if (!ComponentTypes.normalise(member).isEmpty()) {
                components.add(ComponentTypes.normalise(member));
            }
        }
    }
}
