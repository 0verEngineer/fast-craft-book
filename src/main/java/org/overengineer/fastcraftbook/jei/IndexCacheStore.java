package org.overengineer.fastcraftbook.jei;

import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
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

    private IndexCacheStore() {
    }

    private static Path dir() {
        return FMLPaths.GAMEDIR.get().resolve("fastcraftbook").resolve("cache");
    }

    /** Background thread. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static String key(List<JeiRecipeExtractor.CategoryRecipes> snapshot, String language, boolean includeHidden) {
        Hasher md = new Hasher();
        update(md, "fcb-cache-1|" + SharedConstants.getCurrentVersion().getName() + "|" + language + "|" + includeHidden);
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
     * Fast 128-bit string hash (two independent 64-bit multiplicative lanes). Good enough for a
     * cache key: a collision would at worst load a stale index once.
     */
    private static final class Hasher {
        private long a = 0xcbf29ce484222325L;
        private long b = 0x84222325cbf29ce4L;

        void add(String s) {
            long x = a;
            long y = b;
            for (int i = 0, n = s.length(); i < n; i++) {
                char c = s.charAt(i);
                x = (x ^ c) * 0x100000001b3L;
                y = (y ^ c) * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
            }
            // separator so that ("ab","c") and ("a","bc") differ
            a = (x ^ 0xFF) * 0x100000001b3L;
            b = Long.rotateLeft(y, 17) ^ (s.length() * 0xC2B2AE3D27D4EB4FL);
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
                        ItemStack stack = ItemStack.parseOptional(registries, list.getCompound(i));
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
            for (ItemStack s : variants.stacksInOrder()) {
                list.add(s.save(registries));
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
