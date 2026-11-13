package org.overengineer.fastcraftbook.search;

import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

class PinyinTableTest {
    @Test
    void convertsHanziToFullPinyinAndInitials() throws Exception {
        PinyinTable t;
        try (InputStream in = PinyinTable.class.getResourceAsStream("/assets/fastcraftbook/pinyin.txt")) {
            assertNotNull(in, "pinyin table on the classpath");
            t = PinyinTable.load(in);
        }
        String ironIngot = "铁锭";
        assertEquals("tieding", t.full(ironIngot));
        assertEquals("td", t.initials(ironIngot));
        assertEquals("shitou x2", t.full("石头 x2"), "other characters are kept");
        assertTrue(t.hasHanzi("工作台"));
        assertFalse(t.hasHanzi("iron ingot"));
    }
}
