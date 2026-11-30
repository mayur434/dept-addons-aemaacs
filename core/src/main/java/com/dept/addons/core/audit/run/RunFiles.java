package com.dept.addons.core.audit.run;

import com.google.gson.Gson;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The files of one run: compressed JSON in plain {@code nt:file} nodes below the run record, never in the DAM. Files under
 * {@code stage-data/} pass data from one stage to the next and are removed when the run ends; the others are its results and are
 * removed with the run.
 */
public final class RunFiles {

    /**
     * Below the run record. Not {@code stage}: the record has a property of that name, and in the repository a node's
     * properties are its child resources too.
     */
    static final String STAGE_FOLDER = "stage-data";

    private static final Gson GSON = new Gson();

    private RunFiles() {
    }

    /**
     * Stores a value, replacing what a repeated stage stored before, and commits.
     *
     * @param name {@code analysis.json.gz}, or {@code stage-data/<name>} for data passed between stages
     */
    public static void write(ResourceResolver resolver, String runId, String name, Object value) throws IOException {
        Resource parent = run(resolver, runId);
        String file = name;
        if (name.startsWith(STAGE_FOLDER + "/")) {
            file = name.substring(STAGE_FOLDER.length() + 1);
            Resource folder = parent.getChild(STAGE_FOLDER);
            parent = folder != null ? folder : resolver.create(parent, STAGE_FOLDER, type("sling:Folder"));
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Writer out = new OutputStreamWriter(new GZIPOutputStream(bytes), StandardCharsets.UTF_8)) {
            GSON.toJson(value, out);
        }
        Resource old = parent.getChild(file);
        if (old != null) {
            resolver.delete(old);
        }
        Resource created = resolver.create(parent, file, type("nt:file"));
        Map<String, Object> content = type("nt:resource");
        content.put("jcr:mimeType", "application/gzip");
        content.put("jcr:lastModified", Calendar.getInstance());
        content.put("jcr:data", new ByteArrayInputStream(bytes.toByteArray()));
        resolver.create(created, "jcr:content", content);
        resolver.commit();
    }

    /** The stored value, or null when there is no such file. */
    public static <T> T read(ResourceResolver resolver, String runId, String name, Type type) throws IOException {
        Resource file = run(resolver, runId).getChild(name);
        Resource content = file == null ? null : file.getChild("jcr:content");
        InputStream data = content == null ? null : content.getValueMap().get("jcr:data", InputStream.class);
        if (data == null) {
            return null;
        }
        try (Reader in = new InputStreamReader(new GZIPInputStream(data), StandardCharsets.UTF_8)) {
            return GSON.fromJson(in, type);
        }
    }

    /** Removes the data passed between stages; the caller commits. */
    static void deleteStageData(ResourceResolver resolver, String runId) throws PersistenceException {
        Resource folder = resolver.getResource(RunStore.ROOT + "/" + runId + "/" + STAGE_FOLDER);
        if (folder != null) {
            resolver.delete(folder);
        }
    }

    private static Resource run(ResourceResolver resolver, String runId) throws IOException {
        if (RunStore.find(resolver, runId) == null) {
            throw new IOException("There is no run " + runId);
        }
        return resolver.getResource(RunStore.ROOT + "/" + runId);
    }

    private static Map<String, Object> type(String primaryType) {
        Map<String, Object> values = new HashMap<String, Object>();
        values.put("jcr:primaryType", primaryType);
        return values;
    }
}
