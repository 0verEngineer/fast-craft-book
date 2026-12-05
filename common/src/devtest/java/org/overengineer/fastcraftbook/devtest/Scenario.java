package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.overengineer.fastcraftbook.Diagnostics;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/** Tiny tick-driven step runner for in-game tests. */
final class Scenario {
    record Step(String name, int timeoutTicks, Predicate<Minecraft> action) {
    }

    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> report = new ArrayList<>();
    private int failures;
    private Step current;
    private Boolean lastShowAll;
    private int ticks;
    private int wait;
    private boolean finished;

    Scenario step(String name, int timeoutTicks, Predicate<Minecraft> action) {
        steps.add(new Step(name, timeoutTicks, action));
        return this;
    }

    /** Runs once and completes. */
    Scenario run(String name, java.util.function.Consumer<Minecraft> action) {
        return step(name, 1, mc -> {
            action.accept(mc);
            return true;
        });
    }

    Scenario sleep(int ticks) {
        return step("sleep " + ticks, ticks + 1, new Predicate<>() {
            int n;

            @Override
            public boolean test(Minecraft mc) {
                return ++n >= ticks;
            }
        });
    }

    /**
     * Waits until {@code condition} holds, at most {@code ticks}; running out of time is not a failure here (the check
     * after it says what was expected). For states that only arrive with real recipes, which the synthetic run lacks.
     */
    Scenario waitUpTo(String name, int ticks, Predicate<Minecraft> condition) {
        int[] n = {0};
        return step(name, ticks + 2, mc -> condition.test(mc) || ++n[0] >= ticks);
    }

    /**
     * Waits until the game rendered {@code frames} more frames, whatever the tick rate (a busy machine renders fewer
     * frames per tick): for checks that read what a frame drew after a hover or a switch.
     */
    Scenario waitFrames(int frames) {
        long[] start = {-1};
        return step("wait for " + frames + " frames", 400, mc -> {
            if (start[0] < 0) {
                start[0] = DevTest.frames;
            }
            return DevTest.frames - start[0] >= frames;
        });
    }

    private final java.util.Queue<String> asyncFailures = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** A failure found off the client thread (the server's steps): reported as FAIL on the next tick. */
    void failAsync(String what) {
        asyncFailures.add(what);
    }

    private void drainAsyncFailures() {
        for (String what; (what = asyncFailures.poll()) != null; ) {
            check(false, what);
        }
    }

    void log(String line) {
        report.add(line);
        Diagnostics.LOG.info("[devtest] {}", line);
    }

    /** Synthetic recipes are unknown to the server: checks that need a real craft are skipped. */
    static final boolean SYNTHETIC = Integer.getInteger("fastcraftbook.synthetic", 0) > 0;

    void checkReal(boolean ok, String what) {
        if (SYNTHETIC) {
            log("SKIP " + what + " (synthetic recipes are client-only)");
        } else {
            check(ok, what);
        }
    }

    /**
     * A check about what the book lists or sorts for one real item: 280,000 synthetic recipes with random results
     * put about 190 recipes under every item, so such a check only holds without them (the timing checks run both ways).
     */
    void checkCleanList(boolean ok, String what) {
        if (SYNTHETIC) {
            log("SKIP " + what + " (synthetic recipes crowd the list)");
        } else {
            check(ok, what);
        }
    }

    void check(boolean ok, String what) {
        if (!ok) {
            failures++;
        }
        log((ok ? "PASS " : "FAIL ") + what);
    }

    void screenshot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "fcb-" + name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {
        });
        log("screenshot fcb-" + name + ".png");
    }

    void tick(Minecraft mc) {
        if (finished) {
            return;
        }
        drainAsyncFailures();
        if (current == null) {
            current = steps.poll();
            ticks = 0;
            if (current == null) {
                finish(mc);
                return;
            }
        }
        ticks++;
        Boolean showAll = org.overengineer.fastcraftbook.FastCraftBookConfig.bool(
                org.overengineer.fastcraftbook.FastCraftBookConfig.SHOW_ALL_RECIPES_IN_SURVIVAL);
        // showAllRecipesInSurvival was seen true in the 2x2 checks now and then (Fabric, busy machine): log each change
        if (!showAll.equals(lastShowAll)) {
            log("  [cfg] showAll=" + showAll + " at step '" + current.name() + "'");
            lastShowAll = showAll;
        }
        watchMenus(mc);
        boolean done;
        try {
            done = current.action().test(mc);
        } catch (Throwable t) {
            Diagnostics.LOG.error("[devtest] step '{}' threw", current.name(), t);
            check(false, current.name() + " threw " + t);
            done = true;
        }
        if (done) {
            current = null;
        } else if (ticks >= current.timeoutTicks()) {
            check(false, current.name() + " timed out after " + ticks + " ticks");
            current = null;
        }
    }

    private int menusApart;

    /**
     * Logs once when the client and the server have had different menus open for two seconds (a close
     * or open that overtook another one; transfers and inventory updates then go nowhere).
     */
    private void watchMenus(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (mc.player == null || server == null || server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        var client = mc.player.containerMenu;
        var other = server.getPlayerList().getPlayers().get(0).containerMenu; // read across threads: diagnostics only
        if (client.containerId == other.containerId) {
            menusApart = 0;
        } else if (++menusApart == 40) {
            log("  [menu] client and server apart for 40 ticks: client " + client.getClass().getSimpleName() + "#"
                    + client.containerId + ", server " + other.getClass().getSimpleName() + "#" + other.containerId
                    + " at step '" + current.name() + "'");
        }
    }

    private void finish(Minecraft mc) {
        finished = true;
        drainAsyncFailures();
        log("diag: " + org.overengineer.fastcraftbook.Diagnostics.drain());
        log("hover restored after real mouse moves: " + DevTest.hoverRestored);
        log("RESULT " + (failures == 0 ? "OK" : failures + " FAILURE(S)"));
        try {
            Files.write(Path.of(mc.gameDirectory.getPath(), "fcb-devtest.log"), report, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Diagnostics.LOG.error("[devtest] could not write report", e);
        }
        mc.stop();
        endProcessAfterShutdown(Thread.currentThread());
    }

    /**
     * 26.2/26.3: stop() ends the loop and vanilla's Main closes the world and the game, but the JVM then stays alive on idle
     * non-daemon executor pools (the main thread is gone, DestroyJavaVM waits) until Gradle's timeout. This used to be
     * "fixed" by exitWorldAndClose() inside the tick, which only worked because it made the same tick render a frame with the
     * atlases already closed ("Invalid atlas id: minecraft:gui"): the crash handler's System.exit ended the game and left a
     * crash report after every run. Now the game shuts down the way vanilla does, and once the client thread is done a
     * daemon thread ends the process.
     */
    private static void endProcessAfterShutdown(Thread clientThread) {
        Thread t = new Thread(() -> {
            try {
                clientThread.join(60_000);
                Thread.sleep(2_000); // let Main's shutdown watchdog and the log writers finish
            } catch (InterruptedException e) {
                return;
            }
            System.exit(0);
        }, "fcb-devtest-exit");
        t.setDaemon(true);
        t.start();
    }
}
