package com.dept.addons.core.inventory.snapshot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The files of one snapshot. {@link #dataFiles()} are immutable (their names contain a hash of their bytes) and are
 * written first; {@link #manifest()} is the only mutable file, written last, so a reader that finds a manifest always
 * finds every file it names.
 */
public final class SnapshotFiles {

    public static final String MANIFEST_NAME = "manifest.json";

    private final Map<String, byte[]> dataFiles;
    private final byte[] manifest;

    SnapshotFiles(Map<String, byte[]> dataFiles, byte[] manifest) {
        this.dataFiles = Collections.unmodifiableMap(new LinkedHashMap<String, byte[]>(dataFiles));
        this.manifest = manifest;
    }

    /** File name to bytes, in the order they must be written. */
    public Map<String, byte[]> dataFiles() {
        return dataFiles;
    }

    public byte[] manifest() {
        return manifest;
    }
}
