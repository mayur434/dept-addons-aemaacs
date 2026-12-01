package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.settings.AuditSettings;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.BufferedReader;
import java.io.BufferedWriter;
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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The files of one run: compressed JSON in plain {@code nt:file} nodes below the run record, never in the DAM. Files under
 * {@code stage-data/} pass data from one stage to the next and are removed when the run ends. A run that does not succeed
 * loses its results as soon as it ends. Those of a successful run are removed with the run: its results, and under
 * {@code reuse-data/} what it keeps of what it read, so that later questions can be answered without reading it again.
 */
public final class RunFiles {

    /**
     * Below the run record. Not {@code stage}: the record has a property of that name, and in the repository a node's
     * properties are its child resources too.
     */
    static final String STAGE_FOLDER = "stage-data";
    /** Below the run record: removed when the run does not succeed, otherwise together with the run. */
    static final String REUSE_FOLDER = "reuse-data";

    private static final Gson GSON = new Gson();

    private RunFiles() {
    }

    /**
     * Stores a value, replacing what a repeated stage stored before, and commits.
     *
     * @param name {@code analysis.json.gz}, {@code stage-data/<name>} for data passed between stages, or
     *             {@code reuse-data/<name>} for data kept for later runs
     */
    public static void write(ResourceResolver resolver, String runId, String name, Object value) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Writer out = compressed(bytes)) {
            GSON.toJson(value, out);
        }
        store(resolver, runId, name, bytes);
        resolver.commit();
    }

    /**
     * Stores one value per line, compressing as it goes, and does <em>not</em> commit: the file is saved with the next
     * {@link #write} or commit of the caller, so a part of a stage file and the checkpoint that names it are saved together.
     */
    public static void writeLines(ResourceResolver resolver, String runId, String name, Iterable<?> values) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Writer out = compressed(bytes)) {
            for (Object value : values) {
                // compact JSON never holds a line break: Gson escapes them inside texts
                GSON.toJson(value, out);
                out.write('\n');
            }
        }
        store(resolver, runId, name, bytes);
    }

    /**
     * Reads a file written by {@link #writeLines}, one value at a time.
     *
     * @return false when there is no such file
     */
    public static <T> boolean readLines(ResourceResolver resolver, String runId, String name, Class<T> type, Consumer<? super T> each)
            throws IOException {
        InputStream data = data(resolver, runId, name);
        if (data == null) {
            return false;
        }
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(data), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                each.accept(GSON.fromJson(line, type));
            }
        }
        return true;
    }

    private static Writer compressed(ByteArrayOutputStream bytes) throws IOException {
        return new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(bytes), StandardCharsets.UTF_8));
    }

    private static void store(ResourceResolver resolver, String runId, String name, ByteArrayOutputStream bytes) throws IOException {
        Resource parent = run(resolver, runId);
        String file = name;
        for (String subfolder : new String[] {STAGE_FOLDER, REUSE_FOLDER}) {
            if (name.startsWith(subfolder + "/")) {
                file = name.substring(subfolder.length() + 1);
                Resource folder = parent.getChild(subfolder);
                parent = folder != null ? folder : resolver.create(parent, subfolder, type("sling:Folder"));
            }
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
    }

    /** The stored value, or null when there is no such file. */
    public static <T> T read(ResourceResolver resolver, String runId, String name, Type type) throws IOException {
        return read(resolver, runId, name, type, GSON);
    }

    /**
     * As {@link #read}, but equal texts of the file become one object: a result names the same pages and resource types
     * many times over.
     */
    public static <T> T readShared(ResourceResolver resolver, String runId, String name, Type type) throws IOException {
        final Map<String, String> known = new HashMap<String, String>();
        TypeAdapter<String> once = new TypeAdapter<String>() {
            @Override
            public String read(JsonReader in) throws IOException {
                String value = in.nextString();
                String first = known.putIfAbsent(value, value);
                return first == null ? value : first;
            }

            @Override
            public void write(JsonWriter out, String value) throws IOException {
                out.value(value);
            }
        };
        return read(resolver, runId, name, type, new GsonBuilder().registerTypeAdapter(String.class, once.nullSafe()).create());
    }

    private static <T> T read(ResourceResolver resolver, String runId, String name, Type type, Gson gson) throws IOException {
        InputStream data = data(resolver, runId, name);
        if (data == null) {
            return null;
        }
        try (Reader in = new InputStreamReader(new GZIPInputStream(data), StandardCharsets.UTF_8)) {
            return gson.fromJson(in, type);
        }
    }

    /** Stores a file that is downloaded as it is, such as a report, replacing one of the same name, and commits. */
    public static void writeBinary(ResourceResolver resolver, String runId, String name, String mimeType, InputStream data)
            throws IOException {
        Resource parent = run(resolver, runId);
        Resource old = parent.getChild(name);
        if (old != null) {
            resolver.delete(old);
        }
        Resource created = resolver.create(parent, name, type("nt:file"));
        Map<String, Object> content = type("nt:resource");
        content.put("jcr:mimeType", mimeType);
        content.put("jcr:lastModified", Calendar.getInstance());
        content.put("jcr:data", data);
        resolver.create(created, "jcr:content", content);
        resolver.commit();
    }

    private static InputStream data(ResourceResolver resolver, String runId, String name) throws IOException {
        Resource file = run(resolver, runId).getChild(name);
        Resource content = file == null ? null : file.getChild("jcr:content");
        return content == null ? null : content.getValueMap().get("jcr:data", InputStream.class);
    }

    /** Removes the data passed between stages; the caller commits. */
    static void deleteStageData(ResourceResolver resolver, String runId) throws PersistenceException {
        delete(resolver, runId, STAGE_FOLDER);
    }

    /**
     * Removes everything a run produced: stage data, data kept for later runs, analysis, summary and reports. Only the record
     * and the settings the run used stay. The caller commits.
     */
    static void deleteResults(ResourceResolver resolver, String runId) throws PersistenceException {
        Resource run = resolver.getResource(RunStore.ROOT + "/" + runId);
        if (run == null) {
            return;
        }
        List<Resource> produced = new ArrayList<Resource>();
        for (Resource child : run.getChildren()) {
            if (!AuditSettings.RUN_FILE.equals(child.getName())) {
                produced.add(child);
            }
        }
        for (Resource child : produced) {
            resolver.delete(child);
        }
    }

    private static void delete(ResourceResolver resolver, String runId, String subfolder) throws PersistenceException {
        Resource folder = resolver.getResource(RunStore.ROOT + "/" + runId + "/" + subfolder);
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
