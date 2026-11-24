package com.dept.addons.core.inventory.snapshot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The files of one snapshot. {@link #library()} is the library: every component, its dialog fields and the library's own
 * settings, in one file, so a reader sees one generation and never a mixture. {@link #usageFiles()} hold the pages that use
 * each component, one file per project, kept apart because they can be large and only one component's list is read at a time.
 * Every file has a fixed name and is overwritten by the next run; the usage files are written first and the library last.
 */
public final class SnapshotFiles {

    public static final String LIBRARY_NAME = "library.json";

    private final byte[] library;
    private final Map<String, byte[]> usageFiles;

    SnapshotFiles(byte[] library, Map<String, byte[]> usageFiles) {
        this.library = library;
        this.usageFiles = Collections.unmodifiableMap(new LinkedHashMap<String, byte[]>(usageFiles));
    }

    public byte[] library() {
        return library;
    }

    /** File name to bytes; the names are those of {@link SnapshotBuilder#usageFileName(String)}. */
    public Map<String, byte[]> usageFiles() {
        return usageFiles;
    }
}
