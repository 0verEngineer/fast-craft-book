package org.overengineer.fastcraftbook.viewer;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import org.overengineer.fastcraftbook.platform.Platform;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.CachedRecipes;
import org.overengineer.fastcraftbook.index.CategoryHashes;
import org.overengineer.fastcraftbook.index.IndexDiskCache;
import org.overengineer.fastcraftbook.index.OutputHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;

/**
 * Disk cache of the index: {@code <game dir>/fastcraftbook/cache/<key>.bin}, one file per global
 * key, reused per category.
 *
 * <p>Global key ({@link #key}): format, loader, game version, language (search names are
 * localized) and the item names as translated now (a resource pack can change them), includeHidden, the
 * recipe viewer, the set of item names, all mod versions and the
 * contents of every item tag. A change there means a full rebuild.
 *
 * <p>Per category the file also stores the output hash ({@link org.overengineer.fastcraftbook.index.OutputHash}): what
 * the extraction delivered. A load does not compare it; the background check after the load does.
 *
 * <p>Per category the file stores the hash of {@link RecipeSnapshot#hashCategories} (recipe
 * names and, for recipe-manager recipes, ingredients and result, since KubeJS replaceInput or a
 * datapack keeps the id but changes the content; order-independent). On load, categories whose
 * hash still matches are taken from the file ({@link CachedRecipes}), changed and new ones are
 * read from the viewer, removed ones are dropped. Items are stored by registry name and mapped to
 * the current numeric ids on load (numeric ids change between starts in some packs); a category
 * that refers to an item that no longer exists is read again.
 */
public final class IndexCacheStore {
    private static final int KEEP_FILES = 4;
    /** Marks a variant that could not be serialized. */
    private static final String UNSAVED = "fcb:unsaved";
    private static final int EXTRA_FORMAT = 4;
    /** Upper bound for the item registry size read from a file. */
    private static final int MAX_ITEM_IDS = 1 << 22;
    /** A temp file this old is left over from a crashed write. */
    private static final long STALE_TMP_MILLIS = 10 * 60 * 1000L;
    /** In-game test: a category uid that looks changed to the next builds. */
    public static volatile @Nullable String debugStaleCategory;

    private IndexCacheStore() {
    }

    private static Path dir() {
        return Platform.get().gameDir().resolve("fastcraftbook").resolve("cache");
    }

    /** Background thread: the global part of the key (everything not covered per category). */
    public static String key(String viewer, String language, boolean includeHidden, ItemNameHashes items) {
        Hasher md = new Hasher();
        md.add("fcb-cache-11|" + Platform.get().loader() + "|" + SharedConstants.getCurrentVersion().getName() + "|" + language
                + "|" + includeHidden + "|" + viewer);
        // items by name, order-independent: numeric ids may change between starts
        md.addLong(items.setHash());
        md.addLong(items.size());
        md.addLong(items.translationHash());
        Platform.get().modVersions().stream()
                .sorted()
                .forEach(md::add);
        // tag contents by item name, order-independent (the registry's tag map has no fixed order)
        long[] tags = new long[2];
        BuiltInRegistries.ITEM.getTags().forEach(pair -> {
            long members = 0;
            for (var holder : pair.getSecond()) {
                members += CategoryHashes.mix(items.of(holder.value()));
            }
            tags[0] += CategoryHashes.mix(CategoryHashes.hash(pair.getFirst().location().toString()) * 31 + members);
            tags[1]++;
        });
        md.addLong(tags[0]);
        md.addLong(tags[1]);
        return md.hex();
    }

    /** Ingredients (items by name and counts, tags already resolved) and result of a recipe. Never throws. */
    public static long contentHash(Recipe<?> recipe, HolderLookup.Provider registries, ItemNameHashes items) {
        return contentHash(recipe, registries, items, null);
    }

