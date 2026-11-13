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
    private static final Stat PAGE = new Stat("page");
    private static final Stat SEARCH = new Stat("search");
    private static final Stat EXACT = new Stat("exact.page");
    private static final Stat CASC = new Stat("casc.delta");
    private static long lastFlush = System.nanoTime();

    private Diagnostics() {
    }

    public static void open(long nanos) {
        record(OPEN, nanos);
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
        if (OPEN.n + PAGE.n + SEARCH.n + EXACT.n + CASC.n == 0) {
            return;
        }
        LOG.info("[diag] {} {} {} {} {} candidates={}", OPEN.drain(), PAGE.drain(), SEARCH.drain(), EXACT.drain(),
                CASC.drain(), candidates);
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
