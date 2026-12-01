package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditLimits;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.jcr.Node;
import javax.jcr.NodeIterator;
import javax.jcr.Property;
import javax.jcr.PropertyIterator;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * How much the audit stores below {@code /var/dept-addons/audit}, measured by the clean-up and kept for the console: the
 * size of the stored values (files and properties), not the space the repository needs for them.
 */
public final class StorageUsage {

    static final String ROOT = "/var/dept-addons/audit";
    private static final String NAME = "storage";

    private static final String BYTES = "bytes";
    private static final String LIMIT = "limitBytes";
    private static final String MEASURED = "measuredAt";
    private static final String PROJECTS = "projects";

    public final long bytes;
    public final long limitBytes;
    public final boolean overLimit;
    public final Instant measuredAt;
    /** Project to the size of the runs that cover it; a run of several projects counts for each. */
    public final Map<String, Long> projectBytes;

    private StorageUsage(long bytes, long limitBytes, Instant measuredAt, Map<String, Long> projectBytes) {
        this.bytes = bytes;
        this.limitBytes = limitBytes;
        this.overLimit = bytes > limitBytes;
        this.measuredAt = measuredAt;
        this.projectBytes = Collections.unmodifiableMap(projectBytes);
    }

    /** The last measurement, or null when the clean-up has not measured yet. */
    public static StorageUsage read(ResourceResolver resolver) {
        Resource node = resolver.getResource(ROOT + "/" + NAME);
        Long bytes = node == null ? null : node.getValueMap().get(BYTES, Long.class);
        Long measured = node == null ? null : node.getValueMap().get(MEASURED, Long.class);
        if (bytes == null || measured == null) {
            return null;
        }
        Map<String, Long> projects = new LinkedHashMap<String, Long>();
        for (String entry : node.getValueMap().get(PROJECTS, new String[0])) {
            int at = entry.lastIndexOf('=');
            if (at > 0 && entry.substring(at + 1).matches("\\d{1,18}")) {
                projects.put(entry.substring(0, at), Long.valueOf(entry.substring(at + 1)));
            }
        }
        return new StorageUsage(bytes.longValue(), node.getValueMap().get(LIMIT, 0L), Instant.ofEpochMilli(measured.longValue()),
                projects);
    }

    /** Measures, stores the result and commits. */
    public static StorageUsage measure(ResourceResolver resolver, long limitBytes, Instant now)
            throws PersistenceException {
        resolver.refresh();
        Resource root = resolver.getResource(ROOT);
        if (root == null) {
            throw new PersistenceException("The folder " + ROOT + " is missing");
        }
        long total = size(root);
        Map<String, Long> projects = new TreeMap<String, Long>();
        for (AuditRun run : RunStore.list(resolver)) {
            Resource record = resolver.getResource(RunStore.ROOT + "/" + run.getId());
            long size = record == null ? 0L : size(record);
            for (String project : projectsOf(run)) {
                Long before = projects.get(project);
                projects.put(project, Long.valueOf(size + (before == null ? 0L : before.longValue())));
            }
        }
        List<String> entries = new ArrayList<String>();
        for (Map.Entry<String, Long> project : projects.entrySet()) {
            entries.add(project.getKey() + "=" + project.getValue());
        }
        Map<String, Object> values = new HashMap<String, Object>();
        values.put(BYTES, Long.valueOf(total));
        values.put(LIMIT, Long.valueOf(limitBytes));
        values.put(MEASURED, Long.valueOf(now.toEpochMilli()));
        values.put(PROJECTS, entries.toArray(new String[0]));
        Resource node = root.getChild(NAME);
        if (node == null) {
            values.put("jcr:primaryType", "nt:unstructured");
            resolver.create(root, NAME, values);
        } else {
            ModifiableValueMap stored = node.adaptTo(ModifiableValueMap.class);
            if (stored == null) {
                throw new PersistenceException("The storage record cannot be written");
            }
            stored.putAll(values);
        }
        resolver.commit();
        return new StorageUsage(total, limitBytes, now, projects);
    }

    static List<String> projectsOf(AuditRun run) {
        try {
            return run.getRequest(AuditLimits.DEFAULTS).getProjects();
        } catch (IllegalArgumentException e) {
            // a damaged record belongs to no project
            return Collections.emptyList();
        }
    }

    /** 0 for a repository without nodes behind its resources. */
    private static long size(Resource resource) throws PersistenceException {
        Node node = resource.adaptTo(Node.class);
        if (node == null) {
            return 0L;
        }
        try {
            return size(node);
        } catch (RepositoryException e) {
            throw new PersistenceException("The size of " + resource.getPath() + " cannot be measured", e);
        }
    }

    private static long size(Node node) throws RepositoryException {
        long bytes = 0L;
        for (PropertyIterator properties = node.getProperties(); properties.hasNext();) {
            Property property = properties.nextProperty();
            // the length of a binary is known without reading it
            for (long length : property.isMultiple() ? property.getLengths() : new long[] {property.getLength()}) {
                bytes += Math.max(0L, length);
            }
        }
        for (NodeIterator children = node.getNodes(); children.hasNext();) {
            bytes += size(children.nextNode());
        }
        return bytes;
    }
}
