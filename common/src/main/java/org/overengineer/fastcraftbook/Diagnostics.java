package org.overengineer.fastcraftbook;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logging policy (plan section 10).
 *
 * <ul>
 *   <li>Normal operation writes exactly one line per index build.</li>
 *   <li>Everything else is gated behind {@code -Dfastcraftbook.diag=true} and off by default.</li>
 *   <li>Never log per recipe. Performance numbers are aggregated into single lines.</li>
 * </ul>
 */
public final class Diagnostics {
    public static final Logger LOG = LoggerFactory.getLogger("FastCraftBook");
    public static final boolean ENABLED = Boolean.getBoolean("fastcraftbook.diag");

    private static final Stat OPEN = new Stat("open");
    private static final Stat OPEN_LIST = new Stat("open.list");
    private static final Stat OPEN_WALL = new Stat("open.wall");
    private static final Stat OPEN_WAIT = new Stat("open.wait");
    private static final Stat GRID = new Stat("grid");
    private static final Stat PAGE = new Stat("page");
    private static final Stat SEARCH = new Stat("search");
    private static final Stat EXACT = new Stat("exact.page");
    private static final Stat CASC = new Stat("casc.delta");
    private static long lastFlush = System.nanoTime();

    private Diagnostics() {
    }

    /**
     * @param ownNanos  time spent in the book's own code until its first complete frame
     * @param listNanos part of it spent resolving the station and building the list
     * @param wallNanos wall clock from "screen open, index ready" to that frame; includes the host
     *                  screen, JEI's overlay and every other mod rendering in between
     */
    public static void open(long ownNanos, long listNanos, long wallNanos) {
        record(OPEN, ownNanos);
        record(OPEN_LIST, listNanos);
        record(OPEN_WALL, wallNanos);
    }

    /** Screen was opened before the index was ready; time until it arrived. */
    public static void openWait(long nanos) {
        record(OPEN_WAIT, nanos);
    }

    /** Whole recipe grid draw of one frame (item rendering included). */
    public static void grid(long nanos) {
        record(GRID, nanos);
    }

    public static void page(long nanos) {
        record(PAGE, nanos);
    }

    public static void search(long nanos) {
        record(SEARCH, nanos);
    }

    public static void exactPage(long nanos) {
        record(EXACT, nanos);
    }

    public static void cascade(long nanos) {
        record(CASC, nanos);
    }

    private static void record(Stat stat, long nanos) {
        if (!ENABLED) {
            return;
        }
        stat.add(nanos);
    }

    /** Called once per client tick; writes one aggregated line at most every 30 s. */
    public static void tick(int candidates) {
        if (!ENABLED) {
            return;
        }
        long now = System.nanoTime();
        if (now - lastFlush < 30_000_000_000L) {
            return;
        }
        lastFlush = now;
        if (OPEN.n + OPEN_WAIT.n + PAGE.n + SEARCH.n + EXACT.n + GRID.n + CASC.n == 0) {
            return;
        }
        LOG.info("[diag] {} candidates={}", drain(), candidates);
    }

    /** All aggregated timings since the last line, and resets them. */
    public static String drain() {
        return String.join(" ", OPEN.drain(), OPEN_LIST.drain(), OPEN_WALL.drain(), OPEN_WAIT.drain(), PAGE.drain(), SEARCH.drain(),
                EXACT.drain(), GRID.drain(), CASC.drain());
    }

    /** Formats nanoseconds as milliseconds with three decimals. */
    public static String ms(long nanos) {
        return String.format(java.util.Locale.ROOT, "%.3f", nanos / 1e6);
    }

    private static final class Stat {
        final String name;
        int n;
        long sum;
        long max;

        Stat(String name) {
            this.name = name;
        }

        void add(long nanos) {
            n++;
            sum += nanos;
            max = Math.max(max, nanos);
        }

        String drain() {
            String s = n == 0 ? name + "=-" : name + "=" + ms(sum / n) + "/" + ms(max) + "ms(n=" + n + ")";
            n = 0;
            sum = 0;
            max = 0;
            return s;
        }
    }
}
