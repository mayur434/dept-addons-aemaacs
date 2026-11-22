package com.dept.addons.core.inventory.snapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonTest {

    @Test
    void keysAreSortedWhateverTheInsertionOrder() {
        Map<String, Object> a = new LinkedHashMap<String, Object>();
        a.put("b", 1);
        a.put("a", 2);
        Map<String, Object> b = new HashMap<String, Object>();
        b.put("a", 2);
        b.put("b", 1);
        assertEquals("{\"a\":2,\"b\":1}", Json.write(a));
        assertEquals(Json.write(a), Json.write(b));
    }

    @Test
    void valuesAreWrittenExactly() {
        Map<String, Object> m = new HashMap<String, Object>();
        m.put("n", null);
        m.put("t", true);
        m.put("l", 12345678901L);
        m.put("list", Arrays.<Object>asList("x", 1, false, new ArrayList<Object>()));
        assertEquals("{\"l\":12345678901,\"list\":[\"x\",1,false,[]],\"n\":null,\"t\":true}", Json.write(m));
    }

    @Test
    void textIsEscapedSoItCannotBreakOutOfAScriptBlock() {
        String json = Json.write("</script><b>&\"\\\n\u2028\u0001\u007f");
        assertFalse(json.contains("<"));
        assertFalse(json.contains(">"));
        assertFalse(json.contains("&"));
        assertFalse(json.contains("\u2028"));
        assertEquals("\"\\u003c/script\\u003e\\u003cb\\u003e\\u0026\\\"\\\\\\n\\u2028\\u0001\\u007f\"", json);
    }

    @Test
    void unicodeSurvivesAsUtf8() {
        assertEquals("\"caf\u00e9 \u65e5\u672c\"", Json.write("caf\u00e9 \u65e5\u672c"));
    }

    @Test
    void valuesThatCouldMakeOutputMachineDependentAreRefused() {
        assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                Json.write(1.5d);
            }
        });
        assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                Json.write(new java.util.Date());
            }
        });
    }
}
