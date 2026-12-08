package org.overengineer.fastcraftbook;

import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.index.CategoryHashes;
import org.overengineer.fastcraftbook.index.CategoryHashing;
import org.overengineer.fastcraftbook.index.ClientThreadSlices;
import org.overengineer.fastcraftbook.index.OutputHashes;
import org.overengineer.fastcraftbook.index.ProvisionalPhase;
import org.overengineer.fastcraftbook.index.ProvisionalPhase;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;
import org.overengineer.fastcraftbook.viewer.ExtractionLoop;
import org.overengineer.fastcraftbook.viewer.ExtractionStats;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
import org.overengineer.fastcraftbook.viewer.ItemNameHashes;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Owns the world-scoped book state: the published index (volatile, swapped atomically), the
 * craftability state derived from it and the recipe viewer it was read from.
 *
 * <p>Index builds run on a background thread. The client thread only ever picks up a finished
 * index (plan 11.4/11.5): it never waits and never sees a half-built index.
 */
public final class BookRuntime {
    /**
     * Index plus the variant table and the viewer it was built with, published as one unit. The
     * generation lets the client thread drop a result that was published just after a reset (the
     * builder's own check and its publish are not atomic).
     */
    private record Published(int generation, RecipeIndex index, ItemVariants variants, @Nullable RecipeViewer viewer,
                             boolean provisional) {
    }

    /**
     * Guards the generation counter against the publication of the early index: the early thread publishes only if
     * the generation is still its own, and a new generation (a build, a reset) is taken under the same lock, so a
     * stale early index can never overwrite a newer publication.
     */
    private static final Object PUBLISH_LOCK = new Object();
    /** The active index is the provisional one (client thread, written on adoption); see {@link #provisional()}. */
    private static volatile boolean provisionalActive;
    /** The early load was started since the last reset (client thread). */
    private static boolean earlyTried;
    /** Nanotime of the first tick in the world since the last reset, 0 before (client thread). */
    private static long joinNanos;
    /** Duration of the early load (key, file, provisional index) in ms, for the index line of the build that follows; -1: none. */
    private static volatile double earlyMillis = -1;

    private static volatile @Nullable Published published;
    private static ItemVariants variants = new ItemVariants();
    private static final AtomicInteger generation = new AtomicInteger();
    // what the current build was made with; a change needs a new index (client thread)
    /** The {@code Language} the build started with; vanilla swaps it when a resource reload ends. */
    private static net.minecraft.locale.@Nullable Language builtLanguage;
    private static boolean builtHidden;
    private static java.util.Set<String> builtMainThread = java.util.Set.of();
    private static @Nullable RecipeViewer builtViewer;
    /** Source viewer whose recipes are still coming in ({@link RecipeViewer#recipesComplete}). */
    private static @Nullable RecipeViewer waitingFor;
    // last source seen by tick, for the debug line on a change (client thread)
    private static @Nullable RecipeViewer lastSource;
    // viewer of the active index: its category and recipe handles belong to it
    private static @Nullable RecipeViewer viewer;
    /**
     * How far the running build, cache load or background check is (written by the index thread, read by the
     * render thread). Null when nothing runs. A build that is superseded leaves the newer one's progress alone.
     */
    private static final AtomicReference<@Nullable BuildProgress> progress = new AtomicReference<>();

    // client thread only
    private static @Nullable CraftabilityState state;
    private static @Nullable ExactMatcher matcher;
    private static final InventoryWatcher watcher = new InventoryWatcher();
    private static final List<Runnable> indexListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    private BookRuntime() {
    }

    /**
     * The viewer the active index was read from; the index' category and recipe handles are its
     * objects. Null while no index is active.
     */
    public static @Nullable RecipeViewer viewer() {
        return state == null ? null : viewer;
    }

    /**
     * Progress of the index build or cache load (kind BUILD or LOAD), or of the background check that follows a
     * cache load (kind VERIFY); null when none runs. Read it once per frame, it is a volatile read.
     */
    public static @Nullable BuildProgress progress() {
        return progress.get();
    }

    /**
     * The name of the recipe viewer the book is waiting for ("JEI"), while there is no index, no build or load runs and the
     * viewer is not (completely) ready; null otherwise. The book says so instead of "Building recipe index...".
     */
    public static @Nullable String waitingViewer() {
        if ((state != null && !provisionalActive) || progress.get() != null) {
            return null;
        }
        RecipeViewer w = waitingFor;
        if (w != null) {
            return w.displayName();
        }
        return Viewers.source() == null ? Viewers.expectedName() : null;
    }

    /**
     * True while the active index is the provisional one (client thread, render thread): read from the cache file
     * at the world join, before the viewer is ready. It has no recipe or category handles and may be out of date, so
     * the book only shows it; nothing that moves items (transfer, ghost recipe, instant craft, chains) and nothing that
     * asks the viewer (show recipe or usages) works on it. It ends when the first index built from the viewer is adopted.
     */
    public static boolean provisional() {
        return provisionalActive && state != null;
    }

