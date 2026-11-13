package org.overengineer.fastcraftbook.jei;

import mezz.jei.api.recipe.category.IRecipeCategory;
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
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.IndexDiskCache;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Disk cache of the index (plan, phase 1): {@code <game dir>/fastcraftbook/cache/<key>.bin}.
 *
 * <p>Key = hash over the format, game version, language (search names are localized), the item
 * registry, all mod versions and, per JEI category, every recipe's registry name in JEI's
 * order. A mismatch simply means a rebuild. Recipes are mapped back to the current JEI objects
 * by their position in the snapshot, which is valid because the key covers that order.
 */
public final class IndexCacheStore {
    private static final int KEEP_FILES = 4;
    /** Marks a variant that could not be serialized. */
    private static final String UNSAVED = "fcb:unsaved";

    private IndexCacheStore() {
    }

    private static Path dir() {
        return FMLPaths.GAMEDIR.get().resolve("fastcraftbook").resolve("cache");
    }

    /** Background thread. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static String key(List<JeiRecipeExtractor.CategoryRecipes> snapshot, String language, boolean includeHidden) {
        Hasher md = new Hasher();
        update(md, "fcb-cache-2|" + SharedConstants.getCurrentVersion().getName() + "|" + language + "|" + includeHidden);
        // numeric item ids are part of the cached data: hash the registry in id order
        int items = BuiltInRegistries.ITEM.size();
        update(md, "items:" + items);
        for (int i = 0; i < items; i++) {
            update(md, BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(i)));
        }
        ModList.get().getMods().stream()
                .map(m -> m.getModId() + "@" + m.getVersion())
                .sorted()
                .forEach(s -> update(md, s));
        for (JeiRecipeExtractor.CategoryRecipes cr : snapshot) {
            IRecipeCategory category = cr.category();
            update(md, "cat:" + category.getRecipeType().getUid() + "#" + cr.recipes().size());
            int pos = 0;
            for (Object recipe : cr.recipes()) {
                ResourceLocation name = null;
                try {
                    name = category.getRegistryName(recipe);
                } catch (RuntimeException ignored) {
                    // synthetic recipe without a name
                }
                if (name != null) {
                    update(md, name);
                } else {
                    // unnamed recipes are identified by position and class only
                    update(md, "#" + pos + ":" + recipe.getClass().getName());
                }
                pos++;
            }
        }
        return md.hex();
    }

    private static void update(Hasher md, String s) {
        md.add(s);
    }

    private static void update(Hasher md, ResourceLocation id) {
        md.add(id.getNamespace());
        md.add(id.getPath());
    }

    /**
     * Order-dependent 128-bit hash over a sequence of strings. Each string contributes its
     * {@link String#hashCode()} (cached by the JVM, recipe ids are hashed anyway by JEI and the
     * registries) and its length, so a key costs a few nanoseconds per recipe instead of a pass
     * over every character. A stale key needs a rename to an equally long id with the same 32-bit
     * hash at the same position; even then the result is one wrong cache load until the next
     * change, and recipes are still mapped by category and position.
     */
    private static final class Hasher {
        private long a = 0xcbf29ce484222325L;
        private long b = 0x84222325cbf29ce4L;

        void add(String s) {
            long v = (s.hashCode() & 0xFFFFFFFFL) | ((long) s.length() << 32);
            a = (a ^ v) * 0x9E3779B97F4A7C15L;
            a ^= a >>> 29;
            b = Long.rotateLeft(b ^ (v * 0xC2B2AE3D27D4EB4FL), 23) * 0x165667B19E3779F9L + 0x632BE59BD9B4E019L;
        }

        String hex() {
            return String.format("%016x%016x", a, b);
        }
    }

    public record Cached(RecipeIndex index, ItemVariants variants) {
    }

