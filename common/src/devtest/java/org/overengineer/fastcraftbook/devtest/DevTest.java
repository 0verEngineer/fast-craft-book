package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;


/**
 * Automated in-game test driver. Active only with {@code -Dfastcraftbook.devtest=<scenario>}
 * (gradle task {@code runTestClient}). Creates/opens a flat test world, runs the scenario,
 * writes {@code run-test/fcb-devtest.log} and quits the client. Loader-neutral: the loader's test
 * glue forwards its events to the {@code on*} hooks.
 */
public final class DevTest {
    static final String SCENARIO = System.getProperty("fastcraftbook.devtest");
    static final String WORLD = "fcb-test";
    private static boolean worldRequested;
    private static Scenario scenario;

    private DevTest() {
    }

    /** After a screen was initialised. */
    public static void onScreenInit(Screen screen) {
        if (SCENARIO != null && !worldRequested) {
            // until the world is requested: which screens came up (a start that hangs shows where)
            org.overengineer.fastcraftbook.Diagnostics.LOG.info("[devtest] screen {}", screen.getClass().getName());
        }
        if (SCENARIO != null && !optionsSet) {
            optionsSet = true;
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> testOptions(mc));
        }
        if (SCENARIO != null && !worldRequested && screen.getClass().getSimpleName().equals("LoadingErrorScreen")) {
            // NeoForge 21.9+ lists loading warnings on this screen and waits for "Proceed" (REI 21.11 gets one
            // for its @OnlyIn annotations). Real loading errors stop the run earlier (watchdog in build.gradle).
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> mc.setScreen(new TitleScreen()));
            return;
        }
        if (SCENARIO != null && screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            // the very first start of a fresh run directory: skip the onboarding, go to the title screen
            Minecraft mc = Minecraft.getInstance();
            mc.options.onboardAccessibility = false;
            mc.options.save();
            mc.execute(() -> mc.setScreen(new TitleScreen()));
            return;
        }
        if (SCENARIO == null || worldRequested || !(screen instanceof TitleScreen)) {
            return;
        }
        worldRequested = true;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> openOrCreateWorld(mc));
    }

    private static boolean optionsSet;

    /**
     * Test client options, set on every run (the run directory is kept): no sound, and a GUI scale
     * below auto (3 in the 1280x760 window), so more of the book is on screen and in screenshots.
     * The inactivity frame limit only applies when minimized: the test window never gets input, so
     * the default (AFK) throttles it and steps that wait a tick for a rendered frame see none.
     */
    static final int GUI_SCALE = 2;

    /** Like the video settings: the screen that is open is laid out again. */
    static void setGuiScale(Minecraft mc, int scale) {
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    private static void testOptions(Minecraft mc) {
        mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
        if (mc.options.guiScale().get() != GUI_SCALE) {
            mc.options.guiScale().set(GUI_SCALE);
            mc.resizeDisplay();
        }
        mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
        mc.options.save();
    }

    private static void openOrCreateWorld(Minecraft mc) {
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
        } else {
            GameRules rules = new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures());
            rules.set(GameRules.ADVANCE_TIME, false, null);
            rules.set(GameRules.SPAWN_MOBS, false, null);
            rules.set(GameRules.SEND_COMMAND_FEEDBACK, false, null); // barrier commands, see onServer
            LevelSettings settings = new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules,
                    WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1L, false, false),
                    access -> access.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value()
                            .createWorldDimensions(),
                    new TitleScreen());
        }
    }

    static long frames;
    // GPU-synced time of the book's own render listener (normal priority) per frame
    static long bookNanos;
    static long bookFrames;
    private static long bookStart;
    static boolean measureBook;

    /** Right before the book's render hook. */
    public static void beforeBook() {
        if (SCENARIO != null) {
            pinHover(Minecraft.getInstance());
        }
        if (measureBook) {
            org.lwjgl.opengl.GL11.glFinish();
            bookStart = System.nanoTime();
        }
    }

    /** Right after the book's render hook. */
    public static void afterBook(GuiGraphics g) {
        if (measureBook) {
            // since 1.21.6 the book only records what to draw; vanilla draws it later in the frame
            bookNanos += System.nanoTime() - bookStart;
            bookFrames++;
        }
    }

    /** After every rendered frame. */
    public static void onFrame() {
        frames++;
    }

    /** End of every client tick. */
    public static void onTick() {
        if (SCENARIO == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (scenario == null && mc.player != null && mc.level != null) {
            scenario = Scenarios.create(SCENARIO);
        }
        if (scenario != null) {
            pinHover(mc);
            scenario.tick(mc);
            flushServerTasks(mc);
        }
    }

    // ---- helpers used by scenarios ----

    /**
     * Closes the open container on the client and on the server. The server side goes through
     * {@link #onServer}, so it runs after the client's close packet has arrived.
     */
    static void closeContainer(Minecraft mc) {
        mc.player.closeContainer();
        onServer(mc, p -> p.closeContainer());
    }

    static void cmd(Minecraft mc, String command) {
        MinecraftServer server = mc.getSingleplayerServer();
        onServer(mc, p -> server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), command));
    }

    /** Places a block next to the player on the server and opens its menu. */
    static void openBlock(Minecraft mc, net.minecraft.world.level.block.Block block, int dx) {
        onServer(mc, p -> {
            net.minecraft.server.level.ServerLevel level = p.level();
            net.minecraft.core.BlockPos pos = p.blockPosition().offset(dx, 0, 2);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            net.minecraft.world.MenuProvider provider = level.getBlockState(pos).getMenuProvider(level, pos);
            if (provider == null && level.getBlockEntity(pos) instanceof net.minecraft.world.MenuProvider mp) {
                provider = mp;
            }
            if (provider != null) {
                p.openMenu(provider);
            }
        });
    }

    private static int syncCount;
    private static final java.util.List<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> serverTasks =
            new java.util.ArrayList<>();
    private static java.util.concurrent.CompletableFuture<Void> serverChain =
            java.util.concurrent.CompletableFuture.completedFuture(null);

    /**
     * Runs a task on the integrated server after the server has handled every packet the client sent
     * before, in call order. A plain {@code server.execute} can overtake a packet still on its way:
     * a close sent just before then closed the menu the task had opened (the furnace transfer went
     * nowhere, seen with REI, whose transfer runs on the server), or the task changed the inventory
     * while the server still had the closed menu open, and the updates went out for that menu, which
     * the client drops; the server then took them as known and never sent them again (the inventory
     * stayed stale until the next menu opened, seen on 1.21.11 and 26.x). The barrier is a command
     * packet that tags the player: the network thread takes the packets in order, so once the tag is
     * there, everything sent before it has arrived. Here (1.21.11 and later) the server handles packets
     * from its own queue (PacketProcessor) at the start of each tick, apart from the tasks of
     * {@code execute} (the command runs there), so the tasks also wait for the next tick: its start
     * handles the packets that were queued before the tag. The tasks of one
     * client tick share one barrier, sent at the end of the tick ({@link #flushServerTasks}). Command
     * feedback is off in the test world.
     */
    static void onServer(Minecraft mc, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> task) {
        if (mc.getSingleplayerServer() == null) {
            throw new IllegalStateException("no integrated server");
        }
        serverTasks.add(task);
    }

    /** End of the client tick: the server tasks of this tick go out behind one barrier. */
    private static void flushServerTasks(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (serverTasks.isEmpty() || server == null || mc.player == null) {
            return;
        }
        java.util.List<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> tasks = java.util.List.copyOf(serverTasks);
        serverTasks.clear();
        String tag = "fcb_sync_" + ++syncCount;
        mc.player.connection.sendCommand("tag @s add " + tag);
        serverChain = serverChain.thenCompose(v -> {
            java.util.concurrent.CompletableFuture<Void> done = new java.util.concurrent.CompletableFuture<>();
            whenTagged(server, tag, BARRIER_TRIES, tasks, done);
            return done;
        });
    }

    /** The barrier waits up to 30 s (1500 tries, 20 ms apart): a loaded machine needs far more than the 2 s it had before. */
    private static final int BARRIER_TRIES = 1500;

    private static void whenTagged(MinecraftServer server, String tag, int tries,
                                   java.util.List<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> tasks,
                                   java.util.concurrent.CompletableFuture<Void> done) {
        server.execute(() -> {
            net.minecraft.server.level.ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
            if (!p.getTags().contains(tag) && tries > 0) {
                java.util.concurrent.CompletableFuture.delayedExecutor(20, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .execute(() -> whenTagged(server, tag, tries - 1, tasks, done));
                return;
            }
            if (!p.removeTag(tag)) {
                Diagnostics.LOG.warn("[devtest] server barrier {} did not arrive, running the tasks anyway", tag);
                // the race onServer prevents is back: say so in the report, not only in the log
                Scenario current = scenario;
                if (current != null) {
                    current.failAsync("the server did not handle the client's packets within 30 s (barrier " + tag
                            + "), its steps ran without the guarantee");
                }
            }
            afterTick(server, server.getTickCount(), () -> runAll(p, tasks, done));
        });
    }

    private static void runAll(net.minecraft.server.level.ServerPlayer p,
                               java.util.List<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> tasks,
                               java.util.concurrent.CompletableFuture<Void> done) {
        try {
            for (var task : tasks) {
                try {
                    task.accept(p);
                } catch (RuntimeException | LinkageError e) {
                    Diagnostics.LOG.error("[devtest] server task failed", e);
                    Scenario current = scenario;
                    if (current != null) {
                        current.failAsync("a server step threw " + e);
                    }
                }
            }
        } finally {
            done.complete(null);
        }
    }

    /** Runs a task on the server once a tick after the given one has started (and handled its packets). */
    private static void afterTick(MinecraftServer server, int tick, Runnable task) {
        server.execute(() -> {
            if (server.getTickCount() <= tick) {
                java.util.concurrent.CompletableFuture.delayedExecutor(5, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .execute(() -> afterTick(server, tick, task));
                return;
            }
            task.run();
        });
    }
    // the GUI position the scenario hovers; kept until the next hover, see pinHover
    private static double[] hoverPos;
    static int hoverRestored;

    /**
     * Puts the game's idea of the mouse at a GUI position (the real cursor is not moved). The
     * position stays pinned until the next call: a real mouse moving over the test window (it sits on
     * a secondary monitor, other test clients next to it) sends cursor events that overwrite it, which
     * made the hover checks flaky (seen on 26.2).
     */
    static void hover(Minecraft mc, double guiX, double guiY) {
        hoverPos = new double[]{guiX, guiY};
        int before = hoverRestored;
        pinHover(mc);
        hoverRestored = before;
    }

    /** Puts the mouse back to the pinned hover position; every tick and before the book renders. */
    private static void pinHover(Minecraft mc) {
        if (hoverPos == null) {
            return;
        }
        var w = mc.getWindow();
        try {
            for (String name : new String[]{"xpos", "ypos"}) {
                java.lang.reflect.Field f = net.minecraft.client.MouseHandler.class.getDeclaredField(name);
                f.setAccessible(true);
                double v = name.equals("xpos") ? hoverPos[0] * w.getScreenWidth() / w.getGuiScaledWidth()
                        : hoverPos[1] * w.getScreenHeight() / w.getGuiScaledHeight();
                if (f.getDouble(mc.mouseHandler) != v) {
                    f.setDouble(mc.mouseHandler, v);
                    hoverRestored++;
                }
            }
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** True if the active index was read from JEI (JEI-only checks). */
    static boolean jeiSource() {
        return BookRuntime.viewer() != null && BookRuntime.viewer().id().equals("jei");
    }

    /**
     * The left mouse button. Not a literal 0: from 26.3 on (SDL3) the buttons are numbered from 1
     * (left 1, middle 2, right 3), and a 0 there is no button at all.
     */
    static final int LEFT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;

    static void click(Minecraft mc, int x, int y, int button) {
        DevHooks.get().click(mc.screen, x, y, button);
    }

    /** casc.full / casc.delta on a fresh state with the current player inventory. */
    static void measureCascade(Scenario s, Minecraft mc) {
        RecipeIndex idx = BookRuntime.index();
        if (idx == null || mc.player == null) {
            s.check(false, "cascade timing: no index");
            return;
        }
        var inv = mc.player.getInventory();
        int[] ids = new int[inv.getNonEquipmentItems().size()];
        int[] am = new int[ids.length];
        int n = 0;
        for (var stack : inv.getNonEquipmentItems()) {
            if (!stack.isEmpty()) {
                ids[n] = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(stack.getItem());
                am[n++] = stack.getCount();
            }
        }
        long full = Long.MAX_VALUE;
        long delta = Long.MAX_VALUE;
        for (int round = 0; round < 10; round++) {
            CraftabilityState st = new CraftabilityState(idx);
            long t0 = System.nanoTime();
            st.update(ids, am, n);
            long t1 = System.nanoTime();
            st.update(ids, am, n - 1); // one item type gone
            long t2 = System.nanoTime();
            full = Math.min(full, t1 - t0);
            delta = Math.min(delta, t2 - t1);
        }
        s.log("V3 casc.full=" + Diagnostics.ms(full) + "ms casc.delta=" + Diagnostics.ms(delta) + "ms (types=" + n + ")");
        s.check(full < 50_000_000L, "casc.full < 50ms");
        s.check(delta < 5_000_000L, "casc.delta < 5ms");
    }

    static void logCandidates(Scenario s, String label) {
        CraftabilityState st = BookRuntime.state();
        ExactMatcher m = BookRuntime.matcher();
        RecipeIndex idx = BookRuntime.index();
        if (st == null || m == null || idx == null) {
            s.check(false, label + ": no state");
            return;
        }
        int exact = 0;
        long t0 = System.nanoTime();
        for (int r = 0; r < idx.recipeCount; r++) {
            if (st.isCandidate(r) && m.canCraft(r)) {
                exact++;
            }
        }
        long t = System.nanoTime() - t0;
        s.log(label + ": present=" + st.presentSize() + " candidates=" + st.candidateCount() + " exact=" + exact
                + " (exact over all candidates " + Diagnostics.ms(t) + "ms)");
    }
}
