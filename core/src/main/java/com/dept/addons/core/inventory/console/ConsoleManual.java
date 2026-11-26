package com.dept.addons.core.inventory.console;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * The manual the Setup console shows to its administrators: {@code README.md} next to this class, turned into HTML by
 * CommonMark. Raw HTML in the file is escaped and unsafe link targets are removed, so what the console inserts into the page
 * can only be markup that CommonMark itself produced. The result is built once.
 */
public final class ConsoleManual {

    static final String RESOURCE = "README.md";

    private static volatile String html;

    private ConsoleManual() {
    }

    /** The manual as HTML; an empty string when the file is missing from the bundle. */
    public static String html() {
        String cached = html;
        if (cached == null) {
            cached = render(markdown());
            html = cached;
        }
        return cached;
    }

    static String render(String markdown) {
        Node document = Parser.builder().build().parse(markdown);
        return HtmlRenderer.builder().escapeHtml(true).sanitizeUrls(true).build().render(document);
    }

    private static String markdown() {
        try (InputStream in = ConsoleManual.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                return "";
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }
}
