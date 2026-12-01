package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.day.cq.wcm.api.Page;
import java.util.Collections;
import java.util.Locale;
import org.apache.sling.api.resource.ValueMap;
import org.apache.sling.api.wrappers.ValueMapDecorator;
import org.junit.jupiter.api.Test;

class PageLanguageTest {

    private static Page page(String path, Locale answered, String declared) {
        Page page = mock(Page.class);
        ValueMap values = new ValueMapDecorator(declared == null ? Collections.<String, Object>emptyMap()
                : Collections.<String, Object>singletonMap("jcr:language", declared));
        when(page.getPath()).thenReturn(path);
        when(page.getProperties()).thenReturn(values);
        when(page.getLanguage(false)).thenReturn(answered);
        return page;
    }

    @Test
    void aLanguageNamedByThePathIsKept() {
        assertEquals(Locale.ENGLISH, PageLanguage.of(page("/content/site/in/en/about", Locale.ENGLISH, null)));
        assertEquals(new Locale("fr", "CH"), PageLanguage.of(page("/content/site/fr-ch", new Locale("fr", "CH"), null)));
    }

    @Test
    void aLanguageSetOnThePageIsKept() {
        assertEquals(Locale.GERMAN, PageLanguage.of(page("/content/site/home", Locale.GERMAN, "de")));
    }

    @Test
    void theServersOwnLanguageIsNotReportedForAPageThatNamesNone() {
        assertNull(PageLanguage.of(page("/content/site/us", new Locale("en", "IN"), null)));
        assertNull(PageLanguage.of(page("/content/site", Locale.ENGLISH, null)));
        assertNull(PageLanguage.of(null));
    }
}
