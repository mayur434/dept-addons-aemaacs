package com.dept.addons.core.inventory.refresh;

import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.PageManager;
import com.day.cq.wcm.api.WCMException;
import com.dept.addons.core.inventory.settings.InventorySettings;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The library page, created once from the shipped template. After that it belongs to the authors: its title, description
 * and intro content are never overwritten by a run.
 */
public final class LibraryPage {

    public static final String TEMPLATE = "/conf/dept-addons/settings/wcm/templates/component-library";

    private LibraryPage() {
    }

    public static String path(InventorySettings s) {
        return s.pageParentPath + "/" + s.pageName;
    }

    /** Returns the page path, creating the page when it does not exist. */
    public static String ensure(ResourceResolver resolver, InventorySettings s) throws WCMException, PersistenceException {
        String path = path(s);
        if (resolver.getResource(path) != null) {
            return path;
        }
        if (resolver.getResource(s.pageParentPath) == null) {
            throw new IllegalStateException("The folder for the library page does not exist: " + s.pageParentPath);
        }
        PageManager pages = resolver.adaptTo(PageManager.class);
        Page page = pages.create(s.pageParentPath, s.pageName, TEMPLATE, s.title, true);
        if (!s.description.isEmpty()) {
            Resource content = page.getContentResource();
            ModifiableValueMap map = content == null ? null : content.adaptTo(ModifiableValueMap.class);
            if (map != null) {
                map.put("jcr:description", s.description);
                resolver.commit();
            }
        }
        return page.getPath();
    }
}
