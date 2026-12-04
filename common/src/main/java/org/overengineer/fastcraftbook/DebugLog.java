package org.overengineer.fastcraftbook;

import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.platform.Platform;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * {@code logs/fastcraftbook-debug.log}: the DEBUG and TRACE lines of {@link Diagnostics}, kept out
 * of {@code latest.log}. Opened on the first line of a session (the previous session's file
 * becomes {@code fastcraftbook-debug.1.log}), closed when the level goes back to NORMAL and
 * appended to when it is raised again. Written by our own writer, independent of the loader's
 * log4j setup. Any thread; one line per event, never per recipe, so a flush per line is cheap.
 */
public final class DebugLog {
    public static final String FILE = "fastcraftbook-debug.log";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static @Nullable BufferedWriter out;
    private static boolean rotated;
    private static boolean failed;

    private DebugLog() {
    }

    /** Where the file is, or null outside the game (headless tests). */
    public static @Nullable Path path() {
        return Platform.installed() ? Platform.get().gameDir().resolve("logs").resolve(FILE) : null;
    }

    static String time() {
        return LocalTime.now().format(TIME);
    }

    static synchronized void write(String kind, String text) {
        BufferedWriter w = open();
        if (w == null) {
            return;
        }
        try {
            w.write("[" + time() + "] [" + Thread.currentThread().getName() + "/" + kind + "] " + text);
            w.newLine();
            w.flush();
        } catch (IOException e) {
            fail(e);
        }
    }

    static synchronized void close() {
        if (out != null) {
            try {
                out.close();
            } catch (IOException ignored) {
                // nothing left to do with it
            }
            out = null;
        }
    }

    private static @Nullable BufferedWriter open() {
        if (out != null || failed) {
            return out;
        }
        Path file = path();
        if (file == null) {
            return null;
        }
        try {
            Files.createDirectories(file.getParent());
            boolean first = !rotated;
            if (first) {
                rotated = true;
                if (Files.exists(file)) {
                    Files.move(file, file.resolveSibling("fastcraftbook-debug.1.log"), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            if (first) {
                Diagnostics.LOG.info("Debug log: {}", Diagnostics.path(file)); // once per session, says where to look
            }
        } catch (IOException e) {
            fail(e);
        }
        return out;
    }

    private static void fail(IOException e) {
        failed = true;
        java.io.Writer w = out;
        out = null;
        if (w != null) {
            try {
                w.close(); // the handle stays open otherwise
            } catch (IOException ignored) {
                // already failing
            }
        }
        Diagnostics.LOG.warn("Could not write the debug log, debug lines are dropped: {}", e.toString());
    }

    static String stackTrace(Throwable t) {
        StringWriter s = new StringWriter();
        t.printStackTrace(new PrintWriter(s));
        return s.toString().stripTrailing();
    }
}
