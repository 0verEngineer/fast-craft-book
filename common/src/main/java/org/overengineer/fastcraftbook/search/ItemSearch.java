package org.overengineer.fastcraftbook.search;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.ModNameProvider;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.SearchEngine;
import org.overengineer.fastcraftbook.query.SearchQuery.Field;
import org.overengineer.fastcraftbook.query.SearchQuery.Mode;
import org.overengineer.fastcraftbook.query.SearchQuery.Syntax;
import org.overengineer.fastcraftbook.ui.CreativeTabFilter;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The game side of the search: which items a tag, tooltip, id or creative tab text matches, and
 * mod names. Results are cached per text until the index changes.
 *
 * <p>Tooltips only exist on the client thread (mods add lines through events), so they are read
 * once for every item, in slices of {@link #SLICE_NANOS} per client tick, the first time a search
 * needs them; until then a tooltip term matches nothing and {@link #tooltipProgress()} tells the
 * book to say so. Items are read with their default stack, like JEI does.
 */
public final class ItemSearch implements SearchEngine.ItemLookup, SearchEngine.ModLookup {
    private static final long SLICE_NANOS = 3_000_000L;
    private static final int CACHE_LIMIT = 256;

    private final Map<String, long[]> cache = new HashMap<>();
    private final Map<String, String> modNames = new HashMap<>();
    private @Nullable String[] ids;

    // tooltips, by item id: null = not requested, building while next < length
    private String @Nullable [] tooltips;
    private int next;
    private int failed;
    private long buildNanos;
    private @Nullable Runnable onTooltipsReady;

    public void onTooltipsReady(Runnable r) {
        this.onTooltipsReady = r;
    }

    /** New index, language change or logout. */
    public void clear() {
        cache.clear();
        modNames.clear();
        ids = null;
        tooltips = null;
        next = 0;
        failed = 0;
        buildNanos = 0;
    }

    @Override
    public long @Nullable [] items(Field field, String text) {
        String key = field.ordinal() + ":" + text;
        long[] cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        long[] bits = switch (field) {
            case TAG -> TagQuery.itemsWithTagMatching(text);
            case ID -> byId(text);
            case TAB -> byTab(text);
            case TOOLTIP -> byTooltip(text);
            case MOD -> null;
        };
        if (bits != null) {
            if (cache.size() >= CACHE_LIMIT) {
                cache.clear();
            }
            cache.put(key, bits);
        }
        return bits;
    }

    @Override
    public boolean matches(String modId, String text) {
        String name = modNames.computeIfAbsent(modId, ns -> ModNameProvider.name(ns).toLowerCase(Locale.ROOT));
        return name.contains(text);
    }

    private long[] byId(String text) {
        int n = BuiltInRegistries.ITEM.size();
        if (ids == null || ids.length != n) {
            ids = new String[n];
            for (int i = 0; i < n; i++) {
                ResourceLocation key = BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(i));
                ids[i] = key.toString();
            }
        }
        long[] bits = RecipeIndex.newBitmap(n);
        for (int i = 0; i < n; i++) {
            if (ids[i].contains(text)) {
                RecipeIndex.setBit(bits, i);
            }
        }
        return bits;
    }

    private static long[] byTab(String text) {
        long[] bits = RecipeIndex.newBitmap(BuiltInRegistries.ITEM.size());
        for (CreativeModeTab tab : CreativeTabFilter.tabs()) {
            if (tab.getDisplayName().getString().toLowerCase(Locale.ROOT).contains(text)) {
                long[] items = CreativeTabFilter.items(tab);
                for (int i = 0; i < Math.min(items.length, bits.length); i++) {
                    bits[i] |= items[i];
                }
            }
        }
        return bits;
    }

    private long @Nullable [] byTooltip(String text) {
        String[] t = tooltips;
        if (t == null) {
            tooltips = new String[BuiltInRegistries.ITEM.size()];
            next = 0;
            return null; // read from the next tick on
        }
        if (next < t.length) {
            return null;
        }
        long[] bits = RecipeIndex.newBitmap(t.length);
        for (int i = 0; i < t.length; i++) {
            if (t[i] != null && t[i].contains(text)) {
                RecipeIndex.setBit(bits, i);
            }
        }
        return bits;
    }

    /** Progress of reading the tooltips in [0, 1), or -1 if they are not being read. */
    public float tooltipProgress() {
        String[] t = tooltips;
        return t == null || next >= t.length ? -1 : (float) next / t.length;
    }

    /** Client tick: reads tooltips for at most {@link #SLICE_NANOS}. */
    public void tick(Minecraft mc) {
        String[] t = tooltips;
        if (t == null || next >= t.length || mc.level == null) {
            return;
        }
        long t0 = System.nanoTime();
        Item.TooltipContext context = Item.TooltipContext.of(mc.level);
        while (next < t.length && System.nanoTime() - t0 < SLICE_NANOS) {
            int i = next++;
            try {
                ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.byId(i));
                if (stack.isEmpty()) {
                    continue;
                }
                List<Component> lines = stack.getTooltipLines(context, mc.player, TooltipFlag.NORMAL);
                StringBuilder sb = new StringBuilder();
                for (int k = 1; k < lines.size(); k++) { // line 0 is the name, searched anyway
                    String line = ChatFormatting.stripFormatting(lines.get(k).getString());
                    if (line != null && !line.isBlank()) {
                        sb.append(line.toLowerCase(Locale.ROOT)).append('\n');
                    }
                }
                t[i] = sb.isEmpty() ? null : sb.toString();
            } catch (Throwable e) {
                failed++; // a mod's tooltip that throws: the item has no tooltip text then
            }
        }
        buildNanos += System.nanoTime() - t0;
        if (next >= t.length) {
            if (Diagnostics.ENABLED) {
                Diagnostics.LOG.info("[diag] tooltips read: items={} failed={} time={}ms", t.length, failed,
                        Diagnostics.ms(buildNanos));
            }
            if (onTooltipsReady != null) {
                onTooltipsReady.run();
            }
        }
    }

    // ------------------------------------------------------------------ settings

    /** Prefix characters from the config, AUTO following the viewer the index comes from. */
    public static Syntax syntax() {
        return switch (FastCraftBookConfig.enumValue(FastCraftBookConfig.SEARCH_SYNTAX)) {
            case JEI -> Syntax.JEI;
            case REI -> Syntax.REI;
            case AUTO -> {
                var v = BookRuntime.viewer();
                yield v != null && v.id().equals("rei") ? Syntax.REI : Syntax.JEI;
            }
        };
    }

    public static Mode[] modes() {
        Mode[] m = new Mode[Field.values().length];
        m[Field.MOD.ordinal()] = FastCraftBookConfig.enumValue(FastCraftBookConfig.MOD_SEARCH_MODE);
        m[Field.TAG.ordinal()] = FastCraftBookConfig.enumValue(FastCraftBookConfig.TAG_SEARCH_MODE);
        m[Field.TOOLTIP.ordinal()] = FastCraftBookConfig.enumValue(FastCraftBookConfig.TOOLTIP_SEARCH_MODE);
        m[Field.ID.ordinal()] = FastCraftBookConfig.enumValue(FastCraftBookConfig.ID_SEARCH_MODE);
        m[Field.TAB.ordinal()] = FastCraftBookConfig.enumValue(FastCraftBookConfig.TAB_SEARCH_MODE);
        return m;
    }
}
