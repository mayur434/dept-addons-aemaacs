package com.dept.addons.core.inventory.site;

import java.io.IOException;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.resource.Resource;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * Lets the library pages be cached for a long time (the owner's choice: 25 hours, as README and image changes are rare), without
 * a Dispatcher rule: the application states the lifetime in the response and the CDN and Dispatcher follow it. Publish only (it
 * needs the configuration that exists only under {@code config.publish}); Author pages are never cached. The lifetime comes from
 * an OSGi configuration that takes it from an environment variable, so an environment can change it without a deployment.
 */
@Component(service = Filter.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        "sling.filter.scope=REQUEST"
})
@Designate(ocd = CacheHeaderFilter.Config.class)
public class CacheHeaderFilter implements Filter {

    static final String PAGE_RESOURCE_TYPE = "dept-addons/components/page";
    static final long DEFAULT_SECONDS = 25L * 60 * 60;

    @ObjectClassDefinition(name = "DEPT Addons - Component Library cache lifetime",
            description = "How long the component library pages may be cached, in seconds. Publish only.")
    public @interface Config {
        @AttributeDefinition(name = "Lifetime in seconds", description = "Default 90000 (25 hours). A text, so an environment variable placeholder can fill it.")
        String maxAgeSeconds() default "90000";
    }

    private volatile long maxAgeSeconds = DEFAULT_SECONDS;

    @Activate
    void activate(Config config) {
        maxAgeSeconds = parse(config.maxAgeSeconds());
    }

    @Override
    public void init(FilterConfig filterConfig) {
        // configured through OSGi
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (maxAgeSeconds > 0 && request instanceof SlingHttpServletRequest && response instanceof HttpServletResponse
                && "GET".equals(((SlingHttpServletRequest) request).getMethod()) && isLibraryPage((SlingHttpServletRequest) request)) {
            ((HttpServletResponse) response).setHeader("Cache-Control", "max-age=" + maxAgeSeconds + ", public");
        }
        chain.doFilter(request, response);
    }

    @Override
    public void destroy() {
        // nothing to release
    }

    /** True for a page whose content is the library page component, for the page address and for any suffix of it. */
    static boolean isLibraryPage(SlingHttpServletRequest request) {
        Resource page = request.getResource();
        Resource content = page == null ? null : page.getChild("jcr:content");
        return content != null && request.getResourceResolver().isResourceType(content, PAGE_RESOURCE_TYPE);
    }

    static long parse(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            return DEFAULT_SECONDS;
        }
    }
}
