package org.overengineer.fastcraftbook;

import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.jei.IndexCacheStore;
import org.overengineer.fastcraftbook.jei.ItemVariants;
import org.overengineer.fastcraftbook.jei.JeiRecipeExtractor;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Owns the world-scoped book state: the published index (volatile, swapped atomically), the
 * craftability state derived from it and the JEI runtime.
 *
 * <p>Index builds run on a background thread. The client thread only ever picks up a finished
 * index (plan 11.4/11.5): it never waits and never sees a half-built index.
 */
public final class BookRuntime {
    private static volatile @Nullable IJeiRuntime jei;
    /**
     * Index plus the variant table it was built with, published as one unit. The generation lets
     * the client thread drop a result that was published just after a reset (the builder's own
     * check and its publish are not atomic).
     */
    private record Published(int generation, RecipeIndex index, ItemVariants variants) {
    }

    private static volatile @Nullable Published published;
    private static ItemVariants variants = new ItemVariants();
    private static final AtomicInteger generation = new AtomicInteger();
    // what the current build was made with; a change needs a new index (client thread)
    private static @Nullable String builtLanguage;
    private static boolean builtHidden;

    // client thread only
    private static @Nullable CraftabilityState state;
    private static @Nullable ExactMatcher matcher;
    private static final InventoryWatcher watcher = new InventoryWatcher();
    private static final List<Runnable> indexListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    private BookRuntime() {
    }

    public static @Nullable IJeiRuntime jei() {
        return jei;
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
     * Storage), or null if no network is counted. Same id space as the craftability state.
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

    /** Called (client thread) whenever a new index became active. */
    public static void addIndexListener(Runnable r) {
        indexListeners.add(r);
    }

    public static void onJeiRuntimeAvailable(IJeiRuntime runtime) {
        jei = runtime;
        if (Diagnostics.ENABLED) {
            Diagnostics.LOG.info("[diag] JEI runtime available, starting index build");
        }
        scheduleRebuild();
    }

    public static void onJeiRuntimeUnavailable() {
        if (Diagnostics.ENABLED) {
            Diagnostics.LOG.info("[diag] JEI runtime unavailable (JEI restarting or leaving), index dropped");
        }
        jei = null;
        reset();
    }

    /** Drops all world-scoped state (disconnect). */
    public static void reset() {
        generation.incrementAndGet();
        published = null;
        variants = new ItemVariants();
        state = null;
        matcher = null;
        watcher.reset();
        indexListeners.forEach(Runnable::run);
    }

