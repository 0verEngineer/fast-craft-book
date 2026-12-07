package org.overengineer.fastcraftbook.index;

import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.ToLongFunction;

/**
 * Computes the {@link CategoryHashes} of a snapshot. The expensive part is the content hash of the recipes
 * (ingredients and result, 2.4 s in ATM10 of which almost all is one mod's slow {@code getItems()}); it is
 * spread over a few daemon worker threads. Everything else (keys, unnamed recipes, the backing recipe lookup)
 * stays on the calling thread, because it calls into viewer code.
 *
 * <p>The result does not depend on the thread count or on which thread hashed what: each recipe's element is
 * computed by the same function and the elements are combined per category by the same order-independent sums
 * as before ({@link CategoryHashes.Builder}). Recipes of categories in {@link Options#serial} (the config's
 * {@code mainThreadCategories}) are only hashed on the calling thread: their readers are known not to like
 * other threads. Headless.
 */
public final class CategoryHashing {
    /** Upper bound for worker threads (the calling thread comes on top of them). */
    public static final int MAX_THREADS = 4;
    /**
     * Tasks one worker takes at a time. Small, because the slow recipes of one mod tend to sit next to
     * each other: a big chunk would hand all of them to one thread.
     */
    private static final int CHUNK = 8;
    /** Share of the progress the keys take (cheap, per recipe), the rest is the content hash. */
    private static final double KEY_SHARE = 0.3;

    private CategoryHashing() {
    }

    /** What a snapshot offers; every method is called on the thread that calls {@link #compute}. */
    public interface Source<R> {
        int categories();

        String uid(int category);

        int count(int category);

        /** The recipe's key as the index stores it, or null for a recipe without a name. */
        @Nullable String key(int category, int position);

        /** For a named recipe: the object whose content is hashed, or null if the name is all there is. */
        @Nullable R content(int category, int position);

        /** For an unnamed recipe: what identifies it besides its position ("class name"). */
        String unnamed(int category, int position);
    }

    /**
     * @param threads    worker threads plus the calling thread (1: everything on the calling thread)
     * @param serial     uids of categories whose content is only hashed on the calling thread
     * @param cancelled  polled between chunks; {@link #compute} gives null once it is true
     * @param progress   told how far the pass is (0..1, from any thread, monotone per thread only), or null
     */
    public record Options(int threads, Set<String> serial, BooleanSupplier cancelled, @Nullable DoubleConsumer progress) {
        public Options(int threads, Set<String> serial, BooleanSupplier cancelled) {
            this(threads, serial, cancelled, null);
        }

        public static Options single() {
            return new Options(1, Set.of(), () -> false);
        }
    }

    /** {@code failed}: recipes whose content function threw (their element is 1, the name still counts). */
    public record Result(CategoryHashes hashes, int failed) {
    }

    /** Threads to use by default: {@code min(4, cores - 1)}, at least 1. */
    public static int defaultThreads() {
        return Math.max(1, Math.min(MAX_THREADS, Runtime.getRuntime().availableProcessors() - 1));
    }

    /** Null if cancelled. Any other error of a worker is rethrown here (after all workers are done). */
    public static <R> @Nullable Result compute(Source<R> src, ToLongFunction<R> content, Options options) {
        int n = src.categories();
        String[][] keys = new String[n][];
        long[][] base = new long[n][];
        long[] nanos = new long[n];
        boolean[] serialCategory = new boolean[n];
        Object[] recipes = new Object[256];
        int[] taskCategory = new int[256];
        int[] taskPosition = new int[256];
        int tasks = 0;
        long all = 0;
        for (int c = 0; c < n && options.progress() != null; c++) {
            all += src.count(c);
        }
        long seen = 0;
        for (int c = 0; c < n; c++) {
            if (options.cancelled().getAsBoolean()) {
                return null;
            }
            long t0 = System.nanoTime();
            int count = src.count(c);
            keys[c] = new String[count];
            base[c] = new long[count];
            serialCategory[c] = options.serial().contains(src.uid(c));
            for (int pos = 0; pos < count; pos++) {
                String key = src.key(c, pos);
                keys[c][pos] = key;
                if (key == null) {
                    // unnamed recipes are identified by position and class only
                    base[c][pos] = CategoryHashes.hash("#" + pos + ":" + src.unnamed(c, pos));
                    continue;
                }
                base[c][pos] = CategoryHashes.hash(key);
                R r = src.content(c, pos);
                if (r != null) {
                    if (tasks == recipes.length) {
                        recipes = java.util.Arrays.copyOf(recipes, tasks * 2);
                        taskCategory = java.util.Arrays.copyOf(taskCategory, tasks * 2);
                        taskPosition = java.util.Arrays.copyOf(taskPosition, tasks * 2);
                    }
                    recipes[tasks] = r;
                    taskCategory[tasks] = c;
                    taskPosition[tasks] = pos;
                    tasks++;
                }
            }
            nanos[c] = System.nanoTime() - t0;
            seen += count;
            if (options.progress() != null) {
                options.progress().accept(KEY_SHARE * (all == 0 ? 1.0 : (double) seen / all));
            }
        }

        long[] values = new long[tasks];
        if (options.progress() != null) {
            options.progress().accept(KEY_SHARE);
        }
        AtomicInteger failed = new AtomicInteger();
        if (!hashContent(content, options, recipes, taskCategory, serialCategory, tasks, values, nanos, failed)) {
            return null;
        }

        // tasks were added in (category, position) order, so one running index finds them again
        CategoryHashes.Builder b = new CategoryHashes.Builder();
        int task = 0;
        for (int c = 0; c < n; c++) {
            b.begin(src.uid(c), keys[c].length);
            for (int pos = 0; pos < keys[c].length; pos++) {
                long element = base[c][pos];
                if (task < tasks && taskCategory[task] == c && taskPosition[task] == pos) {
                    element = element * 31 + values[task++];
                }
                b.recipe(pos, keys[c][pos], element);
            }
            b.end(nanos[c]);
        }
        return new Result(b.build(), failed.get());
    }

