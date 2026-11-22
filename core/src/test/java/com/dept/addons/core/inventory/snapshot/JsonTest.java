package com.dept.addons.core.inventory.snapshot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What the snapshot relies on from Gson: stable bytes and output that is safe to inline in an HTML page. */
class JsonTest {

    @Test
    void sortedMapsGiveTheSameBytesWhateverTheInsertionOrder() {
        TreeMap<String, Object> a = new TreeMap<String, Object>();
        a.put("b", 1);
        a.put("a", 2);
        TreeMap<String, Object> b = new TreeMap<String, Object>();
        b.put("a", 2);
        b.put("b", 1);
        assertEquals("{\"a\":2,\"b\":1}", Json.write(a));
        assertArrayEquals(Json.bytes(a), Json.bytes(b));
    }

    @Test
    void valuesAreWrittenAsPlainJson() {
        TreeMap<String, Object> m = new TreeMap<String, Object>();
        m.put("t", true);
        m.put("l", 12345678901L);
        m.put("list", Arrays.<Object>asList("x", 1, false));
        assertEquals("{\"l\":12345678901,\"list\":[\"x\",1,false],\"t\":true}", Json.write(m));
    }

    @Test
    void textCannotEndAScriptBlockOrBreakTheLine() {
        String json = Json.write("</script><b>&\"\\\n \u0001");
        for (String c : new String[] {"<", ">", "&", " ", "\n"}) {
            assertFalse(json.contains(c), "contains " + c + ": " + json);
        }
    }

    @Test
    void unicodeSurvivesAsUtf8() {
        assertEquals("\"café 日本\"", Json.write("café 日本"));
        assertArrayEquals("\"café\"".getBytes(StandardCharsets.UTF_8), Json.bytes("café"));
    }
}
