package org.overengineer.fastcraftbook.viewer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExtractionStatsTest {
    @Test
    void noFailureNoLine() {
        assertNull(new ExtractionStats().failureLine());
    }

    @Test
    void oneLineForFailedRecipesWithThreeExamples() {
        ExtractionStats s = new ExtractionStats();
        for (int i = 0; i < 10; i++) {
            s.fail(i % 2 == 0 ? "c|mod:r" + i : null, "cat", i, new IllegalStateException("boom" + i));
        }
        assertEquals(10, s.failed);
        assertEquals(3, s.failedExamples.size(), "only a few examples are kept");
        String line = s.failureLine();
        assertNotNull(line);
        assertTrue(line.startsWith("10 recipe(s) could not be read"), line);
        assertTrue(line.contains("c|mod:r0") && line.contains("cat#1"), "the key, or the category and position without one: " + line);
        assertFalse(line.contains("category list"), line);
    }

    @Test
    void failedCategoriesAreNamedToo() {
        ExtractionStats s = new ExtractionStats();
        s.failCategory("minecraft:crafting", new RuntimeException("x"));
        String line = s.failureLine();
        assertNotNull(line);
        assertTrue(line.startsWith("0 recipe(s) and 1 category list(s)"), line);
        assertTrue(line.contains("minecraft:crafting"), line);
    }

    @Test
    void slowestReadsAreSortedAndLimited() {
        ExtractionStats s = new ExtractionStats();
        assertEquals("-", s.slowestReads(3));
        s.readTimes.put("a", new long[]{1_000_000L, 5});
        s.readTimes.put("b", new long[]{9_000_000L, 7});
        s.readTimes.put("c", new long[]{4_000_000L, 1});
        assertEquals("b 7 recipes 9.0ms, c 1 recipes 4.0ms", s.slowestReads(2));
    }
}
