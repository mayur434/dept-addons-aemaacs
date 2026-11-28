package com.dept.addons.core.inventory.template;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * The template and policies of the library page as the product ships them. They are the definition files of the
 * {@code ui.content} package ({@code .content.xml}, the content package's document view), copied into the bundle at build time,
 * so there is one source and it can be applied again to an instance that already has an older copy (the package install never
 * replaces an existing template).
 *
 * <p>Only the small part of the format these files use is read: elements are nodes, attributes are properties, with the
 * {@code {Boolean}}, {@code {Long}} and {@code {Double}} type prefixes and {@code [a,b]} string arrays. Anything else fails loudly
 * so a new kind of value cannot be applied wrongly without anyone noticing.
 */
public final class TemplateSource {

    /** One node of a definition file: its name, its properties (typed) and its child nodes, in file order. */
    public static final class Node {
        public final String name;
        public final Map<String, Object> props = new LinkedHashMap<String, Object>();
        public final List<Node> children = new ArrayList<Node>();

        Node(String name) {
            this.name = name;
        }

        public Node child(String childName) {
            for (Node c : children) {
                if (c.name.equals(childName)) {
                    return c;
                }
            }
            return null;
        }

        /** The same node under another name (the root of a file has no name of its own; its folder gives it one). */
        public Node named(String newName) {
            Node n = new Node(newName);
            n.props.putAll(props);
            n.children.addAll(children);
            return n;
        }
    }

    static final String BASE = "/com/dept/addons/core/inventory/template/";

    /** The folder of the template in the package, below the {@code wcm} folder. */
    static final String TEMPLATE_DIR = "templates/component-library/";

    /** Every definition file this class reads. A test fails the build when the package holds one that is not listed here. */
    static final String[] FILES = {
        "policies/.content.xml",
        TEMPLATE_DIR + ".content.xml",
        TEMPLATE_DIR + "structure/.content.xml",
        TEMPLATE_DIR + "initial/.content.xml",
        TEMPLATE_DIR + "policies/.content.xml"
    };

    private TemplateSource() {
    }

    /** The whole template as one tree: the template with its content, its structure, its initial content and its policy mappings. */
    public static Node template() {
        Node t = read(TEMPLATE_DIR + ".content.xml").named("component-library");
        t.children.add(read(TEMPLATE_DIR + "structure/.content.xml").named("structure"));
        t.children.add(read(TEMPLATE_DIR + "initial/.content.xml").named("initial"));
        t.children.add(read(TEMPLATE_DIR + "policies/.content.xml").named("policies"));
        return t;
    }

    /** The shipped policies, from the {@code policies} folder of the package. */
    public static Node policies() {
        return read("policies/.content.xml").named("policies");
    }

    /** The version of the shipped template: it goes up whenever the template changes in a way that must reach existing installs. */
    public static long version() {
        Node content = read(TEMPLATE_DIR + ".content.xml").child("jcr:content");
        Object v = content == null ? null : content.props.get("templateVersion");
        if (!(v instanceof Long)) {
            throw new IllegalStateException("The shipped template has no templateVersion");
        }
        return ((Long) v).longValue();
    }

    static Node read(String file) {
        try (InputStream in = TemplateSource.class.getResourceAsStream(BASE + file)) {
            if (in == null) {
                throw new IllegalStateException("The template definition is not in the bundle: " + file);
            }
            return parse(in, file);
        } catch (IOException e) {
            throw new IllegalStateException("The template definition could not be read: " + file, e);
        }
    }

    static Node parse(InputStream in, String file) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false); // keep names like jcr:content and sling:resourceType as written
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return node("", builder.parse(in).getDocumentElement(), file);
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new IllegalStateException("The template definition is not valid XML: " + file, e);
        }
    }

    private static Node node(String name, Element element, String file) {
        Node n = new Node(name);
        NamedNodeMap attrs = element.getAttributes();
        for (int i = 0; i < attrs.getLength(); i++) {
            Attr a = (Attr) attrs.item(i);
            if (a.getName().startsWith("xmlns")) {
                continue;
            }
            n.props.put(a.getName(), value(a.getValue(), file + " " + a.getName()));
        }
        NodeList kids = element.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            if (kids.item(i) instanceof Element) {
                Element child = (Element) kids.item(i);
                n.children.add(node(child.getTagName(), child, file));
            }
        }
        return n;
    }

    /** One property value in the package's notation. */
    static Object value(String raw, String where) {
        if (raw.startsWith("{")) {
            int end = raw.indexOf('}');
            if (end < 0) {
                throw new IllegalStateException("Unreadable value in " + where + ": " + raw);
            }
            String type = raw.substring(1, end);
            String rest = raw.substring(end + 1);
            try {
                if ("Boolean".equals(type)) {
                    return Boolean.valueOf(rest);
                }
                if ("Long".equals(type)) {
                    return Long.valueOf(rest);
                }
                if ("Double".equals(type)) {
                    return Double.valueOf(rest);
                }
                if ("String".equals(type)) {
                    return rest;
                }
            } catch (NumberFormatException e) {
                throw new IllegalStateException("Unreadable " + type + " in " + where + ": " + raw, e);
            }
            throw new IllegalStateException("A value type this reader does not know (" + type + ") in " + where);
        }
        if (raw.startsWith("[") && raw.endsWith("]")) {
            return strings(raw.substring(1, raw.length() - 1));
        }
        if (raw.startsWith("\\")) {
            return raw.substring(1); // a leading backslash only protects a leading { or [
        }
        return raw;
    }

    private static String[] strings(String inner) {
        List<String> out = new ArrayList<String>();
        if (!inner.isEmpty()) {
            StringBuilder cur = new StringBuilder();
            for (int i = 0; i < inner.length(); i++) {
                char c = inner.charAt(i);
                if (c == '\\' && i + 1 < inner.length()) {
                    cur.append(inner.charAt(++i));
                } else if (c == ',') {
                    out.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
            out.add(cur.toString());
        }
        return out.toArray(new String[0]);
    }
}