    /** As above; slow {@code getItems()} calls go through {@code memo} (shared with the extraction of the same build). */
    public static long contentHash(Recipe<?> recipe, HolderLookup.Provider registries, ItemNameHashes items,
                                   @Nullable IngredientMemo memo) {
        long h = 0;
        try {
            for (Ingredient ing : memo == null ? recipe.getIngredients() : memo.ingredients(recipe)) {
                long slot = 7;
                for (ItemStack s : memo == null ? ing.getItems() : memo.items(ing)) {
                    slot += CategoryHashes.mix(items.of(s.getItem()) * 64 + s.getCount());
                }
                h = h * 31 + slot;
            }
            ItemStack result = recipe.getResultItem(registries);
            h = h * 31 + items.of(result.getItem()) * 128 + result.getCount();
        } catch (RuntimeException | LinkageError e) {
            h = h * 31 + 1; // a recipe that throws here is skipped or read another way; its name still counts
            if (memo != null) {
                memo.hashFailed(recipe.getClass().getName() + " (" + e + ")");
            }
        }
        return h;
    }

    /**
     * Order-dependent 128-bit hash over a sequence of strings. Each string contributes its
     * {@link String#hashCode()} and its length.
     */
    public static final class Hasher {
        private long a = 0xcbf29ce484222325L;
        private long b = 0x84222325cbf29ce4L;

        public void add(String s) {
            addLong((s.hashCode() & 0xFFFFFFFFL) | ((long) s.length() << 32));
        }

        public void addLong(long v) {
            a = (a ^ v) * 0x9E3779B97F4A7C15L;
            a ^= a >>> 29;
            b = Long.rotateLeft(b ^ (v * 0xC2B2AE3D27D4EB4FL), 23) * 0x165667B19E3779F9L + 0x632BE59BD9B4E019L;
        }

        String hex() {
            return String.format("%016x%016x", a, b);
        }
    }

    /**
     * A cache file that matched the global key: the recipes of its categories, ready to be taken
     * into a build ({@link #reuse}).
     */
    public static final class Loaded {
        private final CachedRecipes recipes;
        private final Map<String, Integer> categoryByUid = new HashMap<>();
        private final long[] hashA;
        private final long[] hashB;
        private final long[] outA;
        private final long[] outB;
        private final int[] counts;
        /** Time split of the load for the log line. */
        public final long readNanos, parseNanos, remapNanos;

        private Loaded(CachedRecipes recipes, String[] uids, long[] hashA, long[] hashB, long[] outA, long[] outB, int[] counts, long readNanos,
                       long parseNanos, long remapNanos) {
            this.recipes = recipes;
            for (int c = 0; c < uids.length; c++) {
                categoryByUid.put(uids[c], c);
            }
            this.hashA = hashA;
            this.hashB = hashB;
            this.outA = outA;
            this.outB = outB;
            this.counts = counts;
            this.readNanos = readNanos;
            this.parseNanos = parseNanos;
            this.remapNanos = remapNanos;
        }

        /** Takes every category of {@code snapshot} whose hash in {@code current} matches the file. */
        public ExtractionLoop.Reuse reuse(RecipeSnapshot snapshot, CategoryHashes current) {
            return new ExtractionLoop.Reuse() {
                @Override
                public boolean add(int ci, int catId, RecipeIndexBuilder builder, int[] positions) {
                    Integer cc = categoryByUid.get(current.uid(ci));
                    if (cc == null || !current.matches(ci, hashA[cc], hashB[cc], counts[cc])) {
                        return false;
                    }
                    return recipes.addCategory(cc, current.keys(ci), catId, builder, pos -> snapshot.recipeHandle(ci, pos),
                            positions) >= 0;
                }

                @Override
                public long[] output(int ci) {
                    Integer cc = categoryByUid.get(current.uid(ci));
                    return cc == null ? null : new long[]{outA[cc], outB[cc]};
                }
            };
        }

