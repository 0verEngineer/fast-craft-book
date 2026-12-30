package org.overengineer.fastcraftbook;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client config. Field names follow brbe's {@code BrbeConfig} 1:1 where a counterpart exists
 * (plan section 7), grouped like brbe. Defaults are brbe's defaults.
 *
 * <p>Deliberately not carried over (see CHANGELOG):
 * <ul>
 *   <li>{@code keepCentered} - the host screen is never moved, so there is nothing to keep centered.</li>
 *   <li>{@code expandedRecipeBook} - dead in brbe (forced to false on load); replaced by the
 *       working fullscreen mode.</li>
 *   <li>{@code recipeViewerEnabled}, {@code queryScope}, {@code pageFlipDirection},
 *       {@code recipeViewerRowLimit}, {@code recipeViewerColumnLimit} - the built-in viewer is
 *       replaced by the recipe viewer (JEI, EMI or REI).</li>
 *   <li>{@code hideConfigTips}, {@code hideConfigTitleBand}, {@code hideConfigSideText} - cosmetics
 *       of brbe's own config screen; the loader's config screen is used (on Fabric the one of Forge Config API Port).</li>
 * </ul>
 */
public final class FastCraftBookConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_BOOK;
    public static final ForgeConfigSpec.BooleanValue SETTINGS_BUTTON;
    public static final ForgeConfigSpec.BooleanValue SHOW_ALL_RECIPES_IN_SURVIVAL;
    public static final ForgeConfigSpec.BooleanValue PARTIAL_CRAFTING_ENABLED;
    public static final ForgeConfigSpec.BooleanValue STABLE_ORDER;
    public static final ForgeConfigSpec.BooleanValue PARTIAL_MARKING_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PARTIAL_ONLY_WHEN_CARRYING;
    public static final ForgeConfigSpec.BooleanValue HIDE_INCOMPATIBLE_MARK;
    public static final ForgeConfigSpec.BooleanValue SHOW_MOD_NAME;
    public static final ForgeConfigSpec.BooleanValue SAVE_RECIPE_BOOK_POSITION;
    public static final ForgeConfigSpec.BooleanValue AUTO_FILL_GHOST_RECIPE;
    public static final ForgeConfigSpec.BooleanValue PINYIN_SEARCH;
    public static final ForgeConfigSpec.BooleanValue INCLUDE_HIDDEN_RECIPES;
    public static final ForgeConfigSpec.BooleanValue FAVORITE_STAR;

    public static final ForgeConfigSpec.EnumValue<PanelSide> PANEL_SIDE;
    public static final ForgeConfigSpec.IntValue PANEL_OFFSET_SIDE;
    public static final ForgeConfigSpec.IntValue PANEL_OFFSET_TOP;
    public static final ForgeConfigSpec.IntValue PANEL_OFFSET_BOTTOM;
    public static final ForgeConfigSpec.IntValue PANEL_COLUMNS;

    public static final ForgeConfigSpec.BooleanValue NEW_RECIPES_UNLOCK_ALL;
    public static final ForgeConfigSpec.BooleanValue NEW_RECIPES_ENABLE_BOUNCE;

    public static final ForgeConfigSpec.BooleanValue COUNT_NETWORK_STORAGE;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> MAIN_THREAD_CATEGORIES;
    public static final ForgeConfigSpec.IntValue INTERMEDIATES_DEPTH;
    public static final ForgeConfigSpec.ConfigValue<String> INTERMEDIATES_COLOR;
    public static final ForgeConfigSpec.EnumValue<InstantCraftMode> INSTANT_CRAFT_MODE;
    public static final ForgeConfigSpec.BooleanValue INSTANT_CRAFT_SHOW_BUTTON;
    public static final ForgeConfigSpec.IntValue INSTANT_CRAFT_SHIFT_AMOUNT;
    public static final ForgeConfigSpec.BooleanValue CRAFTABLE_ONLY_ENABLED;
    public static final ForgeConfigSpec.BooleanValue CRAFTABLE_ONLY_SHOW_BUTTON;
    public static final ForgeConfigSpec.BooleanValue CRAFTABLE_ONLY_KEEP_PLACE;

    public static final ForgeConfigSpec.EnumValue<SplitMode> ALTERNATIVE_SPLIT_MODE;
    public static final ForgeConfigSpec.EnumValue<RecipeViewerChoice> RECIPE_VIEWER;
    public static final ForgeConfigSpec.EnumValue<LogLevel> LOG_LEVEL;
    public static final ForgeConfigSpec.BooleanValue CHECK_FOR_UPDATES;
    public static final ForgeConfigSpec.BooleanValue ALTERNATIVE_ON_HOVER;
    public static final ForgeConfigSpec.BooleanValue ALTERNATIVE_MERGE_SAME_RESULT;

    public static final ForgeConfigSpec.BooleanValue SCROLL_AROUND;
    public static final ForgeConfigSpec.IntValue AMOUNT_STEP_CTRL;
    public static final ForgeConfigSpec.IntValue AMOUNT_STEP_SHIFT;

    public static final ForgeConfigSpec.BooleanValue PAGE_ANIMATION_ENABLED;
    public static final ForgeConfigSpec.DoubleValue PAGE_ANIMATION_DURATION;
    public static final ForgeConfigSpec.BooleanValue SCROLL_PAGE_SOUND;
    public static final ForgeConfigSpec.ConfigValue<String> PAGE_FLIP_SOUND;
    public static final ForgeConfigSpec.DoubleValue PAGE_FLIP_VOLUME;

    public static final ForgeConfigSpec.EnumValue<SearchSyntax> SEARCH_SYNTAX;
    public static final ForgeConfigSpec.EnumValue<org.overengineer.fastcraftbook.query.SearchQuery.Mode> MOD_SEARCH_MODE;
    public static final ForgeConfigSpec.EnumValue<org.overengineer.fastcraftbook.query.SearchQuery.Mode> TAG_SEARCH_MODE;
    public static final ForgeConfigSpec.EnumValue<org.overengineer.fastcraftbook.query.SearchQuery.Mode> TOOLTIP_SEARCH_MODE;
    public static final ForgeConfigSpec.EnumValue<org.overengineer.fastcraftbook.query.SearchQuery.Mode> ID_SEARCH_MODE;
    public static final ForgeConfigSpec.EnumValue<org.overengineer.fastcraftbook.query.SearchQuery.Mode> TAB_SEARCH_MODE;
    public static final ForgeConfigSpec.BooleanValue SYNC_VIEWER_SEARCH;
    public static final ForgeConfigSpec.EnumValue<SearchFocus> SEARCH_FOCUS;

    public static final ForgeConfigSpec.BooleanValue RBIP_ENABLE;
    public static final ForgeConfigSpec.BooleanValue RBIP_ENABLE_TAB_PAGE;
    public static final ForgeConfigSpec.BooleanValue RBIP_HIDE_TAB_PAGE_BUTTONS;

    public static final String DEFAULT_PAGE_FLIP_SOUND = "minecraft:item.book.page_turn";

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        ENABLE_BOOK = b.comment("Master switch. When false the book is never shown.")
                .define("enableBook", true);
        SETTINGS_BUTTON = b.comment("Show a settings button in the book header.")
                .define("settingsButton", true);
        SHOW_ALL_RECIPES_IN_SURVIVAL = b.comment("In the player inventory also list recipes that need a 3x3 grid or",
                        "another station. They are marked as incompatible.")
                .define("showAllRecipesInSurvival", false);
        PARTIAL_CRAFTING_ENABLED = b.comment("Sort craftable recipes to the front. The 'craftable only' switch works regardless.")
                .define("partialCraftingEnabled", true);
        STABLE_ORDER = b.comment("While a screen is open, entries keep their place: what becomes craftable is appended to",
                        "the craftable entries, what you can no longer craft stays where it is. Reopening sorts again.",
                        "False: the list is sorted again on every inventory change.")
                .define("stableOrder", true);
        PARTIAL_MARKING_ENABLED = b.comment("Mark recipes for which you have some but not all ingredients.")
                .define("partialMarkingEnabled", true);
        PARTIAL_ONLY_WHEN_CARRYING = b.comment("Only show the partial marking while you carry an item on the cursor,",
                        "and then only for recipes that use the carried item.")
                .define("partialOnlyWhenCarrying", false);
        HIDE_INCOMPATIBLE_MARK = b.comment("Hide the marking of recipes that cannot be crafted at the current station.")
                .define("hideIncompatibleMark", false);
        SHOW_MOD_NAME = b.comment("Show the name of the mod a recipe comes from in its tooltip.",
                        "Mod names can be translated with the key 'jade.modName.<namespace>'.")
                .define("showModName", false);
        SAVE_RECIPE_BOOK_POSITION = b.comment("Remember the last tab and page and restore them when the book opens.")
                .define("saveRecipeBookPosition", true);
        AUTO_FILL_GHOST_RECIPE = b.comment("Show a ghost recipe in the crafting grid while hovering a recipe.")
                .define("autoFillGhostRecipe", true);
        FAVORITE_STAR = b.comment("Show a star in the corner of the entry under the mouse; a click on it adds or removes the",
                        "favorite. The favorite key (A) and a middle click work regardless.")
                .define("favoriteStar", false);
        PINYIN_SEARCH = b.comment("Match Chinese item names by pinyin. Only offered for zh_* languages.")
                .define("pinyinSearch", false);
        RECIPE_VIEWER = b.comment("Recipe viewer the book reads its recipes from. AUTO: JEI if it runs (EMI replaces it when both",
                        "are installed), else EMI, else REI;",
                        "'show recipe' and 'show usages' then open the visible viewer (EMI, else REI, else JEI).",
                        "A specific viewer is used for everything, if it is installed.")
                .defineEnum("recipeViewer", RecipeViewerChoice.AUTO);
        INCLUDE_HIDDEN_RECIPES = b.comment("Include recipes that are hidden in JEI.")
                .define("includeHiddenRecipes", true);
        COUNT_NETWORK_STORAGE = b.comment("In AE2, Refined Storage and Mekanism QIO terminals with a crafting grid, also count the items",
                        "stored in the network (they are taken from there when you click a recipe).")
                .define("countNetworkStorage", true);
        MAIN_THREAD_CATEGORIES = b.comment("JEI recipe categories (uid, e.g. 'somemod:some_category') whose recipe layouts are read",
                        "on the client thread in small slices instead of the background thread. Categories that fail",
                        "in the background are moved there automatically; list known problem cases here.")
                .defineListAllowEmpty(java.util.List.of("mainThreadCategories"), java.util.List::of, o -> o instanceof String);
        LOG_LEVEL = b.comment("NORMAL: one line per index build in latest.log, plus warnings. DEBUG: also aggregated timings,",
                        "the recipe viewer choice, station resolution, transfer and crafting aborts, storage adapters and",
                        "config changes. TRACE: also lines per category, screen and transfer (throttled). DEBUG and TRACE",
                        "lines go only into logs/fastcraftbook-debug.log. Takes effect immediately.")
                .defineEnum("logLevel", LogLevel.NORMAL);
        CHECK_FOR_UPDATES = b.comment("Once per game start, ask GitHub's release list (api.github.com) whether there is a newer",
                        "version for this Minecraft version and loader, and say so in the chat with a link. A beta is",
                        "offered newer betas and full releases, a full release only newer full releases.",
                        "False: no request and no message.")
                .define("checkForUpdates", true);

        b.push("panel");
        PANEL_SIDE = b.comment("Screen edge the book panel is attached to (JEI usually sits on the right).")
                .defineEnum("side", PanelSide.LEFT);
        PANEL_OFFSET_SIDE = b.comment("Distance from the screen edge the panel is attached to, in GUI pixels.")
                .defineInRange("offsetSide", 64, 0, 1000);
        PANEL_OFFSET_TOP = b.comment("Distance from the top of the screen in GUI pixels.")
                .defineInRange("offsetTop", 64, 0, 1000);
        PANEL_OFFSET_BOTTOM = b.comment("Distance from the bottom of the screen in GUI pixels.")
                .defineInRange("offsetBottom", 32, 0, 1000);
        PANEL_COLUMNS = b.comment("Number of recipe columns in the side panel.")
                .defineInRange("columns", 5, 2, 12);
        b.pop();

        b.push("newRecipes");
        NEW_RECIPES_UNLOCK_ALL = b.comment("Show recipes that are not unlocked yet (client side only).")
                .define("unlockAll", true);
        NEW_RECIPES_ENABLE_BOUNCE = b.comment("Let newly unlocked recipes bounce until they have been seen.")
                .define("enableBounce", false);
        b.pop();

        b.push("instantCraft");
        INSTANT_CRAFT_MODE = b.comment("State of the instant craft switch at the bottom of the book (click: next state).",
                        "OFF: a click only puts the recipe into the crafting grid; for a recipe that needs intermediates",
                        "it puts the first missing intermediate's recipe there, and nothing is crafted for you.",
                        "INTERMEDIATES: the intermediates are crafted for you, the recipe itself is only put into the grid.",
                        "INSTANT: a click crafts everything, the recipe too, and moves the result into your inventory.",
                        "An older 'enabled = true' in this section becomes INSTANT.")
                .translation("fastcraftbook.configuration.instantCraft.mode")
                .defineEnum("mode", InstantCraftMode.OFF);
        INSTANT_CRAFT_SHOW_BUTTON = b.comment("Show the instant craft switch at all.")
                .translation("fastcraftbook.configuration.instantCraft.showButton")
                .define("showButton", true);
        INSTANT_CRAFT_SHIFT_AMOUNT = b.comment("How many items Shift + click on a recipe crafts at most with instant craft (64 = one stack, 64 planks",
                        "are 16 crafts; always at least one craft). Also limits how many the intermediates are crafted for.",
                        "0: as many as fit into the grid at once, in storage terminals as many as the mod's own shift click makes.")
                .translation("fastcraftbook.configuration.instantCraft.shiftAmount")
                .defineInRange("shiftAmount", 64, 0, 2304);
        b.pop();

        b.push("intermediates");
        INTERMEDIATES_DEPTH = b.comment("Also list recipes whose missing ingredients can be crafted at the same station first,",
                        "up to this many levels deep (logs -> planks -> sticks is 2 levels). A click crafts the",
                        "intermediates and then the recipe. 0 switches it off.")
                .defineInRange("depth", 2, 0, 4);
        INTERMEDIATES_COLOR = b.comment("Border color of recipes that are craftable via intermediates, as #RRGGBB.")
                .define("color", "#B07CFF", o -> o instanceof String str && str.matches("#[0-9a-fA-F]{6}"));
        b.pop();

        b.push("craftableOnly");
        CRAFTABLE_ONLY_ENABLED = b.comment("State of the 'craftable only' switch next to the instant craft switch.",
                        "When on, the book lists only recipes you can craft right now at this station.")
                .translation("fastcraftbook.configuration.craftableOnly.enabled")
                .define("enabled", false);
        CRAFTABLE_ONLY_SHOW_BUTTON = b.comment("Show the 'craftable only' switch at all.")
                .translation("fastcraftbook.configuration.craftableOnly.showButton")
                .define("showButton", true);
        CRAFTABLE_ONLY_KEEP_PLACE = b.comment("With 'craftable only' on: entries that stop being craftable while the screen is open stay",
                        "where they are, marked as not craftable, instead of dropping out and letting the following ones move up.",
                        "Reopening the screen or the Sort button applies the filter fully again. Needs stableOrder.")
                .translation("fastcraftbook.configuration.craftableOnly.keepPlace")
                .define("keepPlace", true);
        b.pop();

        b.push("alternativeRecipes");
        ALTERNATIVE_SPLIT_MODE = b.comment("FULL: every recipe gets its own button.",
                        "SELECTIVE: recipes with the same result are grouped, craftable ones are split out of mixed groups.",
                        "OFF: recipes with the same result are always grouped.")
                .defineEnum("splitMode", SplitMode.SELECTIVE);
        ALTERNATIVE_ON_HOVER = b.comment("Expand a group when hovering it instead of on click.")
                .define("onHover", true);
        ALTERNATIVE_MERGE_SAME_RESULT = b.comment("Merge recipes with the same result (item + components) across categories.",
                        "FULL split mode takes precedence.")
                .define("mergeSameResult", false);
        b.pop();

        b.push("scrolling");
        SCROLL_AROUND = b.comment("Wrap around from the last page to the first and vice versa.")
                .define("scrollAround", false);
        AMOUNT_STEP_CTRL = b.comment("Ctrl + mouse wheel over a recipe you can craft sets how many items a click on it crafts: up is more, down is",
                        "less, by this many items per step (always at least one craft). 0: the wheel turns the pages then too.")
                .defineInRange("amountStepCtrl", 1, 0, 2304);
        AMOUNT_STEP_SHIFT = b.comment("The same for Shift + mouse wheel.")
                .defineInRange("amountStepShift", 16, 0, 2304);
        b.pop();

        b.push("pageAnimation");
        PAGE_ANIMATION_ENABLED = b.define("pageAnimationEnabled", true);
        PAGE_ANIMATION_DURATION = b.comment("Duration in seconds.")
                .defineInRange("pageAnimationDuration", 0.5, 0.0, 5.0);
        SCROLL_PAGE_SOUND = b.comment("Play a sound when flipping pages with the mouse wheel.")
                .define("scrollPageSound", true);
        PAGE_FLIP_SOUND = b.comment("Sound event id, see '/fastcraftbook set pagesound <id>'.")
                .define("pageFlipSound", DEFAULT_PAGE_FLIP_SOUND);
        PAGE_FLIP_VOLUME = b.comment("1.0 = native volume.")
                .defineInRange("pageFlipVolume", 1.0, 0.0, 4.0);
        b.pop();

        b.push("search");
        SEARCH_SYNTAX = b.comment("Prefix characters of the search. AUTO: those of the recipe viewer the book reads from",
                        "(JEI and EMI: # tag, $ tooltip; REI: $ tag, # tooltip). JEI or REI: always those.")
                .defineEnum("searchSyntax", SearchSyntax.AUTO);
        String modes = "ENABLED: a word without prefix is searched there too. REQUIRE_PREFIX: only with the prefix. DISABLED: the prefix is a normal character.";
        MOD_SEARCH_MODE = b.comment("Mod name and id (prefix @). " + modes)
                .defineEnum("modSearchMode", org.overengineer.fastcraftbook.query.SearchQuery.Mode.REQUIRE_PREFIX);
        TAG_SEARCH_MODE = b.comment("Item tags (prefix # with JEI and EMI, $ with REI). " + modes)
                .defineEnum("tagSearchMode", org.overengineer.fastcraftbook.query.SearchQuery.Mode.REQUIRE_PREFIX);
        TOOLTIP_SEARCH_MODE = b.comment("Item tooltips (prefix $ with JEI and EMI, # with REI). They are read once, in small steps,",
                        "the first time they are searched. " + modes)
                .defineEnum("tooltipSearchMode", org.overengineer.fastcraftbook.query.SearchQuery.Mode.REQUIRE_PREFIX);
        ID_SEARCH_MODE = b.comment("Item id such as minecraft:stick (prefix &). " + modes)
                .defineEnum("idSearchMode", org.overengineer.fastcraftbook.query.SearchQuery.Mode.DISABLED);
        TAB_SEARCH_MODE = b.comment("Creative tab name (prefix %). " + modes)
                .defineEnum("creativeTabSearchMode", org.overengineer.fastcraftbook.query.SearchQuery.Mode.DISABLED);
        SYNC_VIEWER_SEARCH = b.comment("Share the search text with the recipe viewer's search field (JEI, EMI or REI), both ways.")
                .define("syncViewerSearch", false);
        SEARCH_FOCUS = b.comment("What the search key (Ctrl+F, rebindable) does. BOTH: the book's field gets the focus and the key also reaches",
                        "the recipe viewer, which focuses its own field; the text typed is passed on to the viewer's field while you type. BOOK: only",
                        "the book's field. VIEWER: the book ignores the key.")
                .defineEnum("searchFocus", SearchFocus.BOTH);
        b.pop();

        b.push("rbip");
        RBIP_ENABLE = b.comment("'Recipe Book Is Pain': filter the book by creative inventory tabs.")
                .define("enableRecipeBookIsPain", true);
        RBIP_ENABLE_TAB_PAGE = b.comment("Show the creative tabs as a paged strip above the book.")
                .define("enableTabPage", true);
        RBIP_HIDE_TAB_PAGE_BUTTONS = b.comment("Hide the arrow buttons of the tab strip.")
                .define("hideTabPageButtons", false);
        b.pop();

        SPEC = b.build();
    }

    private FastCraftBookConfig() {
    }

    private static boolean get(ForgeConfigSpec.BooleanValue v) {
        return SPEC.isLoaded() ? v.get() : v.getDefault();
    }

    public static boolean includeHiddenRecipes() {
        return get(INCLUDE_HIDDEN_RECIPES);
    }

    public static boolean bool(ForgeConfigSpec.BooleanValue v) {
        return get(v);
    }

    public static <E extends Enum<E>> E enumValue(ForgeConfigSpec.EnumValue<E> v) {
        return SPEC.isLoaded() ? v.get() : v.getDefault();
    }

    public static int intValue(ForgeConfigSpec.IntValue v) {
        return SPEC.isLoaded() ? v.get() : v.getDefault();
    }

    /** Crafts of the recipe Shift + click makes with instant craft, or 0 without a limit. */
    public static int shiftCrafts(org.overengineer.fastcraftbook.index.RecipeIndex idx, int recipe) {
        int items = intValue(INSTANT_CRAFT_SHIFT_AMOUNT);
        return items <= 0 ? 0 : org.overengineer.fastcraftbook.query.CraftAmount.crafts(items, idx.recipeResultCount[recipe]);
    }

    public static double doubleValue(ForgeConfigSpec.DoubleValue v) {
        return SPEC.isLoaded() ? v.get() : v.getDefault();
    }

    public static String string(ForgeConfigSpec.ConfigValue<String> v) {
        return SPEC.isLoaded() ? v.get() : v.getDefault();
    }

    public static java.util.Set<String> mainThreadCategories() {
        if (!SPEC.isLoaded()) {
            return java.util.Set.of();
        }
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Object o : MAIN_THREAD_CATEGORIES.get()) {
            out.add(String.valueOf(o).trim());
        }
        return out;
    }

    /** Persists a boolean toggled from the UI (instant craft and craftable only switches). */
    public static void set(ForgeConfigSpec.BooleanValue v, boolean value) {
        setValue(v, value);
    }

    public static <T> void setValue(ForgeConfigSpec.ConfigValue<T> v, T value) {
        if (SPEC.isLoaded()) {
            synchronized (OWN) { // atomic against fileReloaded on the watcher thread
                v.set(value);
                OWN.put(v, value);
                ownSaveNanos = System.nanoTime();
            }
            save();
        }
    }

    public static void setString(ForgeConfigSpec.ConfigValue<String> v, String value) {
        setValue(v, value);
    }

    /** Values the book set itself in the last {@link #OWN_WINDOW_NANOS}; see {@link #fileReloaded()}. */
    private static final java.util.Map<ForgeConfigSpec.ConfigValue<?>, Object> OWN = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile long ownSaveNanos;
    private static final long OWN_WINDOW_NANOS = 5_000_000_000L;

    /**
     * The loader's config watcher reloaded the file. It reacts to the book's own saves too, and
     * under load such a reload can read the file as it was before a later save: two quick changes
     * (a switch, then another) and the first reload put the older value back in memory while the
     * file kept the new one (seen in the in-game test on Fabric). Values the book set itself in the
     * last seconds win over what such a reload brought; the file already holds them. Any thread;
     * synchronized with {@link #setValue}, otherwise a reload running while the book sets a value
     * could compare the new value with the previous entry and put the previous one back (seen with
     * two quick log level changes on Forge 1.20.1).
     */
    @SuppressWarnings("unchecked")
    public static void fileReloaded() {
        synchronized (OWN) {
            if (System.nanoTime() - ownSaveNanos > OWN_WINDOW_NANOS) {
                OWN.clear();
                return;
            }
            OWN.forEach((v, value) -> {
                if (!value.equals(v.get())) {
                    ((ForgeConfigSpec.ConfigValue<Object>) v).set(value);
                    if (Diagnostics.debug()) {
                        Diagnostics.debug("config reload brought an older value for {}, kept {}", String.join(".", v.getPath()), value);
                    }
                }
            });
        }
    }

    /**
     * Writes the config file. On Windows the atomic replace can fail while the config watcher or
     * another process has the file open; one retry, otherwise the value stays set in memory.
     */
    private static void save() {
        // the open book follows right away; Forge 1.20.1's config watcher does not always report our own saves
        if (org.overengineer.fastcraftbook.platform.Platform.installed()) {
            FastCraftBookClient.configReloaded();
        }
        for (int attempt = 0; ; attempt++) {
            try {
                SPEC.save();
                return;
            } catch (RuntimeException e) {
                if (attempt >= 1) {
                    Diagnostics.warn("Could not write the config file, the change is kept until the game closes", e);
                    return;
                }
                try {
                    Thread.sleep(20);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** Applies {@code logLevel} to {@link Diagnostics}; any thread. */
    public static void applyLogLevel() {
        Diagnostics.setConfigLevel(enumValue(LOG_LEVEL).ordinal());
    }

    private static java.util.Map<String, Object> lastValues; // null until the first call

    /**
     * Compares all values with the last call and returns "path=old->new, ..." for those that
     * changed, or null (also on the first call). Client thread, on config changes only.
     */
    public static @org.jetbrains.annotations.Nullable String changedValues() {
        if (!SPEC.isLoaded()) {
            return null;
        }
        java.util.Map<String, Object> now = new java.util.LinkedHashMap<>();
        for (java.lang.reflect.Field f : FastCraftBookConfig.class.getFields()) {
            try {
                if (f.get(null) instanceof ForgeConfigSpec.ConfigValue<?> v) {
                    now.put(String.join(".", v.getPath()), v.get());
                }
            } catch (IllegalAccessException | RuntimeException e) {
                // a value that cannot be read is left out of the comparison
            }
        }
        java.util.Map<String, Object> before = lastValues;
        lastValues = now;
        if (before == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        now.forEach((k, v) -> {
            Object old = before.get(k);
            if (!java.util.Objects.equals(old, v)) {
                sb.append(sb.length() == 0 ? "" : ", ").append(k).append('=').append(old).append("->").append(v);
            }
        });
        return sb.length() == 0 ? null : sb.toString();
    }

    /** What a click on a recipe crafts for you (the switch at the bottom of the book, M32). */
    public enum InstantCraftMode {
        /** Only the clicked recipe (or the first missing intermediate's) goes into the grid. */
        OFF,
        /** The intermediates are crafted, the recipe itself is only put into the grid. */
        INTERMEDIATES,
        /** Everything is crafted and the result taken. */
        INSTANT;

        public InstantCraftMode next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    public enum LogLevel {
        NORMAL, DEBUG, TRACE
    }

    public enum PanelSide {
        LEFT, RIGHT
    }

    public enum SplitMode {
        FULL, SELECTIVE, OFF
    }

    public enum RecipeViewerChoice {
        AUTO, JEI, EMI, REI
    }

    public enum SearchFocus {
        BOTH, BOOK, VIEWER
    }

    public enum SearchSyntax {
        AUTO, JEI, REI
    }
}
