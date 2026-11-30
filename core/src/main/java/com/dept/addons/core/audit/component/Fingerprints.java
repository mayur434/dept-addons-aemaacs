package com.dept.addons.core.audit.component;

import com.dept.addons.core.common.run.RunBudget;
import com.google.gson.Gson;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.sling.api.resource.Resource;

/**
 * A fingerprint of every "file" of a component folder, so two components can be compared file by file.
 *
 * <p>The reference engine compared the files of the project's source. The repository holds nodes, so they are grouped the
 * way AEM writes them to files: an {@code nt:file} is a file; a folder node is a {@code .content.xml} of its own
 * properties; any other node (a dialog, for instance) is a folder whose {@code .content.xml} holds it and everything below
 * it; an edit configuration is a plain {@code .xml} file, which the reference engine did not compare. Keys are the file
 * names AEM would write. Labels, group, super type, icon, dates and users are left out, and the project's own name is
 * replaced by a placeholder, so a copy under another project compares equal.
 */
public final class Fingerprints {

    private static final List<String> COMPARED = Arrays.asList(".content.xml", ".html", ".jsp", ".jspf", ".js", ".css", ".less",
            ".scss", ".json");
    private static final Set<String> VOLATILE = new HashSet<String>(Arrays.asList("jcr:title", "jcr:description", "componentGroup",
            "sling:resourceSuperType", "cq:icon", "cq:lastModified", "cq:lastModifiedBy", "jcr:created", "jcr:createdBy",
            "jcr:lastModified", "jcr:lastModifiedBy", "jcr:mixinTypes",
            // versioning bookkeeping that never reaches a file
            "jcr:baseVersion", "jcr:versionHistory", "jcr:predecessors", "jcr:isCheckedOut"));
    private static final Set<String> FOLDERS = new HashSet<String>(Arrays.asList("cq:Component", "nt:folder", "sling:Folder",
            "sling:OrderedFolder", "cq:ClientLibraryFolder"));
    private static final String EDIT_CONFIG = "cq:EditConfig";
    private static final int MAX_FILE_BYTES = 5 * 1024 * 1024;
    private static final Gson GSON = new Gson();

    private final String token;
    private final String componentName;
    private final RunBudget budget;
    private final Map<String, String> hashes = new TreeMap<String, String>();

    private Fingerprints(String token, String componentName, RunBudget budget) {
        this.token = token;
        this.componentName = componentName;
        this.budget = budget;
    }

    /** @param projectName replaced by a placeholder wherever it appears */
    public static Map<String, String> of(Resource component, String projectName, RunBudget budget) throws IOException {
        Fingerprints f = new Fingerprints(projectName, component.getName(), budget);
        f.folder(component, "");
        return f.hashes;
    }

    private static String type(Resource resource) {
        return resource.getValueMap().get("jcr:primaryType", "");
    }

    private static boolean isFile(Resource resource) {
        return "nt:file".equals(type(resource));
    }

    /** The name AEM gives a node on disk: {@code cq:dialog} becomes {@code _cq_dialog}. */
    static String fileName(String nodeName) {
        int colon = nodeName.indexOf(':');
        return colon < 0 ? nodeName : "_" + nodeName.substring(0, colon) + "_" + nodeName.substring(colon + 1);
    }

    /** A node that becomes a folder on disk, with its own {@code .content.xml}. */
    private void folder(Resource node, String path) throws IOException {
        budget.checkpoint();
        boolean plain = FOLDERS.contains(type(node));
        if (!"nt:folder".equals(type(node))) {
            Map<String, Object> content = describe(node, plain, path);
            put(path + ".content.xml", GSON.toJson(content));
        }
        if (plain) {
            for (Resource child : node.getChildren()) {
                child(child, path, path.isEmpty());
            }
        }
    }

    private void child(Resource child, String path, boolean direct) throws IOException {
        String type = type(child);
        if (child.getName().startsWith("rep:") || EDIT_CONFIG.equals(type)) {
            return;
        }
        if (isFile(child)) {
            file(child, path, direct);
        } else {
            folder(child, path + fileName(child.getName()) + "/");
        }
    }

    /** The properties of a node and, for a node written as one document, of everything below it. */
    private Map<String, Object> describe(Resource node, boolean ownOnly, String path) throws IOException {
        Map<String, Object> out = new TreeMap<String, Object>();
        for (Map.Entry<String, Object> property : node.getValueMap().entrySet()) {
            if (!VOLATILE.contains(property.getKey())) {
                out.put("@" + property.getKey(), value(property.getValue()));
            }
        }
        if (ownOnly) {
            return out;
        }
        for (Resource child : node.getChildren()) {
            budget.checkpoint();
            if (isFile(child) || FOLDERS.contains(type(child))) {
                child(child, path, false);
            } else if (!child.getName().startsWith("rep:")) {
                out.put(child.getName(), describe(child, false, path + fileName(child.getName()) + "/"));
            }
        }
        return out;
    }

    /** The value with its type, so the text "5" and the number 5 differ, as they do in the files. */
    private static Object value(Object value) throws IOException {
        if (value instanceof Object[]) {
            List<Object> items = new ArrayList<Object>();
            for (Object item : (Object[]) value) {
                items.add(value(item));
            }
            return items;
        }
        if (value instanceof Calendar) {
            return "{Date}" + ((Calendar) value).toInstant();
        }
        if (value instanceof InputStream) {
            return "{Binary}" + hash(bytes((InputStream) value));
        }
        return value instanceof String ? value : "{" + value.getClass().getSimpleName() + "}" + value;
    }

    private void file(Resource file, String path, boolean direct) throws IOException {
        budget.checkpoint();
        String name = fileName(file.getName());
        boolean compared = false;
        for (String ending : COMPARED) {
            compared |= name.endsWith(ending);
        }
        InputStream stream = compared ? file.adaptTo(InputStream.class) : null;
        if (stream == null) {
            return;
        }
        String key = path + name;
        int dot = name.lastIndexOf('.');
        // a script is named after its component: key it neutrally, so copies are compared script to script
        if (direct && dot > 0 && name.substring(0, dot).equals(componentName)) {
            key = "__NAME__" + name.substring(dot);
        }
        put(key, trim(new String(bytes(stream), StandardCharsets.UTF_8).replace("\r\n", "\n")));
    }

    private void put(String key, String text) {
        hashes.put(key, hash(replaceToken(text).getBytes(StandardCharsets.UTF_8)));
    }

    private String replaceToken(String text) {
        return token == null || token.isEmpty() ? text : text.replace(token, "__SITE__");
    }

    /** Trims what JavaScript's {@code trim} trims, as the reference engine did. */
    static String trim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && isSpace(text.charAt(from))) {
            from++;
        }
        while (to > from && isSpace(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean isSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '﻿';
    }

    private static byte[] bytes(InputStream stream) throws IOException {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int read = in.read(buffer); read >= 0 && out.size() < MAX_FILE_BYTES; read = in.read(buffer)) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    /** The first 16 hexadecimal characters of the SHA-256. */
    static String hash(byte[] content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", Integer.valueOf(digest[i] & 0xff)));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
