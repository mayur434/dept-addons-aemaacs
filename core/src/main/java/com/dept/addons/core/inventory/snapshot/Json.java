package com.dept.addons.core.inventory.snapshot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;

/**
 * JSON output through Gson, which AEM provides on both platforms. Two properties of the snapshot depend on how it is used:
 * <ul>
 *   <li>the same data must give the same bytes (the content hash is the file name), so every map handed in is a
 *       {@link java.util.TreeMap} (sorted keys) and no null values are written;</li>
 *   <li>the text may be inlined in an HTML page: Gson's default escapes {@code <}, {@code >}, {@code &}, {@code =},
 *       {@code '} and the JavaScript line separators, so it cannot end a script block.</li>
 * </ul>
 */
public final class Json {

    private static final Gson GSON = new GsonBuilder().create();

    private Json() {
    }

    public static String write(Object value) {
        return GSON.toJson(value);
    }

    public static byte[] bytes(Object value) {
        return write(value).getBytes(StandardCharsets.UTF_8);
    }
}
