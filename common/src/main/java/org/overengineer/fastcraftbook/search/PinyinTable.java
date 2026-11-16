package org.overengineer.fastcraftbook.search;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Hanzi to toneless pinyin for the BMP CJK range (U+3400..U+9FFF), loaded from
 * {@code assets/fastcraftbook/pinyin.txt} (derived from the Unicode Unihan database).
 * Headless.
 */
public final class PinyinTable {
    private static final int BASE = 0x3400;
    private static final int END = 0x9FFF;
    private final String[] table = new String[END - BASE + 1];

    public static PinyinTable load(InputStream in) throws IOException {
        PinyinTable t = new PinyinTable();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') {
                    continue;
                }
                int sp = line.indexOf(' ');
                int cp = Integer.parseInt(line, 0, sp, 16);
                if (cp >= BASE && cp <= END) {
                    t.table[cp - BASE] = line.substring(sp + 1).intern();
                }
            }
        }
        return t;
    }

    public String pinyin(char c) {
        return c >= BASE && c <= END ? table[c - BASE] : null;
    }

    /** True if the text contains at least one character with a pinyin reading. */
    public boolean hasHanzi(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (pinyin(text.charAt(i)) != null) {
                return true;
            }
        }
        return false;
    }

    /** Full pinyin without separators, other characters kept. */
    public String full(String text) {
        StringBuilder sb = new StringBuilder(text.length() * 3);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String p = pinyin(c);
            if (p != null) {
                sb.append(p);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Initials only, other characters kept. */
    public String initials(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String p = pinyin(c);
            sb.append(p != null ? p.charAt(0) : c);
        }
        return sb.toString();
    }
}