        /**
         * Every category of the file as it was saved, without recipe or category handles: the index the book shows
         * before the viewer is ready. A category with an item that is gone stays empty. Index thread.
         */
        public RecipeIndex provisionalIndex() {
            RecipeIndex cached = recipes.index();
            RecipeIndexBuilder builder = new RecipeIndexBuilder();
            int[] positions = new int[cached.recipeCount];
            for (int cc = 0; cc < cached.categoryCount(); cc++) {
                int catId = builder.category(cached.categoryUid[cc], null);
                recipes.addCategoryAsSaved(cc, catId, builder, positions);
            }
            return builder.build(BuiltInRegistries.ITEM.size());
        }

        /** True if the file holds exactly what the build took from it (nothing read, nothing removed). */
        public boolean coversExactly(ExtractionStats stats) {
            return stats.readCategories.isEmpty() && stats.reusedCategories == categoryByUid.size();
        }
    }

    /** Background thread. Returns null on a miss or any problem. */
    public static @Nullable Loaded load(String key, ItemVariants variants, HolderLookup.Provider registries) {
        Path file = dir().resolve(key + ".bin");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            long t0 = System.nanoTime();
            byte[] bytes = Files.readAllBytes(file);
            long t1 = System.nanoTime();
            IndexDiskCache.Loaded loaded = IndexDiskCache.read(ByteBuffer.wrap(bytes), key, (r, c, e) -> true);
            if (loaded == null) {
                return null;
            }
            RecipeIndex idx = loaded.index();
            DataInputStream data = new DataInputStream(new ByteArrayInputStream(loaded.extra()));
            if (data.readInt() != EXTRA_FORMAT) {
                return null;
            }
            int oldBase = data.readInt();
            // lengths are checked against what is left (a garbage length must not become an OutOfMemoryError)
            if (oldBase < 0 || oldBase > MAX_ITEM_IDS) {
                throw new IllegalStateException("damaged cache file: item id count " + oldBase);
            }
            int[] plain = new int[oldBase];
            Arrays.fill(plain, -1);
            int names = data.readInt();
            if (names < 0 || (long) names * 6 > data.available()) { // an id and a name of at least two bytes each
                throw new IllegalStateException("damaged cache file: name count " + names);
            }
            int[] nameIds = new int[names];
            String[] nameValues = new String[names];
            for (int i = 0; i < names; i++) {
                nameIds[i] = data.readInt();
                nameValues[i] = data.readUTF();
            }
            int cats = data.readInt();
            if (cats != idx.categoryCount()) {
                return null;
            }
            if ((long) cats * 38 > data.available()) { // uid (2+), two hashes, the output hash and a count
                throw new IllegalStateException("damaged cache file: category count " + cats);
            }
            String[] uids = new String[cats];
            long[] hashA = new long[cats];
            long[] hashB = new long[cats];
            long[] outA = new long[cats];
            long[] outB = new long[cats];
            int[] counts = new int[cats];
            for (int c = 0; c < cats; c++) {
                uids[c] = data.readUTF();
                hashA[c] = data.readLong();
                hashB[c] = data.readLong();
                outA[c] = data.readLong();
                outB[c] = data.readLong();
                counts[c] = data.readInt();
                if (!uids[c].equals(idx.categoryUid[c])) {
                    return null;
                }
            }
            int n = data.readInt();
            if (n != idx.recipeCount) {
                return null;
            }
            if ((long) n * 4 > data.available()) {
                throw new IllegalStateException("damaged cache file: recipe count " + n);
            }
            int[] positions = new int[n];
            for (int i = 0; i < n; i++) {
                positions[i] = data.readInt();
            }
            CompoundTag tag = NbtIo.read(data, NbtAccounter.unlimitedHeap());
            ListTag variantTags = tag.getList("variants", Tag.TAG_COMPOUND);
            long t2 = System.nanoTime();
            // item names -> current ids
            for (int i = 0; i < names; i++) {
                ResourceLocation rl = ResourceLocation.tryParse(nameValues[i]);
                if (nameIds[i] >= 0 && nameIds[i] < plain.length && rl != null && BuiltInRegistries.ITEM.containsKey(rl)) {
                    plain[nameIds[i]] = BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(rl));
                }
            }
            long t3 = System.nanoTime();
            // variants are looked up when a category that uses them is taken (CachedRecipes caches
            // the result); they stay in their saved form (ItemVariants)
            variants.useSavedForms(registries.createSerializationContext(NbtOps.INSTANCE));
            IntUnaryOperator remap = old -> {
                if (old < plain.length) {
                    return plain[old];
                }
                int v = old - plain.length;
                if (v >= variantTags.size()) {
                    return -1;
                }
                CompoundTag entry = variantTags.getCompound(v);
                return entry.contains(UNSAVED) ? variants.reserve() : variants.fromCache(entry); // -1: the item is gone
            };
            try {
                Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis())); // kept by prune
            } catch (IOException ignored) {
                // only affects which files prune keeps
            }
            return new Loaded(new CachedRecipes(idx, positions, remap), uids, hashA, hashB, outA, outB, counts, t1 - t0, t2 - t1, t3 - t2);
        } catch (IOException | RuntimeException e) {
            // the file matched the key but cannot be read (damaged): it would fail the same way at every start
            discard(key, "unreadable: " + e);
            return null;
        }
    }

    /**
     * Deletes the cache file of {@code key} that cannot be used (damaged contents, or a build that failed
     * while taking recipes from it), so that the next build starts without it. One warning line.
     */
    public static void discard(String key, String why) {
        try {
            Files.deleteIfExists(dir().resolve(key + ".bin"));
        } catch (IOException e) {
            // still reported below; the next build tries the same file again
        }
        Diagnostics.warn("Index cache file discarded ({}), the index is built without it", why);
    }

    /** Background thread. Failures are ignored (the cache is an optimization). */
    public static void save(String key, RecipeIndex index, int[] sourcePositions, ItemVariants variants, CategoryHashes hashes,
                            OutputHashes outputs,
                            HolderLookup.Provider registries, java.util.function.BooleanSupplier stillCurrent) {
        try {
            Path dir = dir();
            Files.createDirectories(dir);
            ByteArrayOutputStream extraBytes = new ByteArrayOutputStream();
            DataOutputStream extra = new DataOutputStream(extraBytes);
            extra.writeInt(EXTRA_FORMAT);
            // names of the plain item ids the index refers to (variants are written as stacks below)
            int base = variants.firstId();
            extra.writeInt(base);
            boolean[] used = new boolean[base];
            for (int id : index.ingItemValues) {
                if (id >= 0 && id < base) {
                    used[id] = true;
                }
            }
            for (int id : index.recipeResultItem) {
                if (id >= 0 && id < base) {
                    used[id] = true;
                }
            }
            int names = 0;
            for (boolean u : used) {
                names += u ? 1 : 0;
            }
            extra.writeInt(names);
            for (int id = 0; id < base; id++) {
                if (used[id]) {
                    extra.writeInt(id);
                    extra.writeUTF(BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(id)).toString());
                }
            }
            // per category of the index its hash (a category whose uid the snapshot has twice never matches)
            Map<String, Integer> snapshotCategory = new HashMap<>();
            for (int c = 0; c < hashes.size(); c++) {
                snapshotCategory.put(hashes.uid(c), c);
            }
            extra.writeInt(index.categoryCount());
            for (int c = 0; c < index.categoryCount(); c++) {
                Integer sc = snapshotCategory.get(index.categoryUid[c]);
                boolean usable = sc != null && !hashes.duplicate(sc);
                extra.writeUTF(index.categoryUid[c]);
                extra.writeLong(usable ? hashes.hashA(sc) : 0);
                extra.writeLong(usable ? hashes.hashB(sc) : 0);
                boolean hasOutput = usable && outputs.has(sc);
                extra.writeLong(hasOutput ? outputs.hashA(sc) : 0);
                extra.writeLong(hasOutput ? outputs.hashB(sc) : 0);
                extra.writeInt(usable ? hashes.count(sc) : -1);
            }
            extra.writeInt(sourcePositions.length);
            for (int p : sourcePositions) {
                extra.writeInt(p);
            }
            ListTag list = new ListTag();
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            int unsaved = 0;
            String firstUnsaved = null;
            for (ItemVariants.Entry e : variants.entries()) {
                Tag encoded = e.form();
                ItemStack s = e.stack() == null ? ItemStack.EMPTY : e.stack();
                if (encoded == null && !s.isEmpty()) {
                    try {
                        // encodeStart instead of ItemStack.save: no error log, no exception
                        encoded = ItemStack.CODEC.encodeStart(ops, s).result().orElse(null);
                    } catch (RuntimeException ex) {
                        encoded = null;
                    }
                }
                if (encoded == null) {
                    // e.g. an enchanted book built by a mod with a direct (unregistered) enchantment
                    // holder: it cannot be written by name. Keep its id reserved; such a variant can
                    // never match a stack from the server anyway, whose holders are registry references.
                    CompoundTag placeholder = new CompoundTag();
                    placeholder.putString(UNSAVED, BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
                    encoded = placeholder;
                    if (unsaved++ == 0 && !s.isEmpty()) {
                        firstUnsaved = s.toString() + " " + s.getComponentsPatch();
                    }
                }
                list.add(encoded);
            }
            if (unsaved > 0 && Diagnostics.debug()) {
                Diagnostics.debug("index cache: {} item variant(s) not serializable, kept as placeholders "
                        + "(first: {})", unsaved, firstUnsaved);
            }
            CompoundTag tag = new CompoundTag();
            tag.put("variants", list);
            NbtIo.write(tag, extra);
            extra.flush();

            // a name of its own: two builds with the same key must not write one file
            Path tmp = dir.resolve(key + "." + java.util.UUID.randomUUID().toString().substring(0, 8) + ".tmp");
            try (OutputStream out = Files.newOutputStream(tmp)) {
                IndexDiskCache.write(out, key, index, extraBytes.toByteArray());
            }
            if (!stillCurrent.getAsBoolean()) {
                // "regenerate" or a restart came meanwhile: its build must not find this file
                Files.deleteIfExists(tmp);
                return;
            }
            Files.move(tmp, dir.resolve(key + ".bin"), StandardCopyOption.REPLACE_EXISTING);
            prune(dir);
        } catch (IOException | RuntimeException e) {
            if (Diagnostics.debug()) {
                Diagnostics.debug("could not write index cache", e);
            }
        }
    }

    /** True if a cache file of some key exists (the book then expects to load rather than build: progress text only). */
    public static boolean hasFiles() {
        try (Stream<Path> files = Files.list(dir())) {
            return files.anyMatch(p -> p.toString().endsWith(".bin"));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Deletes all cached indexes (settings: regenerate recipe data). */
    public static void clear() {
        Path dir = dir();
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".bin") || f.toString().endsWith(".tmp")).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            Diagnostics.warn("Could not delete the index cache in {}: {}", Diagnostics.path(dir), e.toString());
        }
    }

    private static void prune(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> bins = files.filter(p -> p.toString().endsWith(".bin"))
                    .sorted(Comparator.comparingLong(IndexCacheStore::modified).reversed())
                    .toList();
            for (int i = KEEP_FILES; i < bins.size(); i++) {
                Files.deleteIfExists(bins.get(i));
            }
        }
        try (Stream<Path> files = Files.list(dir)) {
            // temp files of a write that never finished (crash); a recent one may belong to a build running now
            long limit = System.currentTimeMillis() - STALE_TMP_MILLIS;
            for (Path p : files.filter(f -> f.toString().endsWith(".tmp") && modified(f) < limit).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