    /** Background thread. Returns null on a miss or any problem. */
    public static @Nullable Cached load(String key, List<JeiRecipeExtractor.CategoryRecipes> snapshot,
                                        HolderLookup.Provider registries) {
        Path file = dir().resolve(key + ".bin");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        List<ItemStack> variantStacks = new ArrayList<>();
        int[][] positions = new int[1][];
        try (InputStream in = Files.newInputStream(file)) {
            IndexDiskCache.Loaded loaded = IndexDiskCache.read(in, key, (recipes, categories, extra) -> {
                try {
                    DataInputStream data = new DataInputStream(new ByteArrayInputStream(extra));
                    int n = data.readInt();
                    if (n != recipes.length || categories.length != snapshot.size()) {
                        return false;
                    }
                    positions[0] = new int[n];
                    for (int i = 0; i < n; i++) {
                        positions[0][i] = data.readInt();
                    }
                    CompoundTag tag = NbtIo.read(data, NbtAccounter.unlimitedHeap());
                    ListTag list = tag.getList("variants", Tag.TAG_COMPOUND);
                    for (int i = 0; i < list.size(); i++) {
                        CompoundTag entry = list.getCompound(i);
                        if (entry.contains(UNSAVED)) {
                            variantStacks.add(ItemStack.EMPTY);
                            continue;
                        }
                        ItemStack stack = ItemStack.parseOptional(registries, entry);
                        if (stack.isEmpty()) {
                            return false; // an item vanished
                        }
                        variantStacks.add(stack);
                    }
                    for (int c = 0; c < categories.length; c++) {
                        categories[c] = snapshot.get(c).category();
                    }
                    return true;
                } catch (IOException | RuntimeException e) {
                    return false;
                }
            });
            if (loaded == null) {
                return null;
            }
            RecipeIndex idx = loaded.index();
            for (int c = 0; c < idx.categoryCount(); c++) {
                if (!snapshot.get(c).category().getRecipeType().getUid().toString().equals(idx.categoryUid[c])) {
                    return null;
                }
            }
            for (int r = 0; r < idx.recipeCount; r++) {
                idx.recipeHandle[r] = snapshot.get(idx.recipeCategoryId[r]).recipes().get(positions[0][r]);
            }
            return new Cached(idx, ItemVariants.restore(variantStacks));
        } catch (IOException | RuntimeException e) {
            if (Diagnostics.ENABLED) {
                Diagnostics.LOG.warn("[diag] index cache unreadable, rebuilding", e);
            }
            return null;
        }
    }

    /** Background thread. Failures are ignored (the cache is an optimization). */
    public static void save(String key, RecipeIndex index, int[] sourcePositions, ItemVariants variants,
                            HolderLookup.Provider registries) {
        try {
            Path dir = dir();
            Files.createDirectories(dir);
            ByteArrayOutputStream extraBytes = new ByteArrayOutputStream();
            DataOutputStream extra = new DataOutputStream(extraBytes);
            extra.writeInt(sourcePositions.length);
            for (int p : sourcePositions) {
                extra.writeInt(p);
            }
            ListTag list = new ListTag();
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            int unsaved = 0;
            String firstUnsaved = null;
            for (ItemStack s : variants.stacksInOrder()) {
                Tag encoded;
                try {
                    // encodeStart instead of ItemStack.save: no error log, no exception
                    encoded = ItemStack.CODEC.encodeStart(ops, s).result().orElse(null);
                } catch (RuntimeException e) {
                    encoded = null;
                }
                if (encoded == null) {
                    // e.g. an enchanted book built by a mod with a direct (unregistered) enchantment
                    // holder: it cannot be written by name. Keep its id reserved; such a variant can
                    // never match a stack from the server anyway, whose holders are registry references.
                    CompoundTag placeholder = new CompoundTag();
                    placeholder.putString(UNSAVED, BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
                    encoded = placeholder;
                    if (unsaved++ == 0) {
                        firstUnsaved = s.toString() + " " + s.getComponentsPatch();
                    }
                }
                list.add(encoded);
            }
            if (unsaved > 0 && Diagnostics.ENABLED) {
                Diagnostics.LOG.warn("[diag] index cache: {} item variant(s) not serializable, kept as placeholders "
                        + "(first: {})", unsaved, firstUnsaved);
            }
            CompoundTag tag = new CompoundTag();
            tag.put("variants", list);
            NbtIo.write(tag, extra);
            extra.flush();

            Path tmp = dir.resolve(key + ".tmp");
            try (OutputStream out = Files.newOutputStream(tmp)) {
                IndexDiskCache.write(out, key, index, extraBytes.toByteArray());
            }
            Files.move(tmp, dir.resolve(key + ".bin"), StandardCopyOption.REPLACE_EXISTING);
            prune(dir);
        } catch (IOException | RuntimeException e) {
            if (Diagnostics.ENABLED) {
                Diagnostics.LOG.warn("[diag] could not write index cache", e);
            }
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
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
