package org.overengineer.fastcraftbook;

import org.overengineer.fastcraftbook.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.MessageFormatter;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Logging policy (plan section 10).
 *
 * <ul>
 *   <li>The normal log ({@code latest.log}) gets one line per index build or cache load, plus
 *       warnings about real problems. Nothing else.</li>
 *   <li>Config option {@code logLevel}: DEBUG adds aggregated lines (timings, viewer choice,
 *       station resolution, transfer and crafting aborts, storage adapters, config changes),
 *       TRACE adds lines per category, screen or transfer, throttled. Both go only into
 *       {@code logs/fastcraftbook-debug.log} ({@link DebugLog}), never into the normal log.
 *       {@code -Dfastcraftbook.diag=true} forces at least DEBUG from the start.</li>
 *   <li>Never log per recipe, on no level. Performance numbers are aggregated into single lines.</li>
 *   <li>Cost at NORMAL: one volatile read per event; callers build the text only after
 *       {@link #debug()} or {@link #trace()} said yes.</li>
 * </ul>
 */
public final class Diagnostics {
    public static final Logger LOG = LoggerFactory.getLogger("FastCraftBook");
    /** {@code -Dfastcraftbook.diag=true}: at least DEBUG, before and regardless of the config. */
    public static final boolean PROPERTY = Boolean.getBoolean("fastcraftbook.diag");

    public static final int NORMAL = 0;
    public static final int DEBUG = 1;
    public static final int TRACE = 2;

    private static volatile int configLevel = NORMAL;
    private static volatile boolean ignoreProperty;
    private static volatile int level = PROPERTY ? DEBUG : NORMAL;

    private static final int MAX_WARNINGS = 20;
    private static final ArrayDeque<String> WARNINGS = new ArrayDeque<>();
    private static final AtomicLong DEBUG_LINES = new AtomicLong();
    private static final long THROTTLE_NANOS = 10_000_000_000L;
    private static final Map<String, long[]> THROTTLE = new HashMap<>();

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

    // ---- level

    /** True at DEBUG or TRACE: aggregated debug lines and timings are collected. */
    public static boolean debug() {
        return level >= DEBUG;
    }

    /** True at TRACE: lines per category, screen or transfer (throttled). */
    public static boolean trace() {
        return level >= TRACE;
    }

    /** The effective level: the config's, raised to DEBUG by the system property. */
    public static int level() {
        return level;
    }

    public static String levelName(int level) {
        return level >= TRACE ? "TRACE" : level >= DEBUG ? "DEBUG" : "NORMAL";
    }

    /** The config's {@code logLevel} (0 NORMAL, 1 DEBUG, 2 TRACE); any thread, takes effect at once. */
    public static void setConfigLevel(int value) {
        configLevel = value;
        update();
    }

    /** In-game test: let the config alone decide, as without {@code -Dfastcraftbook.diag=true}. */
    public static void debugIgnoreProperty(boolean ignore) {
        ignoreProperty = ignore;
        update();
    }

    private static synchronized void update() {
        int before = level;
        int now = Math.max(configLevel, PROPERTY && !ignoreProperty ? DEBUG : NORMAL);
        if (now == before) {
            return;
        }
        if (now > NORMAL) {
            level = now;
            debugLine("DEBUG", "log level " + levelName(now) + (now > configLevel ? " (forced by -Dfastcraftbook.diag=true)" : ""));
        } else {
            debugLine("DEBUG", "log level NORMAL, debug log closed");
            level = now;
            DebugLog.close();
        }
    }

    // ---- lines

    /** A DEBUG line into the debug log; call it only after {@link #debug()} returned true. */
    public static void debug(String format, Object... args) {
        if (level >= DEBUG) {
            debugLine("DEBUG", format(format, args));
        }
    }

    /** A TRACE line into the debug log; call it only after {@link #trace()} returned true. */
    public static void trace(String format, Object... args) {
        if (level >= TRACE) {
            debugLine("TRACE", format(format, args));
        }
    }

    /**
     * A TRACE line that repeats at most once per 10 seconds per {@code key}; the next one that
     * gets through says how many were left out.
     */
    public static void traceThrottled(String key, String format, Object... args) {
        if (level < TRACE) {
            return;
        }
        long now = System.nanoTime();
        int skipped;
        synchronized (THROTTLE) {
            long[] e = THROTTLE.get(key);
            if (e != null && now - e[0] < THROTTLE_NANOS) {
                e[1]++;
                return;
            }
            skipped = e == null ? 0 : (int) e[1];
            THROTTLE.put(key, new long[]{now, 0});
        }
        debugLine("TRACE", format(format, args) + (skipped > 0 ? " (+" + skipped + " similar left out)" : ""));
    }

    /** An info line into the normal log (index built or loaded); also into the debug log when it is on. */
    public static void info(String format, Object... args) {
        LOG.info(format, args);
        if (level >= DEBUG) {
            debugLine("INFO", format(format, args));
        }
    }

    /** A warning into the normal log; also kept for the diagnostics report and the debug log. */
    public static void warn(String format, Object... args) {
        LOG.warn(format, args);
        remember("WARN", format, args);
    }

    /** An error into the normal log; also kept for the diagnostics report and the debug log. */
    public static void error(String message, Throwable t) {
        LOG.error(message, t);
        remember("ERROR", message, new Object[]{t});
    }

    private static void remember(String kind, String format, Object[] args) {
        FormattingTuple ft = MessageFormatter.arrayFormat(format, args);
        String text = scrub(ft.getMessage() + (ft.getThrowable() != null ? " (" + ft.getThrowable() + ")" : ""));
        synchronized (WARNINGS) {
            if (WARNINGS.size() == MAX_WARNINGS) {
                WARNINGS.removeFirst();
            }
            WARNINGS.addLast(DebugLog.time() + " " + kind + " " + text);
        }
        if (level >= DEBUG) {
            debugLine(kind, ft.getThrowable() == null ? ft.getMessage() : ft.getMessage() + "\n" + DebugLog.stackTrace(ft.getThrowable()));
        }
    }

    /**
     * A path as it goes into a log line: relative to the game directory with forward slashes, else
     * the file name only. The diagnostics report is pasted into public bug reports, and an absolute
     * path carries the user name of the account.
     */
    public static String path(Path p) {
        Path abs = p.toAbsolutePath().normalize();
        if (Platform.installed()) {
            Path game = Platform.get().gameDir().toAbsolutePath().normalize();
            if (abs.startsWith(game)) {
                return game.relativize(abs).toString().replace(File.separatorChar, '/');
            }
        }
        Path name = abs.getFileName();
        return name == null ? "" : name.toString();
    }

    /**
     * What an exception message may still carry: absolute paths of the game directory and the home
     * directory are replaced, so the report holds no user name.
     */
    static String scrub(String text) {
        for (String[] r : new String[][]{{Platform.installed() ? Platform.get().gameDir().toAbsolutePath().normalize().toString() : null, "<game dir>"},
                {System.getProperty("user.home"), "<home>"}}) {
            if (r[0] != null && !r[0].isEmpty()) {
                text = text.replace(r[0], r[1]);
                text = text.replace(r[0].replace(File.separatorChar, '/'), r[1]);
            }
        }
        return text;
    }

    /** The last warnings and errors of this session, oldest first (at most 20). */
    public static List<String> recentWarnings() {
        synchronized (WARNINGS) {
            return new ArrayList<>(WARNINGS);
        }
    }

    /** Lines written to the debug log in this session (in-game test). */
    public static long debugLines() {
        return DEBUG_LINES.get();
    }

    private static void debugLine(String kind, String text) {
        DEBUG_LINES.incrementAndGet();
        DebugLog.write(kind, text);
    }

    private static String format(String format, Object[] args) {
        FormattingTuple ft = MessageFormatter.arrayFormat(format, args);
        return ft.getThrowable() == null ? ft.getMessage() : ft.getMessage() + "\n" + DebugLog.stackTrace(ft.getThrowable());
    }

    // ---- timings

    /**
     * @param ownNanos  time spent in the book's own code until its first complete frame
     * @param listNanos part of it spent resolving the station and building the list
     * @param wallNanos wall clock from "screen open, index ready" to that frame; includes the host
     *                  screen, JEI's overlay and every other mod rendering in between
     */
    public static void open(long ownNanos, long listNanos, long wallNanos) {
        if (level == NORMAL) {
            return;
        }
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
        if (level == NORMAL) {
            return;
        }
        stat.add(nanos);
    }

    /** Called once per client tick; writes one aggregated line at most every 30 s. */
    public static void tick(int candidates) {
        if (level == NORMAL) {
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
        debugLine("DEBUG", "timings " + drain() + " candidates=" + candidates);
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
