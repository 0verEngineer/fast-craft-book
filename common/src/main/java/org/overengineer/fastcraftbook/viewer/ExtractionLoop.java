package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.registries.BuiltInRegistries;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.index.OutputHash;
import org.overengineer.fastcraftbook.index.OutputHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The build loop all viewer backends share. Per category of the snapshot, in order: take its
 * recipes from the disk cache if it is unchanged ({@link Reuse}), otherwise read them recipe by
 * recipe on the index thread. A category whose reader cannot work off the render thread
 * ({@link NeedsClientThread}) is continued on the client thread in slices of 3 ms.
 *
 * <p>A recipe whose data throws while it is read (a mod's recipe with an unbound tag, ATM11) is
 * skipped and counted ({@link ExtractionStats#failed}); it never costs the rest of the index.
 *
 * <p>With an {@link #outputHasher}, every recipe that is read adds to the output hash of its category
 * ({@link #outputs}), which the disk cache stores; {@link #verify} reads categories again for nothing but that
 * hash.
 */
public final class ExtractionLoop {
    private static final long SLICE_NANOS = 3_000_000L;

    /** Thrown by a reader on the index thread: the rest of the category goes to the client thread. */
    public static final class NeedsClientThread extends RuntimeException {
        public static final NeedsClientThread INSTANCE = new NeedsClientThread();

        private NeedsClientThread() {
            super(null, null, false, false);
        }
    }

    /** One backend's snapshot: its categories and how to read one recipe. */
    public interface Reader {
        int categoryCount();

        String uid(int category);

        Object categoryHandle(int category);

        int recipeCount(int category);

        /**
         * Reads one recipe; null if it describes nothing usable. May throw anything: the recipe
         * is then skipped. Throws {@link NeedsClientThread} if {@code offThread} and the
         * category must be read on the client thread.
         */
        @Nullable RecipeInput read(int category, int position, int catId, boolean offThread);

        /** The recipe's key for the failure line, or null. Must not throw. */
        @Nullable String describe(int category, int position);
    }

    /** Takes unchanged categories from the disk cache. */
    public interface Reuse {
        /**
         * Adds the cached recipes of snapshot category {@code category} under {@code catId} and
         * records their positions ({@code positions[recipeId]}); false (nothing added) if the
         * category has to be read.
         */
        boolean add(int category, int catId, RecipeIndexBuilder builder, int[] positions);

        /** After {@link #add} took the category: its output hash from the file ({@code {a, b}}), or null. */
        default long @Nullable [] output(int category) {
            return null;
        }
    }

    public final ExtractionStats stats = new ExtractionStats();
    /** After {@link #run}: per recipe of the index, its position in its category of the snapshot. */
    public int[] sourcePositions = new int[0];
    /** Set before {@link #run}: computes the output hashes (null: none, as in the unit tests). */
    public volatile @Nullable OutputHasher outputHasher;
    /** After {@link #run}: per snapshot category the hash of what was read (from the file for reused categories). */
    public OutputHashes outputs = new OutputHashes(0);
    /** After {@link #run}: per snapshot category whether it came from the disk cache. */
    public boolean[] reused = new boolean[0];
    /** Set before {@link #run}: the extraction's stretch of the progress, counted in recipes. */
    public volatile BuildProgress.@Nullable Phase progress;
    /** Diagnostics only: {@link #verify} keeps a description of every recipe (see {@link OutputHashes#record}). */
    public volatile boolean recordDetail;

    /**
     * Index thread: builds the index, or null as soon as {@code cancelled} says the result is no
     * longer wanted (viewer restarted, /reload), so superseded builds do not pile up.
     *
     * @param clientThreadUids categories always read on the client thread (config mainThreadCategories)
     * @param clientThread     null: everything on the calling thread (tests)
     * @param reuse            unchanged categories from the disk cache, or null
     */
    public @Nullable RecipeIndex run(Reader reader, Set<String> clientThreadUids, BooleanSupplier cancelled,
                                     @Nullable RecipeSnapshot.ClientThread clientThread, @Nullable Reuse reuse) {
        long t0 = System.nanoTime();
        RecipeIndexBuilder builder = new RecipeIndexBuilder();
        int total = 0;
        for (int c = 0; c < reader.categoryCount(); c++) {
            total += reader.recipeCount(c);
        }
        int[] positions = new int[total];
        OutputHashes out = new OutputHashes(reader.categoryCount());
        outputs = out;
        boolean[] fromCache = new boolean[reader.categoryCount()];
        reused = fromCache;
        OutputHasher hasher = outputHasher;
        BuildProgress.Phase phase = progress;
        boolean offThread = clientThread != null;
        // categories (with the position to continue from) that are read on the client thread
        List<int[]> deferred = new ArrayList<>();
        for (int ci = 0; ci < reader.categoryCount(); ci++) {
            String uid = reader.uid(ci);
            int catId = builder.category(uid, reader.categoryHandle(ci));
            if (reuse != null) {
                if (reuse.add(ci, catId, builder, positions)) {
                    stats.reusedCategories++;
                    fromCache[ci] = true;
                    long[] o = reuse.output(ci);
                    if (o != null) {
                        out.put(ci, o[0], o[1]);
                        out.setStrikes(ci, (int) o[2]);
                    }
                    if (phase != null) {
                        phase.add(reader.recipeCount(ci));
                    }
                    continue;
                }
            }
            stats.readCategories.add(uid);
            if (offThread && clientThreadUids.contains(uid)) {
                deferred.add(new int[]{ci, catId, 0});
                continue;
            }
            int count = reader.recipeCount(ci);
            long c0 = System.nanoTime();
            for (int pos = 0; pos < count; pos++) {
                if ((pos & 1023) == 0 && cancelled.getAsBoolean()) {
                    return null;
                }
                try {
                    RecipeInput in = readChecked(reader, ci, pos, catId, offThread, stats, hasher, out, phase);
                    if (in != null) {
                        positions[builder.add(in)] = pos;
                    }
                } catch (NeedsClientThread e) {
                    // the category failed off the render thread: the rest of it goes to the client thread
                    deferred.add(new int[]{ci, catId, pos});
                    break;
                }
            }
            out.done(ci);
            stats.readTimes.put(uid, new long[]{System.nanoTime() - c0, count});
        }
        if (!deferred.isEmpty() && clientThread != null) {
            int[] at = {0, deferred.get(0)[2]};
            boolean finished = clientThread.runSliced(() -> {
                long s0 = System.nanoTime();
                while (at[0] < deferred.size() && System.nanoTime() - s0 < SLICE_NANOS) {
                    int[] d = deferred.get(at[0]);
                    if (at[1] >= reader.recipeCount(d[0])) {
                        stats.clientThreadCategories.add(reader.uid(d[0]));
                        out.done(d[0]);
                        at[0]++;
                        at[1] = at[0] < deferred.size() ? deferred.get(at[0])[2] : 0;
                        continue;
                    }
                    RecipeInput in = readChecked(reader, d[0], at[1], d[1], false, stats, hasher, out, phase);
                    if (in != null) {
                        positions[builder.add(in)] = at[1];
                    }
                    at[1]++;
                }
                stats.clientThreadNanos += System.nanoTime() - s0;
                return at[0] >= deferred.size();
            }, cancelled);
            if (!finished) {
                return null;
            }
        }
        sourcePositions = java.util.Arrays.copyOf(positions, builder.recipeCount());
        long t1 = System.nanoTime();
        RecipeIndex index = builder.build(BuiltInRegistries.ITEM.size());
        stats.extractNanos = t1 - t0;
        stats.buildNanos = System.nanoTime() - t1;
        return index;
    }

    /**
     * Index thread: reads the categories {@code which} marks again and returns only their output hashes (the
     * recipes are dropped, there is no second index); null if cancelled meanwhile. Categories in
     * {@code clientThreadUids}, and those that fail off the render thread, are read on the client thread in
     * slices, as in {@link #run}. Recipes that throw are counted in {@code failures}, not in {@link #stats}.
     * Needs an {@link #outputHasher}.
     */
    public @Nullable OutputHashes verify(Reader reader, Set<String> clientThreadUids, boolean[] which, BooleanSupplier cancelled,
                                         @Nullable RecipeSnapshot.ClientThread clientThread, ExtractionStats failures,
                                         BuildProgress.@Nullable Phase phase) {
        OutputHasher hasher = outputHasher;
        if (hasher == null) {
            throw new IllegalStateException("verify needs an output hasher");
        }
        OutputHashes out = new OutputHashes(reader.categoryCount());
        boolean offThread = clientThread != null;
        List<int[]> deferred = new ArrayList<>();
        for (int ci = 0; ci < reader.categoryCount(); ci++) {
            if (!which[ci]) {
                continue;
            }
            if (offThread && clientThreadUids.contains(reader.uid(ci))) {
                deferred.add(new int[]{ci, 0});
                continue;
            }
            int count = reader.recipeCount(ci);
            long c0 = System.nanoTime();
            for (int pos = 0; pos < count; pos++) {
                if ((pos & 1023) == 0 && cancelled.getAsBoolean()) {
                    return null;
                }
                try {
                    readChecked(reader, ci, pos, 0, offThread, failures, hasher, out, phase);
                } catch (NeedsClientThread e) {
                    deferred.add(new int[]{ci, pos});
                    break;
                }
            }
            out.done(ci);
            failures.readTimes.put(reader.uid(ci), new long[]{System.nanoTime() - c0, count});
        }
        if (!deferred.isEmpty() && clientThread != null) {
            int[] at = {0, deferred.get(0)[1]};
            boolean finished = clientThread.runSliced(() -> {
                long s0 = System.nanoTime();
                while (at[0] < deferred.size() && System.nanoTime() - s0 < SLICE_NANOS) {
                    int[] d = deferred.get(at[0]);
                    if (at[1] >= reader.recipeCount(d[0])) {
                        out.done(d[0]);
                        at[0]++;
                        at[1] = at[0] < deferred.size() ? deferred.get(at[0])[1] : 0;
                        continue;
                    }
                    readChecked(reader, d[0], at[1], 0, false, failures, hasher, out, phase);
                    at[1]++;
                }
                failures.clientThreadNanos += System.nanoTime() - s0;
                return at[0] >= deferred.size();
            }, cancelled);
            if (!finished) {
                return null;
            }
        }
        return out;
    }

    /**
     * Reads one recipe and adds it to the output hash of its category; null if it is left out (it threw, which
     * is counted in {@code st}, or it describes nothing usable). Throws {@link NeedsClientThread} like the reader.
     */
    private @Nullable RecipeInput readChecked(Reader reader, int ci, int pos, int catId, boolean offThread, ExtractionStats st,
                                               @Nullable OutputHasher hasher, OutputHashes out, BuildProgress.@Nullable Phase phase) {
        RecipeInput in;
        try {
            in = reader.read(ci, pos, catId, offThread);
        } catch (NeedsClientThread e) {
            throw e;
        } catch (RuntimeException | LinkageError e) {
            st.fail(reader.describe(ci, pos), reader.uid(ci), pos, e);
            if (hasher != null) {
                out.add(ci, OutputHash.skipped(reader.describe(ci, pos)));
            }
            progress(phase);
            return null;
        }
        if (in == null) {
            st.skipped++;
            if (hasher != null) {
                out.add(ci, OutputHash.skipped(reader.describe(ci, pos)));
            }
        } else if (hasher != null) {
            long element = hasher.element(in);
            out.add(ci, element);
            if (recordDetail && in.key() != null) {
                out.record(ci, in.key(), element, hasher.describe(in));
            }
        }
        progress(phase);
        return in;
    }

    private static void progress(BuildProgress.@Nullable Phase phase) {
        if (phase != null) {
            phase.add(1);
        }
    }
}
