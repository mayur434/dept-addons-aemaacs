package com.dept.addons.core.inventory.console;

import com.adobe.granite.ui.components.ds.DataSource;
import com.adobe.granite.ui.components.ds.SimpleDataSource;
import com.adobe.granite.ui.components.ds.ValueMapResource;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.servlet.Servlet;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceMetadata;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.api.resource.ValueMap;
import org.apache.sling.api.servlets.SlingSafeMethodsServlet;
import org.apache.sling.api.wrappers.ValueMapDecorator;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The options of the console's "Project" select: the custom apps of this instance, read from the repository (the folders
 * under {@code /apps} that contain components, minus the platform folders), plus any project already saved, so a saved
 * choice never disappears from the list when its folder is gone. A standard Granite datasource: the form component asks for
 * it by resource type. Author only. Read with the add-on's read-only service user.
 */
@Component(service = Servlet.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        "sling.servlet.resourceTypes=dept-addons/consoles/datasources/projects",
        "sling.servlet.methods=GET"
})
public class ProjectsDataSource extends SlingSafeMethodsServlet {

    private static final long serialVersionUID = 1L;
    static final String SUBSERVICE = "inventory";
    private static final Logger LOG = LoggerFactory.getLogger(ProjectsDataSource.class);

    @Reference
    private transient ResourceResolverFactory resolverFactory;

    @Override
    protected void doGet(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        Set<String> names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        try (ResourceResolver service = resolverFactory.getServiceResourceResolver(
                Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE))) {
            for (ProjectSettings p : ProjectDiscovery.candidates(service)) {
                names.add(p.name);
            }
            names.addAll(SettingsStore.load(service).projectNames());
        } catch (LoginException e) {
            LOG.error("The service user 'inventory' could not log in; the project list is empty", e);
        }
        ResourceResolver resolver = request.getResourceResolver();
        List<Resource> options = new ArrayList<Resource>();
        for (String name : names) {
            ValueMap vm = new ValueMapDecorator(new HashMap<String, Object>());
            vm.put("value", name);
            vm.put("text", name);
            options.add(new ValueMapResource(resolver, new ResourceMetadata(), "nt:unstructured", vm));
        }
        request.setAttribute(DataSource.class.getName(), new SimpleDataSource(options.iterator()));
    }
}
