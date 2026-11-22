package com.dept.addons.core.inventory.scan;

import java.util.HashMap;
import java.util.Map;

/** An in-memory repository for tests: every node of the given trees, found by path. */
public final class MemRepo implements Repo {

    private final Map<String, RepoNode> byPath = new HashMap<String, RepoNode>();

    public MemRepo with(MemNode root) {
        index(root);
        return this;
    }

    private void index(RepoNode n) {
        byPath.put(n.path(), n);
        for (RepoNode c : n.children()) {
            index(c);
        }
    }

    @Override
    public RepoNode get(String absolutePath) {
        return byPath.get(absolutePath);
    }
}
