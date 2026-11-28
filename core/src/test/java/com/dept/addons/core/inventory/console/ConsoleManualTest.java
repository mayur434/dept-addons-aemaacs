package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConsoleManualTest {

    @Test
    void theShippedManualIsRenderedAsHtml() {
        String html = ConsoleManual.html();
        assertTrue(html.contains("<h1>Component Library manual</h1>"), html);
        assertTrue(html.contains("<ol>"), "the setup steps are a numbered list");
        assertTrue(html.contains("<h2>Document a component</h2>"));
        assertTrue(html.contains("<code>README.md</code>"));
    }

    @Test
    void everyTabAndTheFileNamesTheManualPromisesAreMentioned() {
        String html = ConsoleManual.html();
        for (String word : new String[] { "Page tab", "Projects tab", "Components tab", "Detail page tab", "Refresh &amp; publish tab", "catalogVersion",
                "thumbnail.png", "?sections=", "Update template", "once every 3 hours", "Refresh now is locked", "Refresh when available" }) {
            assertTrue(html.contains(word), word);
        }
    }

    @Test
    void rawHtmlAndUnsafeLinksAreNeutralised() {
        String html = ConsoleManual.render("<script>alert(1)</script>\n\n[x](javascript:alert(1))\n\n<img src=x onerror=alert(1)>");
        assertFalse(html.contains("<script"), html);
        assertFalse(html.contains("<img"), html);
        assertFalse(html.contains("javascript:"), html);
    }
}
