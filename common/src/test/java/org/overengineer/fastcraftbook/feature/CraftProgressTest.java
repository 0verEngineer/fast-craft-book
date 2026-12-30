package org.overengineer.fastcraftbook.feature;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CraftProgressTest {
    private static final long LATER = CraftProgress.SHOW_AFTER_NANOS;

    @AfterEach
    void end() {
        CraftProgress.end();
    }

    @Test
    void onlyCraftsThatTakeAWhileHaveABar() {
        assertNull(CraftProgress.visible(LATER));
        CraftProgress.begin(10, 0);
        assertNull(CraftProgress.visible(LATER - 1));
        assertNotNull(CraftProgress.visible(LATER));
        CraftProgress.end();
        assertNull(CraftProgress.visible(LATER));
        CraftProgress.begin(1, 0);
        assertNull(CraftProgress.visible(LATER), "a single craft has no progress to show");
    }

    @Test
    void percentOfTheCrafts() {
        CraftProgress.begin(8, 0);
        assertEquals(0, CraftProgress.visible(LATER).percent());
        CraftProgress.advance(2);
        assertEquals(25, CraftProgress.visible(LATER).percent());
        CraftProgress.extend(2);
        assertEquals(20, CraftProgress.visible(LATER).percent());
        CraftProgress.advance(100);
        assertEquals(100, CraftProgress.visible(LATER).percent(), "never more than all");
    }

    @Test
    void intermediatesAndTheRecipeAreOneBar() {
        CraftProgress.begin(12 + 6, 0);
        CraftProgress.advance(12);
        int before = CraftProgress.visible(LATER).percent();
        CraftProgress chain = CraftProgress.current();
        CraftProgress.end();
        CraftProgress.begin(6, LATER);
        CraftProgress.precededBy(chain);
        assertEquals(before, CraftProgress.visible(LATER).percent(), "the bar neither jumps nor starts its waiting time again");
        CraftProgress.advance(6);
        assertEquals(100, CraftProgress.visible(LATER).percent());
    }
}
