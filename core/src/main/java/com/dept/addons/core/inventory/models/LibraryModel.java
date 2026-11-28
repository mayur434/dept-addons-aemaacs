package com.dept.addons.core.inventory.models;

import com.day.cq.replication.Replicator;
import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.PageManager;
import com.dept.addons.core.common.platform.RunModes;
import com.dept.addons.core.common.util.Json;
import com.dept.addons.core.inventory.scan.ScanConfig;
import com.dept.addons.core.inventory.site.LibraryBootstrap;
import com.dept.addons.core.inventory.site.RepositoryAssets;
import com.dept.addons.core.inventory.site.SnapshotData;
import com.dept.addons.core.inventory.site.SnapshotReader;
import java.util.Map;
import javax.annotation.PostConstruct;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.models.annotations.DefaultInjectionStrategy;
import org.apache.sling.models.annotations.Model;
import org.apache.sling.models.annotations.injectorspecific.OSGiService;
import org.apache.sling.models.annotations.injectorspecific.ScriptVariable;
import org.apache.sling.models.annotations.injectorspecific.Self;
import org.apache.sling.settings.SlingSettingsService;

/**
 * What the library component's script needs: the data block of the page. The component serves the listing at the page address
 * and one component's detail at the page address with the component's name as the suffix. Everything is read with the resolver
 * of the request, on Author and on Publish alike, so the same code shows what that tier has.
 */
@Model(adaptables = SlingHttpServletRequest.class, defaultInjectionStrategy = DefaultInjectionStrategy.OPTIONAL)
public class LibraryModel {

    @Self
    private SlingHttpServletRequest request;

    /** The page being rendered. Inside the template's structure the resource is not under the page, so the script variable is the source. */
    @ScriptVariable
    private Page currentPage;

    @OSGiService
    private SnapshotReader reader;

    @OSGiService
    private SlingSettingsService settings;

    /** Only used on Author, to mark files that are not published yet. */
    @OSGiService
    private Replicator replicator;

    private String dataJson = "{}";
    private String problem;
    private String pagePath = "";

    @PostConstruct
    void init() {
        ResourceResolver resolver = request.getResourceResolver();
        PageManager pages = resolver.adaptTo(PageManager.class);
        pagePath = currentPage != null ? currentPage.getPath() : requestedPage(pages);
        boolean author = RunModes.isAuthor(settings);
        SnapshotReader.Result result = reader.read(resolver);
        if (result.data == null) {
            problem = result.problem;
            dataJson = Json.write(LibraryBootstrap.problem(result.problem));
            return;
        }
        final SnapshotData data = result.data;
        RepositoryAssets assets = new RepositoryAssets(resolver, ScanConfig.defaults().thumbnailNames, author, replicator);
        Map<String, Object> bootstrap = LibraryBootstrap.build(data, assets, row -> reader.usage(resolver, data, row), selected(), author);
        dataJson = Json.write(bootstrap);
    }

    /** Fallback when there is no {@code currentPage} binding (outside a script): the request's own resource, then the component's. */
    private String requestedPage(PageManager pages) {
        if (pages == null) {
            return "";
        }
        Page page = pages.getContainingPage(request.getRequestPathInfo().getResourcePath());
        if (page == null) {
            page = pages.getContainingPage(request.getResource());
        }
        return page == null ? "" : page.getPath();
    }

    /** The component asked for in the address suffix ({@code <project>/<folder path>}), or null for the listing. */
    private String selected() {
        String suffix = request.getRequestPathInfo().getSuffix();
        if (suffix == null) {
            return null;
        }
        String name = suffix.startsWith("/") ? suffix.substring(1) : suffix;
        return name.isEmpty() ? null : name;
    }

    /** The data block as JSON that is safe inside a script element (Gson escapes the characters that could end it). */
    public String getDataJson() {
        return dataJson;
    }

    /** Why there is no library to show, or null. */
    public String getProblem() {
        return problem;
    }

    public String getPagePath() {
        return pagePath;
    }
}
