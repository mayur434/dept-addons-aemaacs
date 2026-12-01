package com.dept.addons.core.audit.content;

import com.day.cq.wcm.api.Page;
import java.util.Locale;

/**
 * The language of a page, asked of the page itself. AEM's language service is not used: it walks up to the repository root,
 * which the audit cannot read, and logs a warning for every page.
 */
final class PageLanguage {

    private PageLanguage() {
    }

    /** Null when neither a page nor its path names a language: AEM then answers with the language of the server. */
    static Locale of(Page page) {
        Locale locale = page == null ? null : page.getLanguage(false);
        if (locale == null) {
            return null;
        }
        for (Page at = page; at != null; at = at.getParent()) {
            if (!at.getProperties().get("jcr:language", "").isEmpty()) {
                return locale;
            }
        }
        String language = locale.getLanguage();
        for (String name : page.getPath().split("/")) {
            String folded = name.toLowerCase(Locale.ROOT).replace('-', '_');
            if (folded.equals(language) || folded.startsWith(language + "_")) {
                return locale;
            }
        }
        return null;
    }
}
