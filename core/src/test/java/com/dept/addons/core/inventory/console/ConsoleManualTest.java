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
        assertTrue(html.contains("<h2>Add pictures and a README</h2>"));
        assertTrue(html.contains("<code>README.md</code>"));
    }

    @Test
    void everyTabAndTheFileNamesTheManualPromisesAreMentioned() {
        String html = ConsoleManual.html();
        for (String word : new String[] { "Library tab", "Projects tab", "Components tab", "Display tab", "Refresh and publish tab", "catalogOwner",
                "thumbnail.png", "?sections=" }) {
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
