package org.overengineer.fastcraftbook.update;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A version in the Semantic Versioning order, with pre-release: {@code 0.2.12-beta.1 > 0.2.11-beta.1},
 * {@code 0.2.10 > 0.2.9}, {@code 0.3.0 > 0.3.0-beta.2}. The core has one to four numeric parts (missing
 * ones count as 0); the pre-release identifiers are compared one by one, numbers numerically and below
 * text, text by character code, a shorter list of equal identifiers first. Build metadata ({@code +...})
 * is ignored. No Minecraft classes (headless tests).
 */
public final class SemVer implements Comparable<SemVer> {
    private static final Pattern FORMAT = Pattern.compile(
            "(\\d{1,9}(?:\\.\\d{1,9}){0,3})(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+[0-9A-Za-z.-]+)?");

    private final String text;
    private final int[] core;
    private final String[] pre;

    private SemVer(String text, int[] core, String[] pre) {
        this.text = text;
        this.core = core;
        this.pre = pre;
    }

    /** The version, or null if the text is not one (a malformed tag, a placeholder). */
    public static @Nullable SemVer parse(@Nullable String text) {
        if (text == null) {
            return null;
        }
        Matcher m = FORMAT.matcher(text.trim());
        if (!m.matches()) {
            return null;
        }
        String[] parts = m.group(1).split("\\.");
        int[] core = new int[4];
        for (int i = 0; i < parts.length; i++) {
            core[i] = Integer.parseInt(parts[i]);
        }
        String[] pre = m.group(2) == null ? new String[0] : m.group(2).split("\\.");
        return new SemVer(text.trim(), core, pre);
    }

    /** True with a pre-release suffix ({@code -beta.1}, {@code -alpha}, {@code -rc.2}). */
    public boolean isPreRelease() {
        return pre.length > 0;
    }

    @Override
    public int compareTo(SemVer o) {
        for (int i = 0; i < core.length; i++) {
            int c = Integer.compare(core[i], o.core[i]);
            if (c != 0) {
                return c;
            }
        }
        if (pre.length == 0 || o.pre.length == 0) {
            // a full release is above every pre-release of the same core
            return pre.length == o.pre.length ? 0 : pre.length == 0 ? 1 : -1;
        }
        for (int i = 0; i < Math.min(pre.length, o.pre.length); i++) {
            int c = comparePre(pre[i], o.pre[i]);
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(pre.length, o.pre.length);
    }

    private static int comparePre(String a, String b) {
        boolean na = a.chars().allMatch(Character::isDigit);
        boolean nb = b.chars().allMatch(Character::isDigit);
        if (na && nb) {
            // up to 9 digits would fit an int, but identifiers have no length limit: compare as numbers by length first
            String x = a.replaceFirst("^0+(?=.)", "");
            String y = b.replaceFirst("^0+(?=.)", "");
            return x.length() != y.length() ? Integer.compare(x.length(), y.length()) : x.compareTo(y);
        }
        if (na != nb) {
            return na ? -1 : 1; // numeric identifiers sort below text
        }
        return a.compareTo(b);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SemVer v && compareTo(v) == 0;
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(core) * 31 + Arrays.hashCode(pre);
    }

    @Override
    public String toString() {
        return text;
    }
}
