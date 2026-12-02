package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.query.AuditQuery;
import com.dept.addons.core.audit.query.ContentSearch;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Answers the audit's searches by walking the test repository, with the conditions the statements state: strictly below the
 * folder, the node type of the FROM clause, the property of the WHERE clause. That Oak answers the real statements the same
 * way is only shown on an instance.
 */
public final class FakeSearch implements ContentSearch {

    /** Every call, as {@code QUERY folder value}. */
    public final List<String> calls = new ArrayList<String>();
    /** Rows a single query may read before the repository refuses it, as Cloud Service does at 100,000. */
    public int readLimit = Integer.MAX_VALUE;
    /** The call with this number (from 1) fails, once. */
    public int failAt;
    private final ResourceResolver resolver;

    public FakeSearch(ResourceResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public boolean find(AuditQuery query, String root, String folder, String value, int most, Consumer<String> each)
            throws RepositoryException {
        // the statement the real search would send: it refuses a folder that is not a root or below a root
        com.dept.addons.core.audit.query.AuditQueries.statement(query, root, folder);
        call(query + " " + folder + (value == null ? "" : " " + value));
        List<String> found = new ArrayList<String>();
        for (Resource node : below(folder)) {
            if (matches(query, node, value)) {
                found.add(node.getPath());
            }
        }
        if (found.size() > readLimit) {
            throw new ReadLimitException(null);
        }
        for (int i = 0; i < found.size(); i++) {
            if (i >= most) {
                return false;
            }
            each.accept(found.get(i));
        }
        return true;
    }

    @Override
    public Map<String, Long> resourceTypes(String root, String folder) throws RepositoryException {
        com.dept.addons.core.audit.query.AuditQueries.statement(AuditQuery.RESOURCE_TYPES, root, folder);
        call(AuditQuery.RESOURCE_TYPES + " " + folder);
        Map<String, Long> types = new LinkedHashMap<String, Long>();
        int rows = 0;
        for (Resource node : below(folder)) {
            String type = node.getValueMap().get("sling:resourceType", String.class);
            if (type != null && isContent(node)) {
                Long before = types.get(type);
                types.put(type, Long.valueOf(before == null ? 1 : before.longValue() + 1));
                rows++;
            }
        }
        if (rows > readLimit) {
            throw new ReadLimitException(null);
        }
        return types;
    }

    private void call(String call) throws RepositoryException {
        calls.add(call);
        if (calls.size() == failAt) {
            failAt = 0;
            throw new RepositoryException("The repository was restarted");
        }
    }

    private List<Resource> below(String folder) {
        List<Resource> nodes = new ArrayList<Resource>();
        Resource start = resolver.getResource(folder);
        if (start != null) {
            walk(start, nodes);
        }
        return nodes;
    }

    private static void walk(Resource folder, List<Resource> nodes) {
        for (Resource child : folder.getChildren()) {
            nodes.add(child);
            walk(child, nodes);
        }
    }

    private static boolean isContent(Resource node) {
        String type = node.getValueMap().get("jcr:primaryType", String.class);
        return "nt:unstructured".equals(type) || "cq:PageContent".equals(type);
    }

    private static boolean matches(AuditQuery query, Resource node, String value) {
        String primary = node.getValueMap().get("jcr:primaryType", String.class);
        switch (query) {
            case PAGES:
                return "cq:Page".equals(primary);
            case NODES_OF_TYPE:
                return isContent(node) && value.equals(node.getValueMap().get("sling:resourceType", String.class));
            case PAGES_OF_TEMPLATE:
                return "cq:PageContent".equals(primary) && value.equals(node.getValueMap().get("cq:template", String.class));
            case FRAGMENT_REFERENCES:
                return isContent(node) && node.getValueMap().get("fragmentVariationPath") != null;
            default:
                throw new IllegalArgumentException(query.name());
        }
    }
}