    /** Client thread: snapshot JEI's recipe lists and build the index in the background. */
    public static void scheduleRebuild() {
        IJeiRuntime runtime = jei;
        Minecraft mc = Minecraft.getInstance();
        if (runtime == null) {
            return;
        }
        RegistryAccess access = mc.level != null ? mc.level.registryAccess()
                : mc.getConnection() != null ? mc.getConnection().registryAccess() : RegistryAccess.EMPTY;
        int gen = generation.incrementAndGet();
        JeiRecipeExtractor extractor = new JeiRecipeExtractor(runtime.getRecipeManager(),
                runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup(), access,
                FastCraftBookConfig.includeHiddenRecipes(), FastCraftBookConfig.mainThreadCategories());
        long c0 = System.nanoTime();
        List<JeiRecipeExtractor.CategoryRecipes> snapshot = extractor.collect();
        if (Diagnostics.ENABLED) {
            Diagnostics.LOG.info("[diag] recipe snapshot taken on the client thread in {}ms, building in the background",
                    Diagnostics.ms(System.nanoTime() - c0));
        }
        String language = mc.options.languageCode;
        boolean hidden = FastCraftBookConfig.includeHiddenRecipes();
        builtLanguage = language;
        builtHidden = hidden;
        Thread thread = new Thread(() -> build(gen, extractor, snapshot, access, language, hidden), "FastCraftBook-Index");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    private static void build(int gen, JeiRecipeExtractor extractor, List<JeiRecipeExtractor.CategoryRecipes> snapshot,
                              RegistryAccess access, String language, boolean includeHidden) {
        try {
            long t0 = System.nanoTime();
            String key = IndexCacheStore.key(snapshot, language, includeHidden, access);
            long tKey = System.nanoTime();
            IndexCacheStore.Cached cached = IndexCacheStore.load(key, snapshot, access);
            if (cached != null) {
                long t1 = System.nanoTime();
                if (generation.get() != gen) {
                    superseded();
                    return;
                }
                RecipeIndex index = cached.index();
                Diagnostics.LOG.info("Index loaded from cache: recipes={} ingredients={} categories={} idx.cacheload={}ms "
                                + "(key={} read={}) idx.memory={}MB",
                        index.recipeCount, index.ingredientCount, index.categoryCount(), Diagnostics.ms(t1 - t0),
                        Diagnostics.ms(tKey - t0), Diagnostics.ms(t1 - tKey),
                        String.format(java.util.Locale.ROOT, "%.1f", index.estimateBytes() / 1048576.0));
                published = new Published(gen, index, cached.variants());
                return;
            }
            RecipeIndex index = extractor.build(snapshot, () -> generation.get() != gen, BookRuntime::runSliced);
            long total = System.nanoTime() - t0 + extractor.stats.collectNanos;
            if (index == null || generation.get() != gen) {
                superseded(); // JEI restarted or disconnected meanwhile
                return;
            }
            JeiRecipeExtractor.Stats s = extractor.stats;
            int recipes = index.recipeCount;
            Diagnostics.LOG.info("Index built: recipes={} ingredients={} categories={} idx.build={}ms "
                            + "(collect={} extract={} assemble={}) idx.memory={}MB path1={} path3={} path4={} ({}%) skipped={} variants={}",
                    recipes, index.ingredientCount, index.categoryCount(), Diagnostics.ms(total),
                    Diagnostics.ms(s.collectNanos), Diagnostics.ms(s.extractNanos), Diagnostics.ms(s.buildNanos),
                    String.format(java.util.Locale.ROOT, "%.1f", index.estimateBytes() / 1048576.0),
                    s.path1, s.path3, s.path4,
                    recipes == 0 ? "0" : String.format(java.util.Locale.ROOT, "%.2f", 100.0 * s.path4 / recipes),
                    s.skipped, extractor.variants.size());
            if (!s.clientThreadCategories.isEmpty()) {
                Diagnostics.LOG.info("Recipe layouts of {} JEI categories were read on the client thread ({} ms in slices): {}",
                        s.clientThreadCategories.size(), Diagnostics.ms(s.clientThreadNanos), s.clientThreadCategories);
            }
            published = new Published(gen, index, extractor.variants);
            IndexCacheStore.save(key, index, extractor.sourcePositions, extractor.variants, access);
        } catch (Throwable t) {
            Diagnostics.LOG.error("Index build failed", t);
        }
    }

    private static void superseded() {
        if (Diagnostics.ENABLED) {
            Diagnostics.LOG.info("[diag] index build finished after JEI restarted or the connection closed, result discarded");
        }
    }

    // work the index thread hands to the client thread, one slice per tick (see runSliced)
    private static volatile java.util.function.@Nullable BooleanSupplier slicedStep;
    private static volatile java.util.concurrent.@Nullable CompletableFuture<Boolean> slicedDone;

    /**
     * Index thread: runs {@code step} once per client tick until it returns true and waits for
     * that. False if the build was cancelled (JEI restart, disconnect) meanwhile.
     */
    private static boolean runSliced(java.util.function.BooleanSupplier step, java.util.function.BooleanSupplier cancelled) {
        java.util.concurrent.CompletableFuture<Boolean> done = new java.util.concurrent.CompletableFuture<>();
        slicedDone = done;
        slicedStep = step;
        try {
            while (true) {
                try {
                    return done.get(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.TimeoutException e) {
                    if (cancelled.getAsBoolean()) {
                        return false;
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException e) {
            Diagnostics.LOG.error("Reading recipe layouts on the client thread failed", e.getCause());
            return false;
        } finally {
            slicedStep = null;
        }
    }

    private static void runSlice() {
        java.util.function.BooleanSupplier step = slicedStep;
        java.util.concurrent.CompletableFuture<Boolean> done = slicedDone;
        if (step == null || done == null || done.isDone()) {
            return;
        }
        try {
            if (step.getAsBoolean()) {
                slicedStep = null;
                done.complete(true);
            }
        } catch (Throwable t) {
            slicedStep = null;
            done.completeExceptionally(t);
        }
    }

    /** Client tick: adopt a freshly published index and feed inventory changes into the state. */
    public static void tick(Minecraft mc) {
        runSlice();
        if (jei != null && builtLanguage != null && (!builtLanguage.equals(mc.options.languageCode)
                || builtHidden != FastCraftBookConfig.includeHiddenRecipes())) {
            scheduleRebuild(); // search names are localized; hidden recipes are part of the index
        }
        Published pub = published;
        if (pub != null && pub.generation() != generation.get()) {
            published = null; // built for a runtime that is gone
            pub = null;
        }
        RecipeIndex idx = pub == null ? null : pub.index();
        if (idx != null && (state == null || state.index != idx)) {
            variants = pub.variants();
            state = new CraftabilityState(idx);
            matcher = new ExactMatcher(state, variants.firstId(), variants.baseItems());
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
