package org.overengineer.fastcraftbook.devtest;

import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.CategoryHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.viewer.ItemNameHashes;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Pack-test only (Minecraft 1.21.1, copied by patch_copy.py): finer split of the cache key (M27
 * analysis), what the slow recipes are made of, the cost of a stream-codec based content hash and the
 * ItemVariants miss memory (N4).
 */
final class PackDumpExtra {
    private PackDumpExtra() {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static String run(Minecraft mc) {
        RecipeIndex idx = BookRuntime.index();
        var ra = mc.level.registryAccess();
        StringBuilder sb = new StringBuilder(" extra:");
        for (int round = 0; round < 3; round++) {
            int n = BuiltInRegistries.ITEM.size();
            long t0 = System.nanoTime();
            long sum = 0;
            for (int i = 0; i < n; i++) {
                sum += CategoryHashes.hash(BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(i)).toString());
            }
            long t1 = System.nanoTime();
            Language lang = Language.getInstance();
            for (int i = 0; i < n; i++) {
                sum += CategoryHashes.hash(lang.getOrDefault(BuiltInRegistries.ITEM.byId(i).getDescriptionId()));
            }
            long t2 = System.nanoTime();
            List<String> mods = new ArrayList<>(Platform.get().modVersions());
            long t3 = System.nanoTime();
            ItemNameHashes items = new ItemNameHashes();
            long t4 = System.nanoTime();
            long[] tags = new long[2];
            BuiltInRegistries.ITEM.getTags().forEach(pair -> {
                long members = 0;
                for (var holder : pair.getSecond()) {
                    members += CategoryHashes.mix(items.of(holder.value()));
                    tags[1]++;
                }
                tags[0] += members;
            });
            long t5 = System.nanoTime();
            sb.append(String.format(Locale.ROOT, " [round%d itemNames=%.1f translatedNames=%.1f modVersions=%.1f (%d mods) "
                            + "ItemNameHashes=%.1f tags=%.1f (%d members) acc=%d]", round, (t1 - t0) / 1e6, (t2 - t1) / 1e6,
                    (t3 - t2) / 1e6, mods.size(), (t4 - t3) / 1e6, (t5 - t4) / 1e6, tags[1], (sum + tags[0]) & 0xff));
        }
        // what the slowest recipes are: per class getItems cost and the ingredient classes
        Map<String, long[]> per = new HashMap<>();
        Map<String, String> sample = new HashMap<>();
        for (int r = 0; r < idx.recipeCount; r++) {
            if (!(idx.recipeHandle[r] instanceof RecipeHolder<?> h)) continue;
            Recipe<?> recipe = h.value();
            String k = recipe.getClass().getName();
            long a = System.nanoTime();
            int stacks = 0;
            String ingClasses = "";
            try {
                for (Ingredient ing : recipe.getIngredients()) {
                    stacks += ing.getItems().length;
                    if (ingClasses.isEmpty() && ing.getCustomIngredient() != null) {
                        ingClasses = ing.getCustomIngredient().getClass().getName();
                    }
                }
            } catch (RuntimeException | LinkageError e) {
                // counted
            }
            long b = System.nanoTime();
            long[] v = per.computeIfAbsent(k, x -> new long[3]);
            v[0] += b - a;
            v[1]++;
            v[2] += stacks;
            if (!ingClasses.isEmpty()) sample.putIfAbsent(k, ingClasses);
        }
        sb.append("; getIngredients+getItems by class (top 6):");
        per.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue()[0], x.getValue()[0])).limit(6)
                .forEach(e -> sb.append(String.format(Locale.ROOT, " {%s n=%d %.1fms stacks=%d customIngredient=%s}", e.getKey(),
                        e.getValue()[1], e.getValue()[0] / 1e6, e.getValue()[2], sample.getOrDefault(e.getKey(), "-"))));
        // stream codec encode of every holder (an alternative content hash: covers every field, no getItems of custom ingredients?)
        for (int round = 0; round < 3; round++) {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(1024), ra);
            CRC32 crc = new CRC32();
            long bytes = 0;
            int ok = 0, failed = 0;
            Map<String, long[]> byClass = new HashMap<>();
            long t0 = System.nanoTime();
            for (int r = 0; r < idx.recipeCount; r++) {
                if (!(idx.recipeHandle[r] instanceof RecipeHolder<?> h)) continue;
                Recipe recipe = h.value();
                long a = System.nanoTime();
                try {
                    buf.clear();
                    ((RecipeSerializer) recipe.getSerializer()).streamCodec().encode(buf, recipe);
                    crc.update(buf.array(), buf.arrayOffset(), buf.readableBytes());
                    bytes += buf.readableBytes();
                    ok++;
                } catch (RuntimeException | LinkageError e) {
                    failed++;
                }
                if (round == 0) {
                    long[] v = byClass.computeIfAbsent(recipe.getClass().getName(), x -> new long[2]);
                    v[0] += System.nanoTime() - a;
                    v[1]++;
                }
            }
            sb.append(String.format(Locale.ROOT, "; streamCodec round%d: %.1fms ok=%d failed=%d bytes=%d crc=%x", round,
                    (System.nanoTime() - t0) / 1e6, ok, failed, bytes, crc.getValue() & 0xff));
            if (round == 0) {
                sb.append(" top:");
                byClass.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue()[0], x.getValue()[0])).limit(5)
                        .forEach(e -> sb.append(String.format(Locale.ROOT, " {%s n=%d %.1fms}", e.getKey(), e.getValue()[1],
                                e.getValue()[0] / 1e6)));
            }
        }
        return sb.toString();
    }

    /** N4: ItemVariants.variantOf over many distinct stacks of items that have undecoded cached variants. */
    @SuppressWarnings("unchecked")
    static String variantMisses() {
        StringBuilder sb = new StringBuilder("variantOf misses:");
        try {
            var variants = BookRuntime.variants();
            Field f = variants.getClass().getDeclaredField("undecoded");
            f.setAccessible(true);
            Map<Integer, Integer> undecoded = (Map<Integer, Integer>) f.get(variants);
            List<Item> items = new ArrayList<>();
            for (int id : undecoded.keySet()) {
                items.add(BuiltInRegistries.ITEM.byId(id));
                if (items.size() >= 4) break;
            }
            sb.append(" undecoded items=").append(undecoded.size()).append(" using ").append(items);
            if (items.isEmpty()) {
                return sb.append(" none (no cache load)").toString();
            }
            for (int n : new int[]{2000, 3500, 6000, 12000}) {
                List<ItemStack> stacks = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    ItemStack s = new ItemStack(items.get(i % items.size()));
                    s.set(DataComponents.CUSTOM_NAME, Component.literal("m27 " + n + " #" + i));
                    stacks.add(s);
                }
                sb.append(String.format(Locale.ROOT, " [n=%d", n));
                for (int pass = 0; pass < 4; pass++) {
                    long t0 = System.nanoTime();
                    int hit = 0;
                    for (ItemStack s : stacks) {
                        if (variants.variantOf(s) >= 0) hit++;
                    }
                    sb.append(String.format(Locale.ROOT, " pass%d=%.1fms", pass, (System.nanoTime() - t0) / 1e6));
                }
                sb.append(']');
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            sb.append(" failed: ").append(e);
        }
        return sb.toString();
    }
}
