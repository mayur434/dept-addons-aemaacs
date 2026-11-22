package com.dept.addons.core.inventory.scan;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * The scan's view of the repository over a Sling {@link ResourceResolver}. The only class of the scan that depends on
 * Sling; it holds no logic, so everything that decides something is tested without AEM.
 */
public final class SlingRepo implements Repo {

    private final ResourceResolver resolver;

    public SlingRepo(ResourceResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public RepoNode get(String absolutePath) {
        Resource r = resolver.getResource(absolutePath);
        return r == null ? null : new SlingNode(r);
    }

    static final class SlingNode implements RepoNode {

        private final Resource resource;

        SlingNode(Resource resource) {
            this.resource = resource;
        }

        @Override
        public String path() {
            return resource.getPath();
        }

        @Override
        public String name() {
            return resource.getName();
        }

        @Override
        public String primaryType() {
            return resource.getValueMap().get("jcr:primaryType", String.class);
        }

        @Override
        public String string(String property) {
            return resource.getValueMap().get(property, String.class);
        }

        @Override
        public boolean bool(String property) {
            Boolean b = resource.getValueMap().get(property, Boolean.class);
            return b != null && b.booleanValue();
        }

        @Override
        public long millis(String property) {
            Calendar c = resource.getValueMap().get(property, Calendar.class);
            return c == null ? 0L : c.getTimeInMillis();
        }

        @Override
        public List<String> strings(String property) {
            ValueMap vm = resource.getValueMap();
            String[] many = vm.get(property, String[].class);
            if (many == null) {
                return Collections.emptyList();
            }
            List<String> out = new ArrayList<String>(many.length);
            for (String s : many) {
                if (s != null && !s.isEmpty()) {
                    out.add(s);
                }
            }
            return out;
        }

        @Override
        public RepoNode child(String name) {
            Resource c = resource.getChild(name);
            return c == null ? null : new SlingNode(c);
        }

        @Override
        public Iterable<RepoNode> children() {
            final Iterator<Resource> it = resource.listChildren();
            return new Iterable<RepoNode>() {
                @Override
                public Iterator<RepoNode> iterator() {
                    return new Iterator<RepoNode>() {
                        @Override
                        public boolean hasNext() {
                            return it.hasNext();
                        }

                        @Override
                        public RepoNode next() {
                            return new SlingNode(it.next());
                        }

                        @Override
                        public void remove() {
                            throw new UnsupportedOperationException();
                        }
                    };
                }
            };
        }
    }
}
