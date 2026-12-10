package org.overengineer.fastcraftbook.viewer;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Counters of one index build, for the "Index built" / "Index loaded from cache" line. */
public final class ExtractionStats {
    private static final int EXAMPLES = 3;

    /** Recipes read directly from vanilla recipe objects, from the viewer's layout, approximated. */
    public int path1, path3, path4;
    /** Path 1 recipes with a custom ingredient whose stacks carry components (asked for as item variants). */
    public int path1Components;
    /** Recipes that describe nothing usable. */
    public int skipped;
    /** Recipes whose data threw while being read: left out. */
    public int failed;
    /** Categories the viewer could not list (client thread, while taking the snapshot): left out. */
    public int failedCategories;
    public final List<String> failedExamples = new ArrayList<>();
    /** Categories taken from the disk cache, and their recipes. */
    public int reusedCategories;
    /** Categories read from the viewer in this build. */
    public final List<String> readCategories = new ArrayList<>();
    public long collectNanos, extractNanos, buildNanos;
    /** Time spent reading each category from the viewer on the index thread (diagnostics only). */
    public final java.util.Map<String, long[]> readTimes = new java.util.LinkedHashMap<>();
    /** Categories whose recipes were read on the client thread, and the time spent there. */
    public final List<String> clientThreadCategories = new ArrayList<>();
    public long clientThreadNanos;

    /** The {@code n} categories that took longest to read, as "uid recipes ms" (one line), or "-". */
    public String slowestReads(int n) {
        String s = readTimes.entrySet().stream()
                .sorted((x, y) -> Long.compare(y.getValue()[0], x.getValue()[0]))
                .limit(n)
                .map(e -> e.getKey() + " " + e.getValue()[1] + " recipes "
                        + String.format(java.util.Locale.ROOT, "%.1f", e.getValue()[0] / 1e6) + "ms")
                .collect(java.util.stream.Collectors.joining(", "));
        return s.isEmpty() ? "-" : s;
    }

    void fail(@Nullable String key, String uid, int position, Throwable t) {
        if (failed++ < EXAMPLES) {
            failedExamples.add((key != null ? key : uid + "#" + position) + " (" + t + ")");
        }
    }

    /** Client thread, while taking the snapshot: a category whose recipe list threw. */
    public void failCategory(String uid, Throwable t) {
        if (failedCategories++ < EXAMPLES) {
            failedExamples.add(uid + " (" + t + ")");
        }
    }

    /** The one warning line about recipes left out because they threw, or null if none did. */
    public @Nullable String failureLine() {
        if (failed == 0 && failedCategories == 0) {
            return null;
        }
        return failed + " recipe(s)" + (failedCategories > 0 ? " and " + failedCategories + " category list(s)" : "")
                + " could not be read from the recipe viewer and are missing from the book, e.g. " + failedExamples;
    }
}
