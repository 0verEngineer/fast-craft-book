package org.overengineer.fastcraftbook.index;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * How far an index build, a cache load or the background check after a load has come, for the book's percentage.
 * The index thread (and the hash workers) write, the render thread only reads {@link #percent}: one volatile
 * read, no locks, nothing per recipe but a counter bump per batch.
 *
 * <p>The value is monotone: it never goes back, also not when the build learns that there is no usable cache
 * file (the weights of the phases change then) or when a category continues on the client thread. It stays at
 * 99 % until {@link #finish}. Phases are weighted by recipes, not by categories, so that a few huge categories
 * (crafting, anvil) do not leave the number standing still. Headless.
 */
public final class BuildProgress {
    /** What the percentage is about: the text of the book depends on it. */
    public enum Kind {
        /** No usable cache file: reading everything from the viewer. */
        BUILD,
        /** A cache file is being used. */
        LOAD,
        /** The recipes of a cache load are read again in the background to compare them with the file. */
        VERIFY
    }

    /** Phase boundaries (fractions of the whole) of a build without a usable file. */
    public static final double[] BUILD_PHASES = {0.10, 0.50, 1.00};
    /** Boundaries of a cache load: names and key, file, hashes, extraction of what changed and assembly. */
    public static final double[] LOAD_PHASES = {0.15, 0.25, 0.75, 1.00};

    private static final int FULL = 1000;
    private static final int CAP = 999;

    private volatile Kind kind;
    private final AtomicInteger milli = new AtomicInteger();

    public BuildProgress(Kind kind) {
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    /** The build found (or did not find) a usable file: the text changes, the number does not go back. */
    public void kind(Kind kind) {
        this.kind = kind;
    }

    /** Whole percent, 0 to 100; 100 only after {@link #finish}. */
    public int percent() {
        return milli.get() / 10;
    }

    /** The build is at {@code fraction} (0..1) of the whole; lower values than before are ignored. */
    public void advance(double fraction) {
        int v = (int) Math.min(CAP, Math.max(0, Math.round(fraction * FULL)));
        milli.accumulateAndGet(v, Math::max);
    }

    /** Done: 100 %. */
    public void finish() {
        milli.set(FULL);
    }

    /** A stretch of the whole, from {@code from} to {@code to} (fractions), made of {@code total} recipes. */
    public Phase phase(double from, double to, long total) {
        return new Phase(from, to, total);
    }

    public final class Phase {
        private final double from;
        private final double to;
        private final long total;
        private final AtomicLong done = new AtomicLong();

        private Phase(double from, double to, long total) {
            this.from = from;
            this.to = to;
            this.total = total;
        }

        /** {@code n} more recipes are done. */
        public void add(long n) {
            long d = done.addAndGet(n);
            advance(from + (to - from) * (total <= 0 ? 1.0 : Math.min(1.0, (double) d / total)));
        }

        /** The phase is at {@code part} (0..1) of itself. */
        public void part(double part) {
            advance(from + (to - from) * Math.min(1.0, Math.max(0.0, part)));
        }
    }
}
