package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CraftAmountTest {
    @Test
    void theOptionCountsItemsOfTheResult() {
        assertEquals(64, CraftAmount.crafts(64, 1));
        assertEquals(16, CraftAmount.crafts(64, 4));
        assertEquals(21, CraftAmount.crafts(64, 3), "never more than asked for");
        assertEquals(1, CraftAmount.crafts(1, 4), "but always one craft");
        assertEquals(576, CraftAmount.crafts(2304, 4));
    }

    @Test
    void aBatchFitsOnTheCursor() {
        assertEquals(16, CraftAmount.batch(100, 4, 64, 64));
        assertEquals(5, CraftAmount.batch(5, 4, 64, 64), "the rest that was asked for");
        assertEquals(3, CraftAmount.batch(100, 4, 64, 3), "no more than the grid holds");
        assertEquals(1, CraftAmount.batch(10, 1, 1, 64), "unstackable results one by one");
        assertEquals(1, CraftAmount.batch(10, 4, 64, 0));
    }
}
