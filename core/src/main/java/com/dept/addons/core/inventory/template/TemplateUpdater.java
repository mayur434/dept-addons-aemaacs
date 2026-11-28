package com.dept.addons.core.inventory.template;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Brings the template of the library page, and its policies, up to the shipped version on an instance that already has an older
 * one (the package install never replaces an existing template, so this is how a new template reaches existing installs).
 *
 * <p>What is ours is replaced: the page structure, the content of a new page, the policy mappings and the policies of the top
 * and the footer and the default policies of title, text and image. What belongs to the project is kept: the page policy (where
 * a project adds its own client libraries), the page policy the template points at, and the template's enabled or disabled
 * status. Policies a project added under other names are not touched. A copy of what was there is saved before anything changes.
 *
 * <p>It writes as the resolver it is given, so the repository's permissions decide who may run it. Nothing is committed on a
 * failure that happens before the first change; {@link #update} commits once at the end.
 */
public final class TemplateUpdater {

    private static final Logger LOG = LoggerFactory.getLogger(TemplateUpdater.class);

    public static final String WCM = "/conf/dept-addons/settings/wcm";
    public static final String TEMPLATE = WCM + "/templates/component-library";
    public static final String POLICIES = WCM + "/policies";
    public static final String BACKUPS = "/conf/dept-addons/component-inventory/template-backups";

    /** How many saved copies are kept; the oldest go first. */
    static final int KEEP_BACKUPS = 5;
    /** Set to true on a backed-up node that was a cq:Page (it is stored as nt:unstructured, see {@link #copy}). */
    static final String BACKED_UP_PAGE = "backedUpPage";

    /** The policy group a project owns: its policy is created when missing and never replaced. */
    private static final String PROJECT_OWNED_GROUP = "page";

    /** Replication status (set by publishing, owned by a mixin the copy does not carry) is not part of what a copy preserves. */
    private static final String REPLICATION_STATUS = "cq:lastReplicat";

    /** Properties the repository sets itself and refuses to take from a copy. */
    private static final Set<String> NOT_COPIED = new HashSet<String>(java.util.Arrays.asList(
            "jcr:created", "jcr:createdBy", "jcr:uuid", "jcr:mixinTypes", "jcr:baseVersion", "jcr:predecessors",
            "jcr:versionHistory", "jcr:isCheckedOut"));

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);

    private TemplateUpdater() {
    }

    /** Where the template of an instance stands compared with the shipped one. */
    public static final class Status {
        public final boolean exists;
        public final long installed;
        public final long shipped;

        Status(boolean exists, long installed, long shipped) {
            this.exists = exists;
            this.installed = installed;
            this.shipped = shipped;
        }

        public boolean upToDate() {
            return exists && installed >= shipped;
        }
    }

    /** What an update did. */
    public static final class Result {
        public final long from;
        public final long to;
        /** The saved copy of what was there, or null when there was nothing to save. */
        public final String backup;
        public final List<String> replaced;
        public final List<String> kept;

        Result(long from, long to, String backup, List<String> replaced, List<String> kept) {
            this.from = from;
            this.to = to;
            this.backup = backup;
            this.replaced = Collections.unmodifiableList(replaced);
            this.kept = Collections.unmodifiableList(kept);
        }
    }

    public static Status status(ResourceResolver resolver) {
        Resource template = resolver.getResource(TEMPLATE);
        long installed = 0L;
        if (template != null) {
            Resource content = template.getChild("jcr:content");
            if (content != null) {
                Long v = content.getValueMap().get("templateVersion", Long.class);
                installed = v == null ? 0L : v.longValue();
            }
        }
        return new Status(template != null, installed, TemplateSource.version());
    }

    /** The paths to send to Publish after an update, in an order that has every parent before its children. */
    public static List<String> publishPaths(ResourceResolver resolver) {
        List<String> out = new ArrayList<String>();
        for (String p : new String[] {TEMPLATE, TEMPLATE + "/structure", TEMPLATE + "/initial", TEMPLATE + "/policies", POLICIES}) {
            if (resolver.getResource(p) != null) {
                out.add(p);
            }
        }
        return out;
    }

    public static Result update(ResourceResolver resolver) throws PersistenceException {
        Status before = status(resolver);
        List<String> replaced = new ArrayList<String>();
        List<String> kept = new ArrayList<String>();
        String backup = backup(resolver);
        updateTemplate(resolver, replaced, kept);
        updatePolicies(resolver, replaced, kept);
        resolver.commit();
        prune(resolver);
        return new Result(before.installed, TemplateSource.version(), backup, replaced, kept);
    }

    // ------------------------------------------------------------------------------------------------------------ template

    private static void updateTemplate(ResourceResolver resolver, List<String> replaced, List<String> kept) throws PersistenceException {
        TemplateSource.Node shipped = TemplateSource.template();
        Resource template = resolver.getResource(TEMPLATE);
        if (template == null) {
            create(resolver, folder(resolver, WCM + "/templates"), shipped);
            replaced.add("The template was missing, so it was created");
            return;
        }
        copyProps(shipped, template, false, null, kept);
        TemplateSource.Node shippedContent = shipped.child("jcr:content");
        Resource content = template.getChild("jcr:content");
        if (shippedContent != null) {
            if (content == null) {
                create(resolver, template, shippedContent);
            } else {
                copyProps(shippedContent, content, false, "status", kept); // enabled or disabled is the project's call
            }
        }
        replace(resolver, template, shipped.child("structure"));
        replaced.add("Page structure (top, library, footer)");
        replace(resolver, template, shipped.child("initial"));
        replaced.add("Content of a new page");

        // The mapping of the page policy is the project's: remember it, replace the mappings, put it back.
        String pagePolicy = null;
        Resource oldMappings = template.getChild("policies");
        if (oldMappings != null && oldMappings.getChild("jcr:content") != null) {
            pagePolicy = oldMappings.getChild("jcr:content").getValueMap().get("cq:policy", String.class);
        }
        TemplateSource.Node mappings = shipped.child("policies");
        replace(resolver, template, mappings);
        replaced.add("Which policy each area uses");
        Resource newContent = resolver.getResource(TEMPLATE + "/policies/jcr:content");
        String shippedPolicy = mappings.child("jcr:content") == null ? null : (String) mappings.child("jcr:content").props.get("cq:policy");
        if (pagePolicy != null && newContent != null && !pagePolicy.equals(shippedPolicy)) {
            ModifiableValueMap map = newContent.adaptTo(ModifiableValueMap.class);
            if (map != null) {
                map.put("cq:policy", pagePolicy);
                kept.add("The page policy the template uses (" + pagePolicy + ")");
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ policies

    private static void updatePolicies(ResourceResolver resolver, List<String> replaced, List<String> kept) throws PersistenceException {
        TemplateSource.Node shipped = TemplateSource.policies();
        Resource policies = resolver.getResource(POLICIES);
        if (policies == null) {
            create(resolver, folder(resolver, WCM), shipped);
            replaced.add("The policies were missing, so they were created");
            return;
        }
        TemplateSource.Node dept = shipped.child("dept-addons");
        TemplateSource.Node components = dept == null ? null : dept.child("components");
        if (components == null) {
            return;
        }
        Resource deptRes = ensureChild(resolver, policies, dept);
        Resource componentsRes = ensureChild(resolver, deptRes, components);
        boolean any = false;
        for (TemplateSource.Node group : components.children) {
            Resource groupRes = ensureChild(resolver, componentsRes, group);
            for (TemplateSource.Node policy : group.children) {
                if (PROJECT_OWNED_GROUP.equals(group.name)) {
                    Resource existing = groupRes.getChild(policy.name);
                    if (existing == null) {
                        create(resolver, groupRes, policy);
                    } else if (hasOwnValues(existing, policy)) {
                        kept.add("The page policy with the project's own settings (for example its client libraries)");
                    }
                } else {
                    replace(resolver, groupRes, policy);
                    any = true;
                }
            }
        }
        if (any) {
            replaced.add("Policies of the top, the footer and the title, text and image");
        }
    }

    // ------------------------------------------------------------------------------------------------------------- backups

    /** Saves what is there (the template and the policies) under a new folder; returns its path, or null when nothing is there. */
    static String backup(ResourceResolver resolver) throws PersistenceException {
        Resource template = resolver.getResource(TEMPLATE);
        Resource policies = resolver.getResource(POLICIES);
        if (template == null && policies == null) {
            return null;
        }
        String name = STAMP.format(Instant.now());
        for (int n = 2; resolver.getResource(BACKUPS + "/" + name) != null; n++) {
            name = STAMP.format(Instant.now()) + "-" + n; // two updates in the same millisecond must not share a folder
        }
        Resource folder = folder(resolver, BACKUPS + "/" + name);
        if (template != null) {
            copy(resolver, template, folder, "template");
        }
        if (policies != null) {
            copy(resolver, policies, folder, "policies");
        }
        return folder.getPath();
    }

    private static void prune(ResourceResolver resolver) throws PersistenceException {
        Resource root = resolver.getResource(BACKUPS);
        if (root == null) {
            return;
        }
        List<Resource> all = new ArrayList<Resource>();
        for (Resource c : root.getChildren()) {
            all.add(c);
        }
        Collections.sort(all, new java.util.Comparator<Resource>() {
            @Override
            public int compare(Resource a, Resource b) {
                return b.getName().compareTo(a.getName()); // newest first: the names are timestamps
            }
        });
        for (int i = KEEP_BACKUPS; i < all.size(); i++) {
            resolver.delete(all.get(i));
        }
        if (all.size() > KEEP_BACKUPS) {
            resolver.commit();
        }
    }

    /**
     * Copies a node with everything below it. The node is created with its type, then each property is added on its own, so one the
     * repository will not take (it belongs to a mixin that is not copied) is left out and does not stop the copy.
     */
    private static void copy(ResourceResolver resolver, Resource source, Resource parent, String name) throws PersistenceException {
        Map<String, Object> first = new HashMap<String, Object>();
        Object type = source.getValueMap().get("jcr:primaryType");
        boolean page = "cq:Page".equals(type);
        if (type != null) {
            // A copy of a cq:Page would be a new page to the platform: its page events run handlers (on 6.5, Adobe Campaign's, which
            // fails with a NullPointerException for a page under /conf and logs an ERROR with a stack trace; the page lock check logs
            // a WARN). The backup is for reading and for copying back by hand, so a page is kept as plain nodes, and its type is noted.
            first.put("jcr:primaryType", page ? "nt:unstructured" : type);
        }
        Resource created = resolver.create(parent, name, first);
        ModifiableValueMap target = created.adaptTo(ModifiableValueMap.class);
        if (target != null && page) {
            target.put(BACKED_UP_PAGE, Boolean.TRUE);
        }
        if (target != null) {
            for (Map.Entry<String, Object> e : source.getValueMap().entrySet()) {
                String key = e.getKey();
                if ("jcr:primaryType".equals(key) || NOT_COPIED.contains(key) || key.startsWith(REPLICATION_STATUS)) {
                    continue;
                }
                try {
                    target.put(key, e.getValue());
                } catch (RuntimeException refused) {
                    LOG.debug("Not copied to the backup: {} of {}", key, source.getPath(), refused);
                }
            }
        }
        for (Resource child : source.getChildren()) {
            copy(resolver, child, created, child.getName());
        }
    }

    // --------------------------------------------------------------------------------------------------------------- nodes

    private static Resource create(ResourceResolver resolver, Resource parent, TemplateSource.Node node) throws PersistenceException {
        Resource created = resolver.create(parent, node.name, new HashMap<String, Object>(node.props));
        for (TemplateSource.Node child : node.children) {
            create(resolver, created, child);
        }
        return created;
    }

    /** Replaces the child of that name with the shipped node, with everything below it. */
    private static void replace(ResourceResolver resolver, Resource parent, TemplateSource.Node node) throws PersistenceException {
        Resource old = parent.getChild(node.name);
        if (old != null) {
            resolver.delete(old);
        }
        create(resolver, parent, node);
    }

    /** The child of that name, created with the node's own properties (and nothing below it) when it is missing. */
    private static Resource ensureChild(ResourceResolver resolver, Resource parent, TemplateSource.Node node) throws PersistenceException {
        Resource existing = parent.getChild(node.name);
        return existing != null ? existing : resolver.create(parent, node.name, new HashMap<String, Object>(node.props));
    }

    /** True when the node on the instance has a property or a child the shipped node does not have: something a project added. */
    static boolean hasOwnValues(Resource existing, TemplateSource.Node shipped) {
        for (String key : existing.getValueMap().keySet()) {
            if (!key.startsWith("jcr:") && !key.startsWith("cq:lastModified") && !shipped.props.containsKey(key)) {
                return true;
            }
        }
        for (Resource child : existing.getChildren()) {
            TemplateSource.Node match = shipped.child(child.getName());
            if (match == null ? child.getValueMap().size() > 1 || child.hasChildren() : hasOwnValues(child, match)) {
                return true;
            }
        }
        return false;
    }

    private static Resource folder(ResourceResolver resolver, String path) throws PersistenceException {
        return ResourceUtil.getOrCreateResource(resolver, path, "sling:Folder", "sling:Folder", false);
    }

    /**
     * Sets the shipped properties on a node that exists, leaving the ones the shipped node does not have. {@code keep} names one
     * property that is left as it is when it already has a value.
     */
    private static void copyProps(TemplateSource.Node shipped, Resource target, boolean withType, String keep, List<String> kept)
            throws PersistenceException {
        ModifiableValueMap map = target.adaptTo(ModifiableValueMap.class);
        if (map == null) {
            throw new PersistenceException("Cannot change " + target.getPath() + ": this user may not write there");
        }
        for (Map.Entry<String, Object> e : shipped.props.entrySet()) {
            if (!withType && "jcr:primaryType".equals(e.getKey())) {
                continue;
            }
            if (e.getKey().equals(keep) && map.containsKey(keep)) {
                if (!String.valueOf(map.get(keep)).equals(String.valueOf(e.getValue()))) {
                    kept.add("The template's " + keep + " (" + map.get(keep) + ")");
                }
                continue;
            }
            map.put(e.getKey(), e.getValue());
        }
    }
}