    /** What the book says about the provisional index now (see {@link ProvisionalPhase}). */
    public static ProvisionalPhase provisionalPhase() {
        BuildProgress p = progress.get();
        return ProvisionalPhase.of(provisional(), p == null ? null : p.kind());
    }

    /** Client thread: the early load of the cache file, if there is one (see {@link #provisional()}). */
    private static void startEarly(Minecraft mc) {
        String viewerId = Viewers.expectedId();
        if (viewerId == null || !IndexCacheStore.hasFiles()) {
            return; // no file, nothing to show: the book says what it waits for
        }
        int gen = generation.get();
        RegistryAccess access = mc.level.registryAccess();
        String language = mc.options.languageCode;
        boolean hidden = FastCraftBookConfig.includeHiddenRecipes();
        BuildProgress prog = new BuildProgress(BuildProgress.Kind.LOAD);
        progress.set(prog);
        Thread thread = new Thread(() -> early(gen, viewerId, access, language, hidden, prog), "FastCraftBook-Index-Early");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    /**
     * Index thread: loads the cache file that the part of the key without recipes selects and publishes it as the
     * provisional index. The key covers everything the viewer does not have to say (game, mods, items, names, tags,
     * language, hidden recipes, viewer); what only the viewer knows (its categories and recipes) is checked afterwards
     * by the normal build, which replaces this index.
     */
    private static void early(int gen, String viewerId, RegistryAccess access, String language, boolean hidden, BuildProgress prog) {
        long t0 = System.nanoTime();
        try {
            ItemNameHashes items = new ItemNameHashes();
            prog.advance(0.3);
            String key = IndexCacheStore.key(viewerId, language, hidden, items);
            prog.advance(0.5);
            ItemVariants vars = new ItemVariants();
            IndexCacheStore.Loaded cached = generation.get() != gen ? null : IndexCacheStore.load(key, vars, access);
            if (cached == null) {
                if (Diagnostics.debug() && generation.get() == gen) {
                    Diagnostics.debug("no cache file for the provisional index (key without recipes {})", key.substring(0, 8));
                }
                return;
            }
            prog.advance(0.8);
            RecipeIndex index = cached.provisionalIndex();
            double millis = (System.nanoTime() - t0) / 1e6;
            synchronized (PUBLISH_LOCK) {
                if (generation.get() != gen || published != null) {
                    return; // a build or a reset came meanwhile: that one's index is the one to show
                }
                published = new Published(gen, index, vars, null, true);
            }
            earlyMillis = millis;
            if (Diagnostics.debug()) {
                Diagnostics.debug("provisional index from the cache file published: recipes={} categories={} in {}ms (file read={} "
                                + "parse={} remap={}), the viewer is not ready yet", index.recipeCount, index.categoryCount(),
                        Diagnostics.ms(System.nanoTime() - t0), Diagnostics.ms(cached.readNanos), Diagnostics.ms(cached.parseNanos),
                        Diagnostics.ms(cached.remapNanos));
            }
        } catch (Throwable t) {
            // an extra: a failure here only means no provisional index
            if (Diagnostics.debug()) {
                Diagnostics.debug("provisional index could not be built: " + t);
            }
        } finally {
            progress.compareAndSet(prog, null);
        }
    }

    /** Current index, or null while none is built yet. */
    public static @Nullable RecipeIndex index() {
        CraftabilityState s = state;
        return s == null ? null : s.index;
    }

    public static @Nullable CraftabilityState state() {
        return state;
    }

    public static @Nullable ExactMatcher matcher() {
        return matcher;
    }

    /** Variant table of the active index (client thread). */
    public static ItemVariants variants() {
        return variants;
    }

    private static int[] networkCounts = new int[0];
    private static int networkCountsVersion = -1;
    private static @Nullable CraftabilityState networkCountsState;

    /**
     * Amounts per item id that come from the open terminal's storage network (AE2, Refined
     * Storage, Mekanism QIO), or null if no network is counted. Same id space as the craftability state.
     */
    public static int @Nullable [] networkCounts() {
        CraftabilityState st = state;
        if (st == null || watcher.networkSize() == 0) {
            return null;
        }
        if (networkCountsVersion != watcher.networkVersion() || networkCountsState != st) {
            networkCountsVersion = watcher.networkVersion();
            networkCountsState = st;
            if (networkCounts.length != st.index.itemCount) {
                networkCounts = new int[st.index.itemCount];
            } else {
                java.util.Arrays.fill(networkCounts, 0);
            }
            int[] ids = watcher.networkIds();
            int[] amounts = watcher.networkAmounts();
            for (int i = 0; i < watcher.networkSize(); i++) {
                if (ids[i] >= 0 && ids[i] < networkCounts.length) {
                    networkCounts[ids[i]] += amounts[i];
                }
            }
        }
        return networkCounts;
    }

    /** Forgets the counts (and the state they were made for) of the previous index. */
    private static void dropNetworkCounts() {
        networkCountsState = null;
        networkCounts = new int[0];
        networkCountsVersion = -1;
    }

    /** Called (client thread) whenever a new index became active. */
    public static void addIndexListener(Runnable r) {
        indexListeners.add(r);
    }

    /** A viewer's runtime came up (client thread): build the index if it is the source now. */
    public static void onViewerAvailable(RecipeViewer v) {
        if (Viewers.source() != v) {
            return; // another viewer is the source
        }
        if (Diagnostics.debug()) {
            Diagnostics.debug("{} runtime available, starting index build", v.displayName());
        }
        scheduleRebuild();
    }

    /** A viewer's runtime went away (restart, leaving the world). */
    public static void onViewerUnavailable(RecipeViewer v) {
        if (waitingFor == v) {
            waitingFor = null;
        }
        if (builtViewer != v) {
            return;
        }
        if (Diagnostics.debug()) {
            Diagnostics.debug("{} runtime unavailable (restarting or leaving), index dropped", v.displayName());
        }
        builtViewer = null;
        reset();
        if (Viewers.source() != null) {
            scheduleRebuild(); // another viewer is still up
        }
    }

    /**
     * Client thread (settings button): drops the index and its disk cache and builds it again
     * from the viewer. Without a world the cache is only deleted; the next join builds.
     */
    public static void regenerate() {
        RecipeViewer source = Viewers.source();
        reset(); // also cancels a build that is still running
        builtViewer = null;
        waitingFor = null;
        IndexCacheStore.clear();
        Diagnostics.info("Recipe data regenerated on request{}", source == null ? " (cache deleted, built at the next join)" : "");
        if (source != null && Minecraft.getInstance().level != null) {
            scheduleRebuild();
        }
    }

    /** Drops all world-scoped state (disconnect). */
    public static void reset() {
        synchronized (PUBLISH_LOCK) {
            generation.incrementAndGet();
            published = null;
        }
        progress.set(null);
        provisionalActive = false;
        earlyTried = false;
        joinNanos = 0;
        earlyMillis = -1;
        variants = new ItemVariants();
        viewer = null;
        state = null;
        matcher = null;
        dropNetworkCounts();
        watcher.reset();
        indexListeners.forEach(Runnable::run);
    }

    /** Client thread: snapshot the source viewer's recipe lists and build the index in the background. */
    public static void scheduleRebuild() {
        scheduleRebuild(java.util.Set.of(), true);
    }

    /**
     * As above. {@code forceRead}: categories that are read again although the file has them (the background check
     * found their content changed); {@code verify}: whether the categories taken from the file are checked in the
     * background afterwards (not after a rebuild that follows a check, it just did).
     */
    private static void scheduleRebuild(java.util.Set<String> forceRead, boolean verify) {
        RecipeViewer source = Viewers.source();
        Minecraft mc = Minecraft.getInstance();
        if (source == null) {
            return;
        }
        if (debugHoldViewer || !source.recipesComplete()) {
            if (waitingFor != source && Diagnostics.debug()) {
                Diagnostics.debug("{} still adds recipes in the background, index build waits", source.displayName());
            }
            waitingFor = source;
            return;
        }
        waitingFor = null;
        RegistryAccess access = mc.level != null ? mc.level.registryAccess()
                : mc.getConnection() != null ? mc.getConnection().registryAccess() : RegistryAccess.EMPTY;
        int gen;
        synchronized (PUBLISH_LOCK) {
            gen = generation.incrementAndGet();
        }
        long c0 = System.nanoTime();
        java.util.Set<String> configured = FastCraftBookConfig.mainThreadCategories();
        java.util.Set<String> clientThreadCategories = configured;
        if (!debugClientThreadCategories.isEmpty()) {
            clientThreadCategories = new java.util.HashSet<>(clientThreadCategories);
            clientThreadCategories.addAll(debugClientThreadCategories);
        }
        RecipeSnapshot snapshot = source.snapshot(access, FastCraftBookConfig.includeHiddenRecipes(), clientThreadCategories);
        if (Diagnostics.debug()) {
            Diagnostics.debug("{} recipe snapshot taken on the client thread in {}ms, building in the background",
                    source.displayName(), Diagnostics.ms(System.nanoTime() - c0));
        }
        String language = mc.options.languageCode;
        boolean hidden = FastCraftBookConfig.includeHiddenRecipes();
        builtLanguage = net.minecraft.locale.Language.getInstance();
        builtHidden = hidden;
        builtMainThread = configured;
        builtViewer = source;
        BuildProgress prog = new BuildProgress(IndexCacheStore.hasFiles() ? BuildProgress.Kind.LOAD : BuildProgress.Kind.BUILD);
        progress.set(prog);
        Thread thread = new Thread(() -> build(gen, source, snapshot, access, language, hidden, configured, prog, forceRead, verify),
                "FastCraftBook-Index");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    /**
     * What the last finished index build did (in-game test). {@code reused}: categories taken from
     * the disk cache; {@code read}: categories read from the viewer; {@code saved}: whether the
     * cache file was written.
     */
    public record BuildReport(int generation, int recipes, int reused, List<String> read, int failed, boolean saved,
                              double millis) {
    }

    public static volatile @Nullable BuildReport lastBuild;
    /** In-game test: the viewer counts as still loading its recipes (the index waits for it) until this is cleared. */
    public static volatile boolean debugHoldViewer;
    /** In-game test: the build from the viewer waits this long before it starts (a window to see the "checking" hint). */
    public static volatile long debugBuildHoldMillis;

    /**
     * In-game test: as after joining a world with the viewer still loading: the index is dropped, the viewer counts as
     * not done, so the index waits for it (and the provisional index from the cache file is shown meanwhile).
     */
    public static void debugRestartWithHeldViewer() {
        debugHoldViewer = true;
        reset();
        builtViewer = null;
        waitingFor = null;
        scheduleRebuild();
    }
    /** In-game test: categories read on the client thread in addition to the config's. */
    public static volatile java.util.Set<String> debugClientThreadCategories = java.util.Set.of();

    /**
     * What the background check after the last cache load found ({@code checked} categories read again, the uids
     * in {@code deviating} had other content than the file said; {@code failed} recipes threw while read).
     */
    public record VerifyReport(int generation, int checked, List<String> deviating, double millis, int failed) {
    }

    /** In-game test: the background check waits this long before it reads (a window to see its hint in the footer). */
    public static volatile long debugVerifyHoldMillis;

    /** In-game test: shows a made-up progress (screenshots of states that are over too soon to catch). */
    public static void debugSetProgress(@Nullable BuildProgress p) {
        progress.set(p);
    }

    public static volatile @Nullable VerifyReport lastVerify;
    /** In-game test: no background check after a cache load (to show that the check is what finds a change). */
    public static volatile boolean debugNoVerify;

    private static void build(int gen, RecipeViewer source, RecipeSnapshot snapshot, RegistryAccess access, String language,
                              boolean includeHidden, java.util.Set<String> mainThread, BuildProgress prog,
                              java.util.Set<String> forceRead, boolean verify) {
        String key = null;
        boolean fromCache = false;
        boolean adopted = false;
        try {
            long t0 = System.nanoTime();
            ItemNameHashes items = new ItemNameHashes();
            prog.advance(0.05);
            for (long end = System.nanoTime() + debugBuildHoldMillis * 1_000_000L; System.nanoTime() < end && generation.get() == gen; ) {
                prog.advance(0.4);
                Thread.sleep(10);
            }
            long tItems = System.nanoTime();
            key = IndexCacheStore.key(source.id(), language, includeHidden, items);
            long tGlobal = System.nanoTime();
            prog.advance(BuildProgress.BUILD_PHASES[0]);
            // the salt of the in-game test is read before the build, like the other inputs
            String stale = IndexCacheStore.debugStaleCategory;
            IndexCacheStore.Loaded cached = IndexCacheStore.load(key, snapshot.variants(), access);
            fromCache = cached != null;
            prog.kind(fromCache ? BuildProgress.Kind.LOAD : BuildProgress.Kind.BUILD);
            // the phases (weighted by recipes) differ with and without a file: the number never goes back
            double[] phases = fromCache ? BuildProgress.LOAD_PHASES : BuildProgress.BUILD_PHASES;
            double hashFrom = fromCache ? phases[1] : phases[0];
            double hashTo = fromCache ? phases[2] : phases[1];
            prog.advance(hashFrom);
            // The hashes come before the build also without a file (where nothing is compared with them): they
            // are needed for the file to be written anyway, and hashing is what makes the build cheaper. Measured in
            // ATM10 (idx.build): hashing after the publish 7.0 s, before 4.5 s, because the hash pass (parallel,
            // see CategoryHashing) is where the slow ingredient lookups are paid once, and the extraction then
            // finds them in the build's IngredientMemo instead of paying them again (2.3 s there).
            long h0 = System.nanoTime();
            BuildProgress.Phase hashPhase = prog.phase(hashFrom, hashTo, 1);
            CategoryHashes hashes = hashCategories(snapshot, items, mainThread, stale, gen, tItems - t0, tGlobal - tItems, h0,
                    hashPhase::part);
            if (hashes == null) {
                superseded();
                return;
            }
            long hashNanos = System.nanoTime() - h0;
            prog.advance(hashTo);
            snapshot.prepareOutputs(items, access.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),
                    prog.phase(hashTo, 1.0, snapshot.recipeCount()));
            snapshot.loop().recordDetail = !forceRead.isEmpty() && Diagnostics.debug();
            RecipeIndex index = snapshot.build(() -> generation.get() != gen, BookRuntime::runSliced,
                    cached == null ? null : excluding(cached.reuse(snapshot, hashes), hashes, forceRead));
            snapshot.loop().recordDetail = false;
            if (index != null && !forceRead.isEmpty() && Diagnostics.debug()) {
                compareRebuild(snapshot, hashes, forceRead);
            }
            long total = System.nanoTime() - t0;
            if (index == null || generation.get() != gen) {
                superseded(); // the viewer restarted or the connection closed meanwhile
                return;
            }
            ExtractionStats stats = snapshot.stats();
            int recipes = index.recipeCount;
            String memory = String.format(java.util.Locale.ROOT, "%.1f", index.estimateBytes() / 1048576.0);
            if (cached != null && stats.reusedCategories > 0) {
                // one line, also when some categories changed and were read again
                Diagnostics.info("Index loaded from cache: recipes={} ingredients={} categories={} cached={} read={}{} "
                                + "idx.cacheload={}ms (key={} read={} parse={} remap={} assemble={} extract={}) idx.memory={}MB{}",
                        recipes, index.ingredientCount, index.categoryCount(), stats.reusedCategories,
                        stats.readCategories.size(), readList(stats.readCategories), Diagnostics.ms(total),
                        Diagnostics.ms(tGlobal - t0 + hashNanos), Diagnostics.ms(cached.readNanos), Diagnostics.ms(cached.parseNanos),
                        Diagnostics.ms(cached.remapNanos), Diagnostics.ms(stats.buildNanos),
                        Diagnostics.ms(stats.extractNanos), memory, earlyNote() + (source.id().equals("jei") ? "" : " viewer=" + source.id()));
            } else {
                total += snapshot.collectNanos();
                Diagnostics.info("Index built: recipes={} ingredients={} categories={} idx.build={}ms ({}) idx.memory={}MB{}{}",
                        recipes, index.ingredientCount, index.categoryCount(), Diagnostics.ms(total), snapshot.buildTimings(),
                        memory, snapshot.buildStats(recipes), earlyNote() + (source.id().equals("jei") ? "" : " viewer=" + source.id()));
            }
            if (Diagnostics.debug()) {
                Diagnostics.debug("index build parts: slowest categories read: {}", stats.slowestReads(8));
            }
            if (Diagnostics.trace()) {
                for (String c : stats.readCategories) {
                    Diagnostics.trace("category read from {}: {}", source.id(), c);
                }
            }
            String note = snapshot.buildNote();
            if (note != null) {
                Diagnostics.info(note);
            }
            String failures = stats.failureLine();
            if (failures != null) {
                Diagnostics.warn(failures);
            }
            published = new Published(gen, index, snapshot.variants(), source, false);
            adopted = true;
            prog.finish();
            progress.compareAndSet(prog, null);
            // not after "regenerate" or a restart: the build that came since must not find this file
            boolean save = (cached == null || !cached.coversExactly(stats)) && generation.get() == gen;
            long saveNanos = 0;
            if (save) {
                long s0 = System.nanoTime();
                IndexCacheStore.save(key, index, snapshot.sourcePositions(), snapshot.variants(), hashes,
                        snapshot.loop().outputs, access, () -> generation.get() == gen);
                saveNanos = System.nanoTime() - s0;
                if (Diagnostics.debug()) {
                    Diagnostics.debug("index cache saved in {}ms", Diagnostics.ms(saveNanos));
                }
            }
            if (!forceRead.isEmpty() && Diagnostics.debug()) {
                // the replacement after a check: every deviating category in this one build, one publish, one file
                Diagnostics.debug("idx.replace: {} categories read again in one step, build {}ms (incl. load and publish), "
                                + "file {}ms ({})", stats.readCategories.size(), Diagnostics.ms(total), Diagnostics.ms(saveNanos),
                        save ? "written" : "not written");
            }
            lastBuild = new BuildReport(gen, recipes, stats.reusedCategories, List.copyOf(stats.readCategories), stats.failed,
                    save, (System.nanoTime() - t0) / 1e6);
            if (cached != null && verify && !debugNoVerify && stats.reusedCategories > 0 && generation.get() == gen) {
                verifyCached(gen, snapshot, hashes);
            }
        } catch (Throwable t) {
            if (fromCache && !adopted && key != null && generation.get() == gen) {
                // taking recipes from the file failed (damaged contents that still parse): without this
                // the same file would fail every start. Delete it and build once without it.
                IndexCacheStore.discard(key, "the build failed while using it: " + t);
                Minecraft.getInstance().execute(() -> {
                    if (generation.get() == gen) {
                        scheduleRebuild();
                    }
                });
                return;
            }
            Diagnostics.error("Index build failed", t);
        } finally {
            progress.compareAndSet(prog, null);
            snapshot.finish();
        }
    }


    /** " early=Nms" if a provisional index was shown before this build (once), else "". */
    private static String earlyNote() {
        double e = earlyMillis;
        earlyMillis = -1;
        return e >= 0 ? " early=" + Diagnostics.ms((long) (e * 1e6)) + "ms" : "";
    }

    /** DEBUG only: what the check read of the first deviating categories, for the rebuild that follows to compare with. */
    private static volatile @Nullable OutputHashes diagReads;
    private static volatile java.util.Map<String, Integer> diagUids = java.util.Map.of();

    /**
     * DEBUG only. A category that differs at every login on an unchanged pack is a nondeterministic layout, or a
     * difference between how the build and how the check read it. Reads the first three deviating categories twice
     * more with a description of every recipe and logs whether the two reads agree (and an example if not); the
     * rebuild that follows compares its own read with the second one ({@link #compareRebuild}).
     */
    private static void diagnoseDeviations(int gen, RecipeSnapshot snapshot, CategoryHashes hashes, boolean[] which,
                                           List<String> deviating, OutputHashes fresh) {
        boolean[] first = new boolean[which.length];
        List<String> uids = new java.util.ArrayList<>();
        for (int ci = 0; ci < which.length && uids.size() < 3; ci++) {
            if (which[ci] && deviating.contains(hashes.uid(ci))) {
                first[ci] = true;
                uids.add(hashes.uid(ci));
            }
        }
        ExtractionLoop loop = snapshot.loop();
        loop.recordDetail = true;
        try {
            OutputHashes b = snapshot.verify(first, () -> generation.get() != gen, BookRuntime::runSliced, new ExtractionStats(), null);
            OutputHashes c = snapshot.verify(first, () -> generation.get() != gen, BookRuntime::runSliced, new ExtractionStats(), null);
            if (b == null || c == null) {
                return;
            }
            for (int ci = 0; ci < first.length; ci++) {
                if (!first[ci]) {
                    continue;
                }
                boolean sameAsFirst = b.matches(ci, fresh.hashA(ci), fresh.hashB(ci));
                boolean stable = b.matches(ci, c.hashA(ci), c.hashB(ci));
                Diagnostics.debug("check {}: second read {} the first, third read {} the second", hashes.uid(ci),
                        sameAsFirst ? "equals" : "differs from", stable ? "equals" : "DIFFERS from");
                if (!stable) {
                    for (String d : b.differences(c, ci, ci, 3)) {
                        Diagnostics.debug("check {} unstable: {}", hashes.uid(ci), d);
                    }
                }
            }
            diagReads = b;
            java.util.Map<String, Integer> at = new java.util.HashMap<>();
            for (int ci = 0; ci < first.length; ci++) {
                if (first[ci]) {
                    at.put(hashes.uid(ci), ci);
                }
            }
            diagUids = at;
        } finally {
            loop.recordDetail = false;
        }
    }

    /** DEBUG only: the rebuild after a check read the deviating categories itself; do the reads agree with the check's? */
    private static void compareRebuild(RecipeSnapshot snapshot, CategoryHashes hashes, java.util.Set<String> forceRead) {
        OutputHashes b = diagReads;
        java.util.Map<String, Integer> uids = diagUids;
        diagReads = null;
        if (b == null || uids.isEmpty()) {
            return;
        }
        OutputHashes mine = snapshot.loop().outputs;
        for (int ci = 0; ci < hashes.size(); ci++) {
            if (!uids.containsKey(hashes.uid(ci)) || !forceRead.contains(hashes.uid(ci))) {
                continue;
            }
            for (String d : mine.differences(b, ci, uids.get(hashes.uid(ci)), 3)) {
                Diagnostics.debug("rebuild {} vs the check's read: {}", hashes.uid(ci), d);
            }
        }
    }

    /** The categories of {@code forced} are read again although the file has them. */
    private static ExtractionLoop.Reuse excluding(ExtractionLoop.Reuse inner, CategoryHashes hashes, java.util.Set<String> forced) {
        if (forced.isEmpty()) {
            return inner;
        }
        return new ExtractionLoop.Reuse() {
            @Override
            public boolean add(int category, int catId, RecipeIndexBuilder builder, int[] positions) {
                return !forced.contains(hashes.uid(category)) && inner.add(category, catId, builder, positions);
            }

            @Override
            public long[] output(int category) {
                return inner.output(category);
            }
        };
    }

    /**
     * Index thread, after a cache load was published and saved: reads the categories that came from the file again
     * and compares the output hash of what the viewer gives now with the one the file stored (see
     * {@link org.overengineer.fastcraftbook.index.OutputHash}). No hash over the recipe objects sees a mod's recipe
     * class that does not expose its ingredients, a changed script or another server's datapack under the same id;
     * the output of the extraction does. Categories that differ are read again by a rebuild that skips this check
     * and writes the file anew. The recipes read here are dropped: there is no second index.
     */
    private static void verifyCached(int gen, RecipeSnapshot snapshot, CategoryHashes hashes) {
        try {
            ExtractionLoop loop = snapshot.loop();
            boolean[] which = loop.reused.clone();
            OutputHashes stored = loop.outputs;
            long recipes = 0;
            int checked = 0;
            for (int ci = 0; ci < which.length; ci++) {
                if (which[ci]) {
                    recipes += hashes.count(ci);
                    checked++;
                }
            }
            BuildProgress vp = new BuildProgress(BuildProgress.Kind.VERIFY);
            progress.compareAndSet(null, vp);
            Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
            for (long end = System.nanoTime() + debugVerifyHoldMillis * 1_000_000L; System.nanoTime() < end
                    && generation.get() == gen; ) {
                vp.advance(0.35);
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            ExtractionStats failures = new ExtractionStats();
            long v0 = System.nanoTime();
            OutputHashes fresh;
            try {
                fresh = snapshot.verify(which, () -> generation.get() != gen, BookRuntime::runSliced, failures,
                        vp.phase(0.0, 1.0, recipes));
            } finally {
                vp.finish();
                progress.compareAndSet(vp, null);
            }
            if (fresh == null || generation.get() != gen) {
                if (Diagnostics.debug()) {
                    Diagnostics.debug("recipe check in the background stopped: the viewer restarted or the connection closed");
                }
                return;
            }
            double millis = (System.nanoTime() - v0) / 1e6;
            List<String> deviating = new java.util.ArrayList<>();
            for (int ci = 0; ci < which.length; ci++) {
                if (which[ci] && !fresh.matches(ci, stored.hashA(ci), stored.hashB(ci))) {
                    deviating.add(hashes.uid(ci));
                }
            }
            if (Diagnostics.debug()) {
                Diagnostics.debug("idx.verify={}ms checked={} deviating={}{} client thread slices={}ms failed={}; slowest: {}",
                        Diagnostics.ms((long) (millis * 1e6)), checked, deviating.size(),
                        deviating.isEmpty() ? "" : " " + (deviating.size() <= 5 ? deviating : deviating.subList(0, 5) + "+"
                                + (deviating.size() - 5)), Diagnostics.ms(failures.clientThreadNanos), failures.failed,
                        failures.slowestReads(5));
            }
            if (Diagnostics.trace()) {
                for (String uid : deviating) {
                    Diagnostics.trace("category content differs from the cache file: {}", uid);
                }
            }
            if (Diagnostics.debug() && !deviating.isEmpty()) {
                diagnoseDeviations(gen, snapshot, hashes, which, deviating, fresh);
            }
            lastVerify = new VerifyReport(gen, checked, List.copyOf(deviating), millis, failures.failed);
            if (!deviating.isEmpty()) {
                java.util.Set<String> changed = java.util.Set.copyOf(deviating);
                Minecraft.getInstance().execute(() -> {
                    if (generation.get() == gen) {
                        scheduleRebuild(changed, false);
                    }
                });
            }
        } catch (RuntimeException | LinkageError e) {
            // the check is an extra: whatever it hit must not look like a failed build
            Diagnostics.warn("The check of the cached recipes in the background failed: {}", e.toString());
        }
    }

    /**
     * Index thread: the per-category hashes with the salts that make categories look changed, or null if the
     * build was superseded while hashing. The content hashes run on up to {@link CategoryHashing#MAX_THREADS}
     * worker threads, except those of the categories that are read on the client thread.
     */
    private static @Nullable CategoryHashes hashCategories(RecipeSnapshot snapshot, ItemNameHashes items,
                                                           java.util.Set<String> mainThread, @Nullable String stale, int gen,
                                                           long itemsNanos, long globalNanos, long startNanos,
                                                           java.util.function.DoubleConsumer progress) {
        int threads = CategoryHashing.defaultThreads();
        CategoryHashing.Result result = snapshot.hashCategories(items,
                new CategoryHashing.Options(threads, mainThread, () -> generation.get() != gen, progress));
        if (result == null) {
            return null;
        }
        CategoryHashes hashes = result.hashes();
        if (Diagnostics.debug()) {
            Diagnostics.debug("index key parts: items={}ms (names, translated names) global={}ms (mods, tags) categories={}ms "
                            + "({} threads); slowest to hash: {}", Diagnostics.ms(itemsNanos), Diagnostics.ms(globalNanos),
                    Diagnostics.ms(System.nanoTime() - startNanos), threads, hashes.slowest(5));
            if (result.failed() > 0) {
                Diagnostics.debug("{} recipe(s) threw while their content was hashed (counted as read errors by the build)",
                        result.failed());
            }
        }
        for (String uid : mainThread) {
            hashes.saltClientThread(uid);
        }
        if (stale != null) {
            hashes.salt(stale);
        }
        return hashes;
    }

    /** " [a, b, c, ...]" for the categories read again next to a cache load (at most 5 named). */
    private static String readList(List<String> read) {
        if (read.isEmpty()) {
            return "";
        }
        return " " + (read.size() <= 5 ? read : read.subList(0, 5) + "+" + (read.size() - 5));
    }

    private static void superseded() {
        if (Diagnostics.debug()) {
            Diagnostics.debug("index build finished after the viewer restarted or the connection closed, result discarded");
        }
    }

    // work the index thread hands to the client thread, one slice per tick
    private static final ClientThreadSlices slices = new ClientThreadSlices();

    private static boolean runSliced(java.util.function.BooleanSupplier step, java.util.function.BooleanSupplier cancelled) {
        return slices.run(step, cancelled);
    }

    /** Client tick: adopt a freshly published index and feed inventory changes into the state. */
    public static void tick(Minecraft mc) {
        slices.tick();
        Viewers.tick();
        RecipeViewer source = Viewers.source();
        if (source != lastSource) {
            if (Diagnostics.debug()) {
                RecipeViewer lookup = Viewers.lookup();
                Diagnostics.debug("recipe source {} -> {} (recipeViewer={}, {}), show recipe/usages opens {}",
                        lastSource == null ? "none" : lastSource.id(), source == null ? "none" : source.id(),
                        FastCraftBookConfig.enumValue(FastCraftBookConfig.RECIPE_VIEWER), Viewers.describe(),
                        lookup == null ? "none" : lookup.id());
            }
            lastSource = source;
        }
        if (waitingFor != null) {
            if (waitingFor != source) {
                waitingFor = null;
            } else if (source.recipesComplete() && !debugHoldViewer) {
                scheduleRebuild();
            }
        }
        if (source != null && builtViewer != null && (builtViewer != source || builtHidden != FastCraftBookConfig.includeHiddenRecipes()
                || !builtMainThread.equals(FastCraftBookConfig.mainThreadCategories())
                // vanilla sets the language option at once but swaps Language when the reload ends: the
                // names of a build that ran in between are the old ones (resource packs with language files too)
                || builtLanguage != null && !(mc.gui.overlay() instanceof net.minecraft.client.gui.screens.LoadingOverlay)
                && builtLanguage != net.minecraft.locale.Language.getInstance())) {
            // search names are localized; hidden recipes are part of the index; the source viewer
            // changed (config, or the preferred one came up after another); categories read on the
            // client thread changed (only those are read again, the others come from the cache)
            scheduleRebuild();
        }
        if (joinNanos == 0 && mc.level != null && mc.player != null) {
            joinNanos = System.nanoTime();
        }
        if (!earlyTried && state == null && mc.level != null && mc.player != null && progress.get() == null
                && (source == null || waitingFor != null)
                && !(mc.gui.overlay() instanceof net.minecraft.client.gui.screens.LoadingOverlay)) {
            earlyTried = true; // once per world: the file is not loaded again for every tick the viewer needs
            startEarly(mc);
        }
        Published pub = published;
        if (pub != null && pub.generation() != generation.get()) {
            synchronized (PUBLISH_LOCK) {
                if (published == pub) {
                    published = null; // built for a runtime that is gone
                }
            }
            pub = null;
        }
        RecipeIndex idx = pub == null ? null : pub.index();
        if (idx != null && (state == null || state.index != idx)) {
            variants = pub.variants();
            viewer = pub.viewer();
            provisionalActive = pub.provisional();
            if (Diagnostics.debug() && joinNanos != 0) {
                Diagnostics.debug("{} index adopted {}ms after the world was joined", pub.provisional()
                        ? "provisional (from the file, no viewer)" : "built", Diagnostics.ms(System.nanoTime() - joinNanos));
            }
            state = new CraftabilityState(idx);
            matcher = new ExactMatcher(state, variants.firstId(), variants.baseItems());
            dropNetworkCounts();
            watcher.reset();
            indexListeners.forEach(Runnable::run);
        }
        CraftabilityState st = state;
        if (st != null && mc.player != null) {
            watcher.tick(mc.player, st);
            Diagnostics.tick(st.candidateCount());
        }
    }
}
