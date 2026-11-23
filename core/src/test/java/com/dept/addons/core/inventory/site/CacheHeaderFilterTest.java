package com.dept.addons.core.inventory.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletResponse;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CacheHeaderFilterTest {

    private final SlingHttpServletRequest request = mock(SlingHttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final ResourceResolver resolver = mock(ResourceResolver.class);
    private final Resource page = mock(Resource.class);
    private final Resource content = mock(Resource.class);

    @BeforeEach
    void setUp() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getResource()).thenReturn(page);
        when(request.getResourceResolver()).thenReturn(resolver);
        when(page.getChild("jcr:content")).thenReturn(content);
        when(resolver.isResourceType(content, CacheHeaderFilter.PAGE_RESOURCE_TYPE)).thenReturn(true);
    }

    private CacheHeaderFilter filter(String seconds) {
        CacheHeaderFilter f = new CacheHeaderFilter();
        CacheHeaderFilter.Config config = mock(CacheHeaderFilter.Config.class);
        when(config.maxAgeSeconds()).thenReturn(seconds);
        f.activate(config);
        return f;
    }

    @Test
    void aLibraryPageGetsTheLifetimeAndTheRequestGoesOn() throws Exception {
        filter("90000").doFilter(request, response, chain);
        verify(response).setHeader("Cache-Control", "max-age=90000, public");
        verify(chain).doFilter(request, response);
    }

    @Test
    void thePlainDefaultIsTwentyFiveHours() {
        assertEquals(90000L, CacheHeaderFilter.DEFAULT_SECONDS);
        assertEquals(90000L, CacheHeaderFilter.parse("not a number"));
        assertEquals(90000L, CacheHeaderFilter.parse(null));
        assertEquals(60L, CacheHeaderFilter.parse(" 60 "));
    }

    @Test
    void anUnresolvedPlaceholderFallsBackToTheDefault() throws Exception {
        filter("$[env:DEPT_LIBRARY_MAX_AGE_SECONDS;default=90000]").doFilter(request, response, chain);
        verify(response).setHeader("Cache-Control", "max-age=90000, public");
    }

    @Test
    void otherPagesAreLeftAlone() throws Exception {
        when(resolver.isResourceType(content, CacheHeaderFilter.PAGE_RESOURCE_TYPE)).thenReturn(false);
        filter("90000").doFilter(request, response, chain);
        verify(response, never()).setHeader(anyString(), anyString());
        verify(chain).doFilter(request, response);
    }

    @Test
    void aResourceWithoutContentIsLeftAlone() throws Exception {
        when(page.getChild("jcr:content")).thenReturn(null);
        filter("90000").doFilter(request, response, chain);
        verify(response, never()).setHeader(anyString(), anyString());
    }

    @Test
    void onlyGetRequestsAreCached() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        filter("90000").doFilter(request, response, chain);
        verify(response, never()).setHeader(anyString(), anyString());
        verify(chain).doFilter(request, response);
    }

    @Test
    void aLifetimeOfZeroSwitchesItOff() throws Exception {
        filter("0").doFilter(request, response, chain);
        verify(response, never()).setHeader(anyString(), anyString());
    }
}
