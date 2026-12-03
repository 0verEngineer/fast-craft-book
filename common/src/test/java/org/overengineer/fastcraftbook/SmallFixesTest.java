package org.overengineer.fastcraftbook;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** M25: small robustness fixes that need no game. */
class SmallFixesTest {
    /** N11: nulls in a hand-edited or damaged state file must not survive loading. */
    @Test
    void stateFileNullsAreDropped() {
        String json = "{\"open\":true,\"positions\":{\"a\":null,\"b\":{\"tab\":null,\"page\":2,\"category\":3},"
                + "\"c\":{\"tab\":\"x\",\"page\":1}},\"pins\":[\"minecraft:stick\",null]}";
        PersistentState.Data d = new Gson().fromJson(json, PersistentState.Data.class);
        d.sanitize();
        assertFalse(d.positions.containsKey("a"));
        assertEquals("", d.positions.get("b").tab);
        assertEquals(2, d.positions.get("b").page);
        assertEquals("x", d.positions.get("c").tab);
        assertEquals(java.util.Set.of("minecraft:stick"), d.pins);
    }

    /** C2: an error in the report has no leftover placeholder. */
    @Test
    void errorHasNoLiteralBraces() {
        Diagnostics.error("Index build failed", new RuntimeException("boom"));
        java.util.List<String> all = Diagnostics.recentWarnings();
        String last = all.get(all.size() - 1);
        assertTrue(last.contains("Index build failed (java.lang.RuntimeException: boom)"), last);
        assertFalse(last.contains("{}"), last);
    }
}