    /** False if cancelled. */
    @SuppressWarnings("unchecked")
    private static <R> boolean hashContent(ToLongFunction<R> content, Options options, Object[] recipes, int[] taskCategory,
                                           boolean[] serialCategory, int tasks, long[] values, long[] nanos,
                                           AtomicInteger failed) {
        AtomicLongArray categoryNanos = new AtomicLongArray(nanos.length);
        AtomicInteger next = new AtomicInteger();
        AtomicBoolean abort = new AtomicBoolean();
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicInteger finished = new AtomicInteger();
        IntConsumer done = one -> {
            int d = finished.incrementAndGet();
            if (options.progress() != null && (d & 63) == 0) {
                options.progress().accept(KEY_SHARE + (1 - KEY_SHARE) * Math.min(1.0, (double) d / tasks));
            }
        };
        AtomicReference<Throwable> error = new AtomicReference<>();

        // everybody takes chunks of tasks; recipes of serial categories are skipped here, the calling thread does them
        Runnable pull = () -> {
            long[] local = new long[nanos.length];
            try {
                while (!abort.get()) {
                    if (options.cancelled().getAsBoolean()) {
                        cancelled.set(true);
                        abort.set(true);
                        break;
                    }
                    int from = next.getAndAdd(CHUNK);
                    if (from >= tasks) {
                        break;
                    }
                    int to = Math.min(tasks, from + CHUNK);
                    for (int i = from; i < to; i++) {
                        if (!serialCategory[taskCategory[i]]) {
                            values[i] = one(content, (R) recipes[i], taskCategory[i], local, failed);
                            done.accept(1);
                        }
                    }
                }
            } catch (Throwable t) {
                error.compareAndSet(null, t);
                abort.set(true);
            }
            addAll(categoryNanos, local);
        };

        int workers = Math.max(1, Math.min(MAX_THREADS, options.threads())) - 1;
        Thread[] threads = new Thread[workers];
        boolean interrupted = false;
        try {
            for (int w = 0; w < workers; w++) {
                threads[w] = new Thread(pull, "FastCraftBook-Hash-" + (w + 1));
                threads[w].setDaemon(true);
                threads[w].setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 2));
                threads[w].start();
            }
            long[] local = new long[nanos.length];
            try {
                for (int i = 0; i < tasks && !abort.get(); i++) {
                    if (serialCategory[taskCategory[i]]) {
                        values[i] = one(content, (R) recipes[i], taskCategory[i], local, failed);
                        done.accept(1);
                    }
                }
            } catch (Throwable t) {
                error.compareAndSet(null, t);
                abort.set(true);
            }
            addAll(categoryNanos, local);
            pull.run();
        } finally {
            // never leave a worker behind, also when starting one failed or this thread got an error
            abort.set(abort.get() || error.get() != null);
            for (Thread t : threads) {
                while (t != null && t.isAlive()) {
                    try {
                        t.join();
                    } catch (InterruptedException e) {
                        interrupted = true;
                        abort.set(true);
                    }
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        Throwable t = error.get();
        if (t != null) {
            if (t instanceof RuntimeException re) {
                throw re;
            }
            if (t instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException(t);
        }
        if (cancelled.get() || interrupted) {
            return false;
        }
        for (int c = 0; c < nanos.length; c++) {
            nanos[c] += categoryNanos.get(c);
        }
        return true;
    }

    private static void addAll(AtomicLongArray into, long[] local) {
        for (int c = 0; c < local.length; c++) {
            if (local[c] != 0) {
                into.addAndGet(c, local[c]);
            }
        }
    }

    private static <R> long one(ToLongFunction<R> content, R recipe, int category, long[] local, AtomicInteger failed) {
        long t0 = System.nanoTime();
        long v;
        try {
            v = content.applyAsLong(recipe);
        } catch (RuntimeException | LinkageError e) {
            v = 1; // like the content hash itself: the recipe is skipped or read another way, its name still counts
            failed.incrementAndGet();
        }
        local[category] += System.nanoTime() - t0;
        return v;
    }
}
