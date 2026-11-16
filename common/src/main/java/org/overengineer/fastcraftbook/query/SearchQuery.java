package org.overengineer.fastcraftbook.query;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A parsed search query, with the syntax of JEI, EMI and REI.
 *
 * <ul>
 *   <li>Terms are separated by whitespace and must all match.</li>
 *   <li>{@code |} separates alternatives: {@code iron sword|gold} is (iron AND sword) OR gold.</li>
 *   <li>{@code -term} excludes, {@code "two words"} is one term (also after a prefix:
 *       {@code @"applied energistics"}).</li>
 *   <li>A prefix character picks the field a term is matched against ({@link Field}); which
 *       character means which field depends on the viewer ({@link Syntax}). A prefix whose field is
 *       {@link Mode#DISABLED} is not a prefix: the term is a plain word then.</li>
 * </ul>
 * The text is normalized (lowercase, whitespace collapsed) before parsing.
 */
public final class SearchQuery {
    /** What a prefixed term is matched against. Everything but {@link #MOD} depends only on the result item. */
    public enum Field {
        MOD, TAG, TOOLTIP, ID, TAB
    }

    /** Per field, like JEI's search modes. */
    public enum Mode {
        /** A word without prefix is matched against this field too. */
        ENABLED,
        /** Only terms with the prefix are matched against it. */
        REQUIRE_PREFIX,
        /** The prefix is not recognized. */
        DISABLED
    }

    /** Prefix characters per field. */
    public record Syntax(char mod, char tag, char tooltip, char id, char tab) {
        /** JEI and EMI. */
        public static final Syntax JEI = new Syntax('@', '#', '$', '&', '%');
        /** REI swaps tag and tooltip. */
        public static final Syntax REI = new Syntax('@', '$', '#', '&', '%');

        public char prefix(Field f) {
            return switch (f) {
                case MOD -> mod;
                case TAG -> tag;
                case TOOLTIP -> tooltip;
                case ID -> id;
                case TAB -> tab;
            };
        }

        Field field(char c) {
            for (Field f : Field.values()) {
                if (prefix(f) == c) {
                    return f;
                }
            }
            return null;
        }
    }

    /**
     * One term. {@code field == null} is a word without prefix; {@code text} is never empty (empty
     * terms such as a bare {@code #} or {@code -} are dropped, they match everything).
     */
    public record Term(boolean negated, Field field, String text) {
    }

    /** OR of the alternatives; each alternative is an AND of its terms. Empty = matches everything. */
    public final List<Term[]> alternatives;
    /** True if a longer query can only match fewer recipes (no exclusion, at most one alternative). */
    public final boolean monotone;
    public final String normalized;

    private SearchQuery(List<Term[]> alternatives, String normalized) {
        this.alternatives = alternatives;
        this.normalized = normalized;
        boolean mono = alternatives.size() <= 1;
        for (Term[] alt : alternatives) {
            for (Term t : alt) {
                mono &= !t.negated();
            }
        }
        this.monotone = mono;
    }

    public boolean isEmpty() {
        return alternatives.isEmpty();
    }

    /** True if some term needs this field (as prefix, or as an unprefixed word with the field ENABLED). */
    public boolean uses(Field field, Mode[] modes) {
        for (Term[] alt : alternatives) {
            for (Term t : alt) {
                if (t.field() == field || (t.field() == null && modes[field.ordinal()] == Mode.ENABLED)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static String normalize(String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /**
     * @param modes per {@link Field} ordinal; a DISABLED field's prefix is part of the word
     */
    public static SearchQuery parse(String raw, Syntax syntax, Mode[] modes) {
        String s = normalize(raw);
        List<Term[]> alternatives = new ArrayList<>();
        List<Term> terms = new ArrayList<>();
        int i = 0;
        int n = s.length();
        while (i <= n) {
            if (i == n || s.charAt(i) == '|') {
                if (!terms.isEmpty()) {
                    alternatives.add(terms.toArray(new Term[0]));
                    terms.clear();
                }
                i++;
                continue;
            }
            char c = s.charAt(i);
            if (c == ' ') {
                i++;
                continue;
            }
            boolean negated = false;
            if (c == '-') {
                negated = true;
                i++;
            }
            Field field = null;
            if (i < n) {
                Field f = syntax.field(s.charAt(i));
                if (f != null && modes[f.ordinal()] != Mode.DISABLED) {
                    field = f;
                    i++;
                }
            }
            String text;
            if (i < n && s.charAt(i) == '"') {
                int end = s.indexOf('"', i + 1);
                int stop = s.indexOf('|', i + 1);
                if (end < 0 || (stop >= 0 && stop < end)) {
                    end = stop >= 0 ? stop : n; // unclosed: to the end of the alternative
                    text = s.substring(i + 1, end);
                    i = end;
                } else {
                    text = s.substring(i + 1, end);
                    i = end + 1;
                }
                text = text.trim();
            } else {
                int start = i;
                while (i < n && s.charAt(i) != ' ' && s.charAt(i) != '|') {
                    i++;
                }
                text = s.substring(start, i);
            }
            if (!text.isEmpty()) {
                terms.add(new Term(negated, field, text));
            }
        }
        return new SearchQuery(alternatives, s);
    }
}
