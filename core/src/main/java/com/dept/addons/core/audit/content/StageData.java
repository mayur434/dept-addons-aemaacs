package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.run.RunFiles;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The stage files of the content stages. Records are collected and saved in compressed parts, each part in the same commit
 * as the checkpoint ({@link ContentData.State}) that says what is finished: a repeated stage skips that and loses at most
 * what was read since.
 */
public final class StageData {

    public static final String USAGE = "usage";
    public static final String PAGES = "pages";
    public static final String REFERENCES = "references";

    static final String STATE_FILE = "stage-data/content-state.json.gz";
    static final String TEMPLATES_FILE = "stage-data/templates.json.gz";

    private final ResourceResolver resolver;
    private final String runId;
    private final int checkpointEvery;
    private final Map<String, List<Object>> waiting = new LinkedHashMap<String, List<Object>>();
    private long savedAtHits;
    private int unsaved;

    final ContentData.State state;

    private StageData(ResourceResolver resolver, String runId, int checkpointEvery, ContentData.State state) {
        this.resolver = resolver;
        this.runId = runId;
        this.checkpointEvery = checkpointEvery;
        this.state = state;
        this.savedAtHits = state.indexHits;
    }

    static StageData open(ResourceResolver resolver, String runId, int checkpointEvery) throws IOException {
        ContentData.State state = state(resolver, runId);
        return new StageData(resolver, runId, checkpointEvery, state == null ? new ContentData.State() : state);
    }

    /** The checkpoint of a run, or null when no content stage saved anything. */
    public static ContentData.State state(ResourceResolver resolver, String runId) throws IOException {
        return RunFiles.read(resolver, runId, STATE_FILE, ContentData.State.class);
    }

    /** The templates a content stage found, or null when none was looked for. */
    public static ContentData.Templates templates(ResourceResolver resolver, String runId) throws IOException {
        return RunFiles.read(resolver, runId, TEMPLATES_FILE, ContentData.Templates.class);
    }

    /** Every record of one kind that a checkpoint names, in the order it was saved. */
    public static <T> void each(ResourceResolver resolver, String runId, ContentData.State state, String kind, Class<T> type,
            Consumer<? super T> each) throws IOException {
        Integer parts = state.parts.get(kind);
        for (int part = 1; parts != null && part <= parts.intValue(); part++) {
            if (!RunFiles.readLines(resolver, runId, part(kind, part), type, each)) {
                throw new IOException("A stage file of run " + runId + " is missing: " + part(kind, part));
            }
        }
    }

    static String part(String kind, int number) {
        return "stage-data/" + kind + "-" + String.format(Locale.ROOT, "%05d", Integer.valueOf(number)) + ".ndjson.gz";
    }

    <T> void each(String kind, Class<T> type, Consumer<? super T> each) throws IOException {
        each(resolver, runId, state, kind, type, each);
    }

    void add(String kind, Object record) {
        List<Object> records = waiting.get(kind);
        if (records == null) {
            records = new ArrayList<Object>();
            waiting.put(kind, records);
        }
        records.add(record);
        unsaved++;
    }

    void writeTemplates(ContentData.Templates templates) throws IOException {
        // if the checkpoint below is lost, the templates are simply read again
        RunFiles.write(resolver, runId, TEMPLATES_FILE, templates);
        state.templatesDone = true;
        checkpoint();
    }

    /** To be called only between two units of work: what was added belongs to units that are finished. */
    void checkpointIfDue() throws IOException {
        if (unsaved >= checkpointEvery || state.indexHits - savedAtHits >= checkpointEvery) {
            checkpoint();
        }
    }

    void checkpoint() throws IOException {
        for (Map.Entry<String, List<Object>> kind : waiting.entrySet()) {
            if (!kind.getValue().isEmpty()) {
                Integer before = state.parts.get(kind.getKey());
                int number = before == null ? 1 : before.intValue() + 1;
                RunFiles.writeLines(resolver, runId, part(kind.getKey(), number), kind.getValue());
                state.parts.put(kind.getKey(), Integer.valueOf(number));
                kind.getValue().clear();
            }
        }
        RunFiles.write(resolver, runId, STATE_FILE, state);
        unsaved = 0;
        savedAtHits = state.indexHits;
    }
}
