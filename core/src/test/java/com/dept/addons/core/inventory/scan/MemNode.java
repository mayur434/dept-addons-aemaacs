package com.dept.addons.core.inventory.scan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** An in-memory repository node for tests. */
public final class MemNode implements RepoNode {

    private final String path;
    private final String name;
    private final String type;
    private final Map<String, String> props = new HashMap<String, String>();
    private final Map<String, List<String>> lists = new HashMap<String, List<String>>();
    private final List<MemNode> kids = new ArrayList<MemNode>();
    int childrenCalls;

    public MemNode(String path, String type) {
        this.path = path;
        this.name = path.substring(path.lastIndexOf('/') + 1);
        this.type = type;
    }

    public static MemNode page(String path, String title, String replicationAction) {
        MemNode p = new MemNode(path, "cq:Page");
        MemNode c = new MemNode(path + "/jcr:content", "cq:PageContent");
        if (title != null) {
            c.prop("jcr:title", title);
        }
        if (replicationAction != null) {
            c.prop("cq:lastReplicationAction", replicationAction);
        }
        p.add(c);
        return p;
    }

    public MemNode prop(String k, String v) {
        props.put(k, v);
        return this;
    }

    public MemNode list(String k, String... values) {
        lists.put(k, java.util.Arrays.asList(values));
        return this;
    }

    @Override
    public boolean bool(String property) {
        return "true".equals(props.get(property));
    }

    @Override
    public long millis(String property) {
        String v = props.get(property);
        return v == null ? 0L : Long.parseLong(v);
    }

    @Override
    public List<String> strings(String property) {
        List<String> l = lists.get(property);
        if (l != null) {
            return l;
        }
        String single = props.get(property);
        return single == null ? new ArrayList<String>() : java.util.Collections.singletonList(single);
    }

    public MemNode add(MemNode child) {
        kids.add(child);
        return this;
    }

    /** Adds a component node below this page's jcr:content (or below the given path of nodes). */
    public MemNode component(String name, String resourceType) {
        MemNode c = (MemNode) child("jcr:content");
        c.add(new MemNode(c.path + "/" + name, "nt:unstructured").prop("sling:resourceType", resourceType));
        return this;
    }

    @Override
    public String path() {
        return path;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String primaryType() {
        return type;
    }

    @Override
    public String string(String property) {
        return props.get(property);
    }

    @Override
    public RepoNode child(String childName) {
        for (MemNode k : kids) {
            if (k.name.equals(childName)) {
                return k;
            }
        }
        return null;
    }

    @Override
    public Iterable<RepoNode> children() {
        childrenCalls++;
        return new ArrayList<RepoNode>(kids);
    }
}
