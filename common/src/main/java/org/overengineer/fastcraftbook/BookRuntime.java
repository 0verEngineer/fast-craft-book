package org.overengineer.fastcraftbook;

import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.CategoryHashes;
import org.overengineer.fastcraftbook.index.CategoryHashing;
import org.overengineer.fastcraftbook.index.ClientThreadSlices;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;
import org.overengineer.fastcraftbook.viewer.ExtractionStats;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
import org.overengineer.fastcraftbook.viewer.ItemNameHashes;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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
    private record Published(int generation, RecipeIndex index, ItemVariants variants, RecipeViewer viewer) {
    }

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
        generation.incrementAndGet();
        published = null;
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
        RecipeViewer source = Viewers.source();
        Minecraft mc = Minecraft.getInstance();
        if (source == null) {
            return;
        }
        if (!source.recipesComplete()) {
            if (waitingFor != source && Diagnostics.debug()) {
                Diagnostics.debug("{} still adds recipes in the background, index build waits", source.displayName());
            }
            waitingFor = source;
            return;
        }
        waitingFor = null;
        RegistryAccess access = mc.level != null ? mc.level.registryAccess()
                : mc.getConnection() != null ? mc.getConnection().registryAccess() : RegistryAccess.EMPTY;
        int gen = generation.incrementAndGet();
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
        Thread thread = new Thread(() -> build(gen, source, snapshot, access, language, hidden, configured), "FastCraftBook-Index");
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
    /** In-game test: categories read on the client thread in addition to the config's. */
    public static volatile java.util.Set<String> debugClientThreadCategories = java.util.Set.of();

    private static void build(int gen, RecipeViewer source, RecipeSnapshot snapshot, RegistryAccess access, String language,
                              boolean includeHidden, java.util.Set<String> mainThread) {
        String key = null;
        boolean fromCache = false;
        boolean adopted = false;
        try {
            long t0 = System.nanoTime();
            ItemNameHashes items = new ItemNameHashes();
            long tItems = System.nanoTime();
            key = IndexCacheStore.key(source.id(), language, includeHidden, items);
            long tGlobal = System.nanoTime();
            // the salt of the in-game test is read before the build, like the other inputs
            String stale = IndexCacheStore.debugStaleCategory;
            IndexCacheStore.Loaded cached = IndexCacheStore.load(key, snapshot.variants(), access);
            fromCache = cached != null;
            // With a file the per-category hashes decide what is taken from it, so they come first. Without one
            // nothing is compared: the index is built and published first, the hashes (and the file) follow.
            CategoryHashes hashes = null;
            long hashNanos = 0;
            if (cached != null) {
                long h0 = System.nanoTime();
                hashes = hashCategories(snapshot, items, mainThread, stale, gen, tItems - t0, tGlobal - tItems, h0);
                if (hashes == null) {
                    superseded();
                    return;
                }
                hashNanos = System.nanoTime() - h0;
            }
            RecipeIndex index = snapshot.build(() -> generation.get() != gen, BookRuntime::runSliced,
                    cached == null ? null : cached.reuse(snapshot, hashes));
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
                        Diagnostics.ms(stats.extractNanos), memory, source.id().equals("jei") ? "" : " viewer=" + source.id());
            } else {
                total += snapshot.collectNanos();
                Diagnostics.info("Index built: recipes={} ingredients={} categories={} idx.build={}ms ({}) idx.memory={}MB{}{}",
                        recipes, index.ingredientCount, index.categoryCount(), Diagnostics.ms(total), snapshot.buildTimings(),
                        memory, snapshot.buildStats(recipes), source.id().equals("jei") ? "" : " viewer=" + source.id());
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
            published = new Published(gen, index, snapshot.variants(), source);
            adopted = true;
            // not after "regenerate" or a restart: the build that came since must not find this file
            boolean save = (cached == null || !cached.coversExactly(stats)) && generation.get() == gen;
            if (save && hashes == null) {
                // no file was there: the hashes are only needed for the one to be written, the book is usable already
                long h0 = System.nanoTime();
                hashes = hashCategories(snapshot, items, mainThread, stale, gen, tItems - t0, tGlobal - tItems, h0);
                save = hashes != null && generation.get() == gen; // a restart came while hashing
            }
            if (save) {
                long s0 = System.nanoTime();
                IndexCacheStore.save(key, index, snapshot.sourcePositions(), snapshot.variants(), hashes, access,
                        () -> generation.get() == gen);
                if (Diagnostics.debug()) {
                    Diagnostics.debug("index cache saved in {}ms{}", Diagnostics.ms(System.nanoTime() - s0),
                            cached == null ? " (hashes and file after the index was published)" : "");
                }
            }
            lastBuild = new BuildReport(gen, recipes, stats.reusedCategories, List.copyOf(stats.readCategories), stats.failed,
                    save, (System.nanoTime() - t0) / 1e6);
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
            snapshot.finish();
        }
    }

    /**
     * Index thread: the per-category hashes with the salts that make categories look changed, or null if the
     * build was superseded while hashing. The content hashes run on up to {@link CategoryHashing#MAX_THREADS}
     * worker threads, except those of the categories that are read on the client thread.
     */
    private static @Nullable CategoryHashes hashCategories(RecipeSnapshot snapshot, ItemNameHashes items,
                                                           java.util.Set<String> mainThread, @Nullable String stale, int gen,
                                                           long itemsNanos, long globalNanos, long startNanos) {
        int threads = CategoryHashing.defaultThreads();
        CategoryHashing.Result result = snapshot.hashCategories(items,
                new CategoryHashing.Options(threads, mainThread, () -> generation.get() != gen));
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
            } else if (source.recipesComplete()) {
                scheduleRebuild();
            }
        }
        if (source != null && builtViewer != null && (builtViewer != source || builtHidden != FastCraftBookConfig.includeHiddenRecipes()
                || !builtMainThread.equals(FastCraftBookConfig.mainThreadCategories())
                // vanilla sets the language option at once but swaps Language when the reload ends: the
                // names of a build that ran in between are the old ones (resource packs with language files too)
                || builtLanguage != null && !(mc.getOverlay() instanceof net.minecraft.client.gui.screens.LoadingOverlay)
                && builtLanguage != net.minecraft.locale.Language.getInstance())) {
            // search names are localized; hidden recipes are part of the index; the source viewer
            // changed (config, or the preferred one came up after another); categories read on the
            // client thread changed (only those are read again, the others come from the cache)
            scheduleRebuild();
        }
        Published pub = published;
        if (pub != null && pub.generation() != generation.get()) {
            published = null; // built for a runtime that is gone
            pub = null;
        }
        RecipeIndex idx = pub == null ? null : pub.index();
        if (idx != null && (state == null || state.index != idx)) {
            variants = pub.variants();
            viewer = pub.viewer();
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
