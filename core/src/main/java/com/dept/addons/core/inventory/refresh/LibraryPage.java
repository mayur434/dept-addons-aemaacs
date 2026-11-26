package com.dept.addons.core.inventory.refresh;

import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.PageManager;
import com.day.cq.wcm.api.WCMException;
import com.dept.addons.core.inventory.settings.InventorySettings;
import java.util.HashMap;
import java.util.Map;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The library page, created once from the shipped template. After that it belongs to the authors and a run never changes it.
 * The page has two areas that authors edit in the page editor: the top (a title and a text) and the footer. They are written
 * once, when they are missing, and never again, so changing a title or a footer text does not need a refresh.
 */
public final class LibraryPage {

    public static final String TEMPLATE = "/conf/dept-addons/settings/wcm/templates/component-library";

    /** The footer text of a new library page; authors replace it in the page editor. */
    public static final String DEFAULT_FOOTER = "Generated from the components in the repository. "
            + "Authors: add a README.md and images beside each component in the DAM to document it.";

    private static final String CONTAINER = "dept-addons/components/container";
    private static final String TITLE = "dept-addons/components/title";
    private static final String TEXT = "dept-addons/components/text";

    private LibraryPage() {
    }

    public static String path(InventorySettings s) {
        return s.pageParentPath + "/" + s.pageName;
    }

    /** Returns the page path, creating the page when it does not exist and filling its two authorable areas when they are missing. */
    public static String ensure(ResourceResolver resolver, InventorySettings s) throws WCMException, PersistenceException {
        String path = path(s);
        if (resolver.getResource(path) == null) {
            if (resolver.getResource(s.pageParentPath) == null) {
                throw new IllegalStateException("The folder for the library page does not exist: " + s.pageParentPath);
            }
            PageManager pages = resolver.adaptTo(PageManager.class);
            Page page = pages.create(s.pageParentPath, s.pageName, TEMPLATE, s.title, true);
            path = page.getPath();
            if (!s.description.isEmpty()) {
                Resource content = page.getContentResource();
                ModifiableValueMap map = content == null ? null : content.adaptTo(ModifiableValueMap.class);
                if (map != null) {
                    map.put("jcr:description", s.description);
                }
            }
        }
        seed(resolver, resolver.getResource(path + "/jcr:content"), s.description);
        return path;
    }

    /**
     * Writes the top area (a title that follows the page title until an author types another, and the description as text) and
     * the footer area under the page's root, each only when it does not exist yet. Returns whether anything was written.
     */
    static boolean seed(ResourceResolver resolver, Resource pageContent, String description) throws PersistenceException {
        Resource root = pageContent == null ? null : pageContent.getChild("root");
        if (root == null) {
            return false;
        }
        boolean wrote = false;
        if (root.getChild("hero") == null) {
            Resource hero = resolver.create(root, "hero", container());
            Map<String, Object> title = new HashMap<String, Object>();
            title.put("sling:resourceType", TITLE);
            title.put("type", "h1");
            resolver.create(hero, "title", withType(title));
            if (description != null && !description.trim().isEmpty()) {
                resolver.create(hero, "text", richText(description));
            }
            wrote = true;
        }
        if (root.getChild("footer") == null) {
            Resource footer = resolver.create(root, "footer", container());
            resolver.create(footer, "text", richText(DEFAULT_FOOTER));
            wrote = true;
        }
        if (wrote) {
            resolver.commit();
        }
        return wrote;
    }

    private static Map<String, Object> container() {
        Map<String, Object> m = new HashMap<String, Object>();
        m.put("jcr:primaryType", "nt:unstructured");
        m.put("sling:resourceType", CONTAINER);
        m.put("layout", "responsiveGrid");
        return m;
    }

    private static Map<String, Object> withType(Map<String, Object> m) {
        m.put("jcr:primaryType", "nt:unstructured");
        return m;
    }

    private static Map<String, Object> richText(String plain) {
        Map<String, Object> m = new HashMap<String, Object>();
        m.put("jcr:primaryType", "nt:unstructured");
        m.put("sling:resourceType", TEXT);
        m.put("textIsRich", "true");
        m.put("text", "<p>" + escape(plain.trim()) + "</p>");
        return m;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
