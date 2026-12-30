package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.feature.CycleLock;
import org.overengineer.fastcraftbook.feature.GhostRecipeFiller;
import org.overengineer.fastcraftbook.feature.VanillaRecipeBook;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.feature.ModNameProvider;
import org.overengineer.fastcraftbook.feature.ResultCheck;
import org.overengineer.fastcraftbook.feature.FavoriteManager;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.feature.ChainCrafter;
import org.overengineer.fastcraftbook.feature.CraftProgress;
import org.overengineer.fastcraftbook.feature.StackCrafter;
import org.overengineer.fastcraftbook.query.CraftAmount;
import org.overengineer.fastcraftbook.query.BookList;
import org.overengineer.fastcraftbook.query.IntermediatePlanner;
import org.overengineer.fastcraftbook.query.PlannerCache;
import org.overengineer.fastcraftbook.query.RecipePreference;
import org.overengineer.fastcraftbook.query.SearchEngine;
import org.overengineer.fastcraftbook.query.StationResolver;
import org.overengineer.fastcraftbook.search.PinyinSearch;
import org.overengineer.fastcraftbook.search.ItemSearch;
import org.overengineer.fastcraftbook.query.SearchQuery;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;
import org.overengineer.fastcraftbook.transfer.TransferService;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.ArrayList;
import java.util.List;

import static org.overengineer.fastcraftbook.FastCraftBookConfig.*;

/**
 * The book as a screen overlay (plan 6.2). It is drawn on top of the host screen at a screen
 * edge and never moves the host GUI. A side column is used when there is room next to the host
 * GUI; otherwise (and on request) the fullscreen mode covers everything, transfers on click and
 * closes again.
 *
 * <p>Everything here is O(visible page): the list itself is built by {@link BookList} with a
 * single bitmap pass, and exact checks happen only for drawn entries.
 */
public final class BookPanel {
    static final int CELL = 25;
    static final int PAD = 5;
    static final int HEADER_H = 18;
    static final int ROW_H = 20;
    static final int FOOTER_H = 20;
    static final int TOGGLE_W = 20;

    private static final Identifier BG = sprite("recipe_book/overlay_recipe");
    private static final Identifier BOOK_BUTTON = sprite("recipe_book/button");
    private static final Identifier BOOK_BUTTON_HL = sprite("recipe_book/button_highlighted");
    private static final Identifier SLOT_OK = sprite("recipe_book/slot_craftable");
    private static final Identifier SLOT_NO = sprite("recipe_book/slot_uncraftable");
    private static final Identifier SLOT_MANY_OK = sprite("recipe_book/slot_many_craftable");
    private static final Identifier SLOT_MANY_NO = sprite("recipe_book/slot_many_uncraftable");
    private static final Identifier PAGE_BACK = sprite("recipe_book/page_backward");
    private static final Identifier PAGE_BACK_HL = sprite("recipe_book/page_backward_highlighted");
    private static final Identifier PAGE_FWD = sprite("recipe_book/page_forward");
    private static final Identifier PAGE_FWD_HL = sprite("recipe_book/page_forward_highlighted");
    private static final Identifier BUTTON = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier BUTTON_HL = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final Identifier TEXT_FIELD = Identifier.withDefaultNamespace("widget/text_field");
    private static final Identifier TEXT_FIELD_HL = Identifier.withDefaultNamespace("widget/text_field_highlighted");
    private static final int SEARCH_CLEAR_W = 10;
    private int searchBoxX;
    private int searchBoxY;
    private int searchBoxW = 80;
    private static final int SWITCH_W = 26; // width of the filter switch and the instant craft switch (own sprites, OWN_SWITCH_*)
    private static final int SWITCH_COMPACT_W = 16; // the footer of a narrow panel has no room for more
    private static final Identifier OWN_SWITCH_ON = ownSprite("switch_enabled");
    private static final Identifier OWN_SWITCH_ON_HL = ownSprite("switch_enabled_highlighted");
    private static final Identifier OWN_SWITCH_OFF = ownSprite("switch_disabled");
    private static final Identifier OWN_SWITCH_OFF_HL = ownSprite("switch_disabled_highlighted");
    private static final Identifier SWITCH_CHECK = ownSprite("switch_check");
    private static final Identifier SWITCH_CROSS = ownSprite("switch_cross");
    private static final Identifier SWITCH_CHAIN = ownSprite("switch_chain"); // instant craft: intermediates only
    // icons as sprites, not font glyphs: font mods and resource packs often lack vanilla's unifont fallback
    private static final Identifier ICON_CLOSE = ownSprite("icon_close");
    private static final Identifier ICON_FULLSCREEN = ownSprite("icon_fullscreen");
    private static final Identifier ICON_SETTINGS = ownSprite("icon_settings");
    private static final Identifier ICON_MOVE = ownSprite("icon_move");
    private static final Identifier ICON_RESIZE = ownSprite("icon_resize");
    /** Side of the move and size buttons in the panel's corners. */
    private static final int CORNER = 8;
    private static final Identifier STAR = ownSprite("star");
    private static final Identifier STAR_SMALL = ownSprite("star_small");
    private static final Identifier STAR_SMALL_OFF = ownSprite("star_small_off");
    // white 1-pixel frame of a cell's inside (CELL - 2), tinted with the "via intermediates" color
    private static final Identifier VIA_FRAME = ownSprite("via_frame");
    // amber corner of an entry with some of its ingredients
    private static final Identifier PARTIAL_CORNER = ownSprite("partial_corner");
    /** Saved tab id of the favorites tab (not a creative tab). */
    private static final String FAVORITES_TAB = "fastcraftbook:favorites";
    // created on first use: since 26.1 an ItemStack needs the item's components, bound only after loading
    private static @Nullable ItemStack craftableOnlyIcon;

    private static ItemStack craftableOnlyIcon() {
        if (craftableOnlyIcon == null) {
            craftableOnlyIcon = new ItemStack(net.minecraft.world.item.Items.HOPPER);
        }
        return craftableOnlyIcon;
    }

    private static @Nullable ItemStack instantCraftIcon;

    private static ItemStack instantCraftIcon() {
        if (instantCraftIcon == null) {
            instantCraftIcon = new ItemStack(net.minecraft.world.item.Items.CRAFTING_TABLE);
        }
        return instantCraftIcon;
    }

    /** The sort button's label, the same in every language (a translation could be too wide). */
    private static final String SORT_LABEL = "Sort";

    private static final ItemSearch ITEM_SEARCH = new ItemSearch();
    private static final SearchEngine SEARCH = new SearchEngine(ITEM_SEARCH, ITEM_SEARCH);

    static {
        ITEM_SEARCH.onTooltipsReady(() -> {
            SEARCH.invalidate(); // tooltip terms matched nothing while they were read
            BookController.invalidate();
        });
    }

    /** Client tick: reads item tooltips in slices while a search needs them. */
    public static void tickSearch(Minecraft mc) {
        ITEM_SEARCH.tick(mc);
    }

    // intermediates at the station of the open screen (shared: rebuilding the producer map costs O(station recipes));
    // the last three are kept, so that switching between the inventory and a crafting table does not rebuild
    private static final PlannerCache PLANNERS = new PlannerCache(3);
    private static IntermediatePlanner planner;

    private IntermediatePlanner plannerFor(RecipeIndex idx, CraftabilityState st) {
        int depth = intValue(INTERMEDIATES_DEPTH);
        if (depth <= 0 || BookRuntime.matcher() == null || station.isEmpty()) {
            return null;
        }
        int[] stationUniverse = universeOf(idx, station.categories());
        long[] fitsMask = station.grid() == StationResolver.Grid.SMALL ? idx.fits2x2 : null;
        planner = PLANNERS.get(idx, st, BookRuntime.matcher(), stationUniverse, fitsMask, depth);
        return planner;
    }

    private static int viaColor() {
        String c = FastCraftBookConfig.string(INTERMEDIATES_COLOR);
        try {
            return 0xFF000000 | Integer.parseInt(c.substring(1), 16);
        } catch (RuntimeException e) {
            return 0xFFB07CFF;
        }
    }

    /** New index (also after /reload or joining another server): tag contents may differ. */
    public static void onIndexChanged() {
        planner = null;
        PLANNERS.clear();
        ITEM_SEARCH.clear();
        SEARCH.releaseIndex();
        PinyinSearch.release();
        universeIndex = null;
        UNIVERSES.clear();
        RecipePreference.clear();
        iconIndex = null;
        icons = new ItemStack[0];
        ResultStacks.clear();
    }
    /** Search text survives screen changes like the vanilla book. */
    private static String lastSearch = "";

    private final AbstractContainerScreen<?> screen;
    private final Minecraft mc = Minecraft.getInstance();
    private final Font font = mc.font;
    private final String positionKey;
    /** The kind of screen the layout (position and size) is remembered for. */
    private final String layoutKey;
    /** The move or size button is being dragged (null: not); the values it gives so far are laid out live. */
    private @Nullable LayoutDrag drag;

    private static final class LayoutDrag {
        final boolean resize;
        final int startX;
        final int startY;
        final PanelLayout.Values start;
        PanelLayout.Values current;
        boolean moved; // the mouse left the pixel of the press

        LayoutDrag(boolean resize, int startX, int startY, PanelLayout.Values start) {
            this.resize = resize;
            this.startX = startX;
            this.startY = startY;
            this.start = start;
            this.current = start;
        }
    }
    private final EditBox search;
    private final PageAnimation animation = new PageAnimation();

    // data
    private @Nullable RecipeIndex index;
    private StationResolver.Station station = new StationResolver.Station(new int[0], StationResolver.Grid.ANY);
    private int[] universe = new int[0];
    private @Nullable BookList list;
    private long builtFavorites = -1;
    private int selectedCategory = -1; // index into station.categories, -1 = all
    private @Nullable CreativeModeTab selectedTab;
    private boolean favoritesTab; // the favorites tab is selected (selectedTab is null then)
    private int tabScroll;
    private int categoryScroll; // first cell shown in the category row (0 = "all")
    private int page;
    // open measurement: own work (constructor, list build, our render calls) until the first
    // complete frame, wall clock from "index ready" to that frame, and the wait for the index
    private final long createdNanos;
    private long frameStart;
    private final boolean indexAtCreate;
    private boolean wasActive;
    // empty states
    // why the page is empty, computed on first use after a rebuild (filters only, no inventory)
    private BookList.Request lastRequest;
    // while this screen is open, craftable entries stay where they were first shown
    private BookList.StickyOrder sticky = new BookList.StickyOrder();
    private Boolean emptyCraftable;
    private Boolean emptyFits;
    private boolean emptyButtonShowsAll;
    private int[] emptyButton;
    private long[] tabResults;
    private BookList.Request tabRequest;
    private final java.util.Map<CreativeModeTab, Boolean> tabEmpty = new java.util.IdentityHashMap<>();
    private int renderedFrames;
    private int drawnFrames; // frames in which the panel drew anything (devtest)
    private long readyNanos;
    private long openWork;
    private long openList;
    private boolean firstFrame = true;

    // layout
    private boolean fullscreen;
    /** Fullscreen only because there is no room beside the container: ends when there is. */
    private boolean fullscreenForced;
    private boolean sideAvailable;
    /** The values the panel is laid out from: the wanted ones made to fit this screen; never written by themselves. */
    private PanelLayout.Values shown;
    /** What the layout was computed for, see {@link #ensureLayout}. */
    private @Nullable PanelLayout.Screen laidOutFor;
    private int laidOutTop;
    /** Where the button is while the panel is not shown. */
    private int buttonX, buttonY;
    private int x, y, w, h;
    private int gridX, gridY, cols, rows;
    private int categoryRowY = -1;
    private int tabRowY = -1;
    private boolean verticalTabs;
    private int footerY;
    /** A narrow panel's pager has a row of its own above the footer buttons. */
    private boolean pagerRow;
    private static final int PAGER_ROW_H = 18;

    // interaction
    private int hoveredEntry = -1;
    private int hoveredRecipe = -1;
    /** Crafts set with the mouse wheel for the recipe under the mouse; it ends when the mouse leaves the recipe. */
    private int amount;
    private int amountRecipe = -1;
    /** The craft progress the last frame drew in percent, -1 = no bar (in-game test). */
    private int drawnProgress = -1;
    private int popupEntry = -1;
    private int popupX, popupY, popupCols;
    private final List<Component> tooltip = new ArrayList<>();
    private ItemStack tooltipStack = ItemStack.EMPTY;

    BookPanel(AbstractContainerScreen<?> screen) {
        this.screen = screen;
        this.positionKey = screen.getMenu().getClass().getName();
        this.layoutKey = StationResolver.screenKey(screen.getMenu());
        this.createdNanos = System.nanoTime();
        this.readyNanos = createdNanos;
        this.indexAtCreate = BookRuntime.index() != null;
        this.search = new EditBox(font, 0, 0, 80, 14, Component.translatable("fastcraftbook.search"));
        this.search.setMaxLength(256);
        this.search.setBordered(false); // the panel draws the field, with room for the clear button
        this.search.setHint(Component.translatable("fastcraftbook.search.hint").withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
        this.search.setValue(lastSearch);
        this.search.setResponder(text -> {
            lastSearch = text;
            if (!search.isFocused()) {
                viewerMirror = false;
            }
            pushViewerSearch(text, viewerMirror);
            long t0 = System.nanoTime();
            rebuild(false);
            Diagnostics.search(System.nanoTime() - t0);
        });
        if (bool(SAVE_RECIPE_BOOK_POSITION)) {
            PersistentState.Position p = PersistentState.get().positions.get(positionKey);
            if (p != null) {
                page = p.page;
                selectedCategory = p.category;
                favoritesTab = FAVORITES_TAB.equals(p.tab);
                if (p.tab != null && !p.tab.isEmpty()) {
                    for (CreativeModeTab tab : CreativeTabFilter.tabs()) {
                        if (tabId(tab).equals(p.tab)) {
                            selectedTab = tab;
                        }
                    }
                }
            }
        }
        layout();
        // resolve the station now (cached per menu class): whether the book shows at all is known
        // before the first frame, it must not draw once and vanish (a flicker at screens without one)
        syncIndex();
        openWork = System.nanoTime() - createdNanos;
    }

    // ------------------------------------------------------------------ state

    static boolean isOpen() {
        return PersistentState.get().open;
    }

    static void setOpen(boolean open) {
        PersistentState.get().open = open;
        PersistentState.save();
    }

    AbstractContainerScreen<?> screen() {
        return screen;
    }

    void setFullscreen(boolean fs) {
        fullscreen = fs;
        fullscreenForced = false;
        drag = null;
        layout();
        if (!isActive()) {
            search.setFocused(false); // a hidden focused field would swallow every key, 'E' included
            popupEntry = -1;
        }
    }

    boolean isActive() {
        return fullscreen || (isOpen() && sideAvailable);
    }

    /**
     * Whether the book belongs to this screen. Without an index yet the answer is unknown and the
     * book shows (its "indexing" state); with one, a screen without a station gets nothing: no
     * drawing, no input, no exclusion area.
     */
    boolean hasStation() {
        syncIndex();
        return !station.isEmpty() || index == null;
    }

    /** Writes the file when the position changed since it was loaded or last written (not on every close). */
    void savePosition() {
        rememberPosition();
        if (positionDirty) {
            positionDirty = false;
            PersistentState.save();
        }
    }

    private boolean positionDirty;

    private boolean rememberPosition() {
        if (!bool(SAVE_RECIPE_BOOK_POSITION)) {
            return false;
        }
        PersistentState.Position p = new PersistentState.Position();
        p.page = page;
        p.category = selectedCategory;
        p.tab = favoritesTab ? FAVORITES_TAB : selectedTab == null ? "" : tabId(selectedTab);
        PersistentState.Position old = PersistentState.get().positions.get(positionKey);
        if (old == null || old.page != p.page || old.category != p.category || !p.tab.equals(old.tab)) {
            PersistentState.get().positions.put(positionKey, p);
            positionDirty = true;
        }
        return true;
    }

    private static String tabId(CreativeModeTab tab) {
        Identifier key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
        return key == null ? "" : key.toString();
    }

    /** Adopts a new index: resolves the station (cached per menu class), drops the list. Cheap when unchanged. */
    private void syncIndex() {
        RecipeIndex idx = BookRuntime.index();
        if (idx != index) {
            RecipeIndex before = index;
            // the selected category by its uid: a replaced index (the background check) has the same categories
            String selectedUid = before != null && selectedCategory >= 0 && selectedCategory < station.categories().length
                    ? before.categoryUid[station.categories()[selectedCategory]] : null;
            index = idx;
            list = null;
            var variantsNow = BookRuntime.variants();
            amountRecipe = -1; // an id of the old index
            // recipe ids of the old index mean nothing now; a replacement of the same categories keeps what was shown in place
            sticky = before != null && idx != null && variantsNow != null
                    ? BookList.StickyOrder.carryOver(sticky, before, idx, variantsNow.firstId()) : new BookList.StickyOrder();
            if (idx == null) {
                // everything derived from the old index goes with it: a click into the category row or the
                // empty-page button, or a key over an entry, must not reach the old station's data
                station = new StationResolver.Station(new int[0], StationResolver.Grid.ANY);
                universe = new int[0];
                categoryRowY = -1;
                emptyButton = null;
                hoveredEntry = -1;
                hoveredRecipe = -1;
                popupEntry = -1;
                lastRequest = null;
                layout();
            }
            if (idx != null) {
                station = StationResolver.resolve(screen.getMenu(), idx);
                if (selectedUid != null) {
                    selectedCategory = -1;
                    for (int i = 0; i < station.categories().length; i++) {
                        if (idx.categoryUid[station.categories()[i]].equals(selectedUid)) {
                            selectedCategory = i;
                            break;
                        }
                    }
                }
                if (selectedCategory >= station.categories().length) {
                    selectedCategory = -1;
                }
                universe = universeOf(idx, activeCategories());
                PinyinSearch.install(SEARCH, idx);
                layout();
                revealCategory();
                if (firstFrame && !indexAtCreate && isActive()) {
                    // the index arrived while the screen was open: measure the open from here
                    readyNanos = System.nanoTime();
                    Diagnostics.openWait(readyNanos - createdNanos);
                    openWork = 0;
                    openList = 0;
                }
            }
        }
    }

    /** Makes sure the list matches the current index, inventory types, pins and filters. */
    private void ensureList() {
        syncIndex();
        if (index == null || !isActive()) {
            return; // a closed book costs nothing beyond the station lookup
        }
        if (list == null || list.isStale() || builtFavorites != FavoriteManager.version()) {
            rebuild(true);
        }
    }

    // Universes are shared between panels of the same station: the search engine reuses its last
    // result by universe identity, so reopening a screen with a search text does not search again.
    private static RecipeIndex universeIndex;
    private static final java.util.Map<String, int[]> UNIVERSES = new java.util.HashMap<>();

    private static int[] universeOf(RecipeIndex idx, int[] categories) {
        if (universeIndex != idx) {
            universeIndex = idx;
            UNIVERSES.clear();
        }
        return UNIVERSES.computeIfAbsent(java.util.Arrays.toString(categories), k -> BookList.universe(idx, categories));
    }

    private int[] activeCategories() {
        if (selectedCategory >= 0 && selectedCategory < station.categories().length) {
            return new int[]{station.categories()[selectedCategory]};
        }
        return station.categories();
    }

    /** Rebuilds the list. O(station recipes) with one bitmap test each. */
    void rebuild(boolean keepPage) {
        RecipeIndex idx = index;
        CraftabilityState st = BookRuntime.state();
        if (idx == null || st == null || BookRuntime.matcher() == null) {
            return;
        }
        BookList.Request req = new BookList.Request();
        req.categories = activeCategories();
        boolean showAll = bool(SHOW_ALL_RECIPES_IN_SURVIVAL) && screen.getMenu() instanceof InventoryMenu;
        if (station.grid() == StationResolver.Grid.SMALL) {
            if (showAll) {
                req.craftableMask = idx.fits2x2; // listed, but marked and sorted as not craftable here
            } else {
                req.fits = idx.fits2x2;
            }
        }
        SEARCH.configure(ItemSearch.syntax(), ItemSearch.modes());
        req.search = SEARCH.search(idx, universe, search.getValue());
        if (selectedTab != null && bool(RBIP_ENABLE)) {
            req.tabItems = CreativeTabFilter.items(selectedTab);
        }
        req.favoritesOnly = favoritesTab && bool(RBIP_ENABLE);
        if (!bool(NEW_RECIPES_UNLOCK_ALL)) {
            req.allowed = unlockedBitmap(idx);
        }
        req.split = switch (enumValue(ALTERNATIVE_SPLIT_MODE)) {
            case FULL -> BookList.Split.FULL;
            case SELECTIVE -> BookList.Split.SELECTIVE;
            case OFF -> BookList.Split.OFF;
        };
        req.merge = bool(ALTERNATIVE_MERGE_SAME_RESULT) && req.split != BookList.Split.FULL;
        req.craftableOnly = bool(CRAFTABLE_ONLY_ENABLED);
        req.keepNotCraftable = bool(CRAFTABLE_ONLY_KEEP_PLACE);
        req.partition = bool(PARTIAL_CRAFTING_ENABLED) || req.craftableOnly;
        req.favoriteItems = FavoriteManager.favoriteItems(idx);
        req.sticky = bool(STABLE_ORDER) ? sticky : null;
        req.intermediates = plannerFor(idx, st);
        builtFavorites = FavoriteManager.version();
        if (list == null) {
            list = new BookList(idx, st, BookRuntime.matcher());
        }
        list.build(req, universe);
        // why a list is empty / which tabs are empty here (filters only, independent of the inventory)
        lastRequest = req;
        emptyCraftable = null;
        emptyFits = null;
        tabEmpty.clear();
        tabResults = null;
        tabRequest = null;
        if (bool(RBIP_ENABLE)) {
            // computed on first use only (see isTabEmpty): a second pass over the station's recipes
            tabRequest = req.copy();
            tabRequest.tabItems = null;
            tabRequest.favoritesOnly = false;
        }
        if (!keepPage) {
            page = 0;
        }
        page = Math.max(0, Math.min(page, pageCount() - 1));
        popupEntry = -1;
    }

    private long[] unlockedBitmap(RecipeIndex idx) {
        long[] bits = RecipeIndex.newBitmap(idx.recipeCount);
        for (int r : universe) {
            Object handle = idx.recipeHandle[r];
            if (!(handle instanceof RecipeHolder<?> holder) || VanillaRecipeBook.isUnlocked(holder)) {
                RecipeIndex.setBit(bits, r);
            }
        }
        return bits;
    }

    /** Re-layout and rebuild the list on the next frame (config change, resize). */
    void invalidate() {
        list = null;
        layout();
    }

    // ------------------------------------------------------------------ layout

    /**
     * Lays out again when the screen has another size or its container another place than the layout was made for: GUI
     * scale, window size, the vanilla recipe book moving the container, a mod changing its screen. Called before every
     * frame and every input; four comparisons when nothing changed.
     */
    void ensureLayout() {
        PanelLayout.Screen was = laidOutFor;
        int left = hostLeft();
        if (was != null && was.width() == screen.width && was.height() == screen.height && was.hostLeft() == left
                && was.hostRight() == left + hostWidth()
                && laidOutTop == org.overengineer.fastcraftbook.platform.Platform.get().guiTop(screen)) {
            return;
        }
        drag = null; // its start does not mean anything on the new screen; nothing is remembered
        popupEntry = -1;
        int first = page * pageSize();
        layout();
        page = first / pageSize(); // the first entry shown stays on the page
        if (list != null) {
            page = Math.max(0, Math.min(page, pageCount() - 1));
        }
        if (!isActive()) {
            search.setFocused(false);
        }
    }

    void layout() {
        int sw = screen.width;
        int sh = screen.height;
        boolean rbip = bool(RBIP_ENABLE);
        verticalTabs = rbip && !bool(RBIP_ENABLE_TAB_PAGE);
        int tabColumn = verticalTabs ? 22 : 0;

        PanelLayout.Screen g = geometry(tabColumn);
        int hostTop = org.overengineer.fastcraftbook.platform.Platform.get().guiTop(screen);
        laidOutFor = g;
        laidOutTop = hostTop;
        shown = drag != null ? drag.current : PanelLayout.fit(wantedValues(g), g);
        PanelLayout.Rect r = PanelLayout.compute(shown, g);
        sideAvailable = r.sideAvailable();
        int[] button = PanelLayout.button(shown, g, hostTop, sh - hostTop, TOGGLE_W, 18); // containers are centred vertically
        buttonX = button[0];
        buttonY = button[1];
        if (fullscreen && fullscreenForced && sideAvailable) {
            // it was only fullscreen for lack of room: the open book moves beside the container
            fullscreen = false;
            fullscreenForced = false;
            if (!isOpen()) {
                setOpen(true);
            }
        }
        if (fullscreen) {
            x = 12;
            y = 12;
            w = sw - 24;
            h = sh - 24;
        } else {
            w = r.w();
            x = r.x();
            y = r.y();
            h = r.h();
        }
        int cy = y + PAD + HEADER_H + 3;
        boolean narrow = !fullscreen && PanelLayout.narrow(w - 2 * PAD);
        boolean searchRow = narrow && h >= PanelLayout.minHeight() + 16; // below the buttons instead of between them
        if (searchRow) {
            cy += 16;
        }
        categoryRowY = -1;
        if (station.categories().length > 1) {
            categoryRowY = cy;
            cy += ROW_H + 2;
        }
        tabRowY = -1;
        if (rbip && !verticalTabs) {
            tabRowY = cy;
            cy += ROW_H + 2;
        }
        footerY = y + h - PAD - FOOTER_H;
        pagerRow = narrow && footerY - PAGER_ROW_H - 2 - cy >= CELL;
        if (pagerRow) {
            footerY -= PAGER_ROW_H;
        }
        gridX = x + PAD + tabColumn;
        gridY = cy;
        cols = Math.max(1, (x + w - PAD - gridX) / CELL);
        rows = Math.max(1, (footerY - 2 - gridY) / CELL);
        int searchX = x + PAD + (fullscreen || searchRow ? 0 : TOGGLE_W + 3);
        int buttons = searchRow ? -2 : 2 * 14;
        searchBoxX = searchX;
        searchBoxY = y + PAD + 2 + (searchRow ? 18 : 0);
        searchBoxW = Math.max(20 + SEARCH_CLEAR_W, x + w - PAD - buttons - 2 - searchX);
        // the text field inside the box like a bordered EditBox, minus the clear button on the right
        search.setX(searchBoxX + 4);
        search.setY(searchBoxY + 3);
        search.setWidth(searchBoxW - 8 - SEARCH_CLEAR_W);
        search.setHeight(8);
        if (list != null) {
            page = Math.max(0, Math.min(page, pageCount() - 1));
        }
    }

    int pageSize() {
        return cols * rows;
    }

    int pageCount() {
        return list == null ? 1 : Math.max(1, (list.size() + pageSize() - 1) / pageSize());
    }

    List<Rect2i> exclusionAreas() {
        List<Rect2i> out = new ArrayList<>();
        if (!hasStation()) {
            return out;
        }
        ensureLayout();
        if (fullscreen) {
            out.add(new Rect2i(0, 0, screen.width, screen.height));
        } else if (isActive()) {
            out.add(new Rect2i(x, y, w, h));
        } else {
            out.add(new Rect2i(toggleX(), toggleY(), TOGGLE_W, 18));
        }
        return out;
    }

    private int toggleX() {
        return isActive() ? x + PAD : buttonX;
    }

    private int toggleY() {
        return isActive() ? y + PAD : buttonY;
    }

    // ------------------------------------------------------------------ position and size (M34)

    /**
     * The config's panel values: what every screen type without a layout of its own uses. Converted from the screen
     * they were made on if the book wrote them (Shift while letting go); typed in by hand they are pixels.
     */
    private static PanelLayout.Values defaultValues(PanelLayout.Screen g) {
        PanelLayout.Values v = configValues();
        PersistentState.Layout ref = PersistentState.get().defaultRef;
        return ref != null && values(ref).equals(v) ? PanelLayout.adapt(v, ref.refHeight, ref.refRoom, g) : PanelLayout.adapt(v, 0, 0, g);
    }

    private static PanelLayout.Values values(PersistentState.Layout l) {
        return new PanelLayout.Values(l.left, l.offsetSide, l.offsetTop, l.offsetBottom, l.columns);
    }

    private static PanelLayout.Values configValues() {
        return new PanelLayout.Values(enumValue(PANEL_SIDE) == PanelSide.LEFT, intValue(PANEL_OFFSET_SIDE),
                intValue(PANEL_OFFSET_TOP), intValue(PANEL_OFFSET_BOTTOM), intValue(PANEL_COLUMNS));
    }

    /** What the player set for this screen type, else the defaults, converted to this screen's size; may not fit. */
    private PanelLayout.Values wantedValues(PanelLayout.Screen g) {
        PersistentState.Layout saved = PersistentState.get().layouts.get(layoutKey);
        return saved == null ? defaultValues(g) : PanelLayout.adapt(values(saved), saved.refHeight, saved.refRoom, g);
    }

    private static PersistentState.Layout remembered(PanelLayout.Values v, PanelLayout.Screen g) {
        PersistentState.Layout l = new PersistentState.Layout();
        l.left = v.left();
        l.offsetSide = v.offsetSide();
        l.offsetTop = v.offsetTop();
        l.offsetBottom = v.offsetBottom();
        l.columns = v.columns();
        l.refHeight = g.height();
        l.refRoom = PanelLayout.room(v.left(), g);
        return l;
    }

    private PanelLayout.Screen geometry(int tabColumn) {
        int hostLeft = hostLeft();
        return new PanelLayout.Screen(screen.width, screen.height, hostLeft, hostLeft + hostWidth(), tabColumn);
    }

    /** In-game test: lays out as if the container were this wide, in the middle of the screen (0: as it is). */
    public static int debugHostWidth;

    private int hostWidth() {
        return debugHostWidth > 0 ? debugHostWidth : org.overengineer.fastcraftbook.platform.Platform.get().guiWidth(screen);
    }

    private int hostLeft() {
        return debugHostWidth > 0 ? (screen.width - debugHostWidth) / 2 : org.overengineer.fastcraftbook.platform.Platform.get().guiLeft(screen);
    }

    private int currentTabColumn() {
        return bool(RBIP_ENABLE) && !bool(RBIP_ENABLE_TAB_PAGE) ? 22 : 0;
    }

    private int[] moveButtonRect() {
        return new int[]{x + w - CORNER, y};
    }

    /** At the bottom corner on the container's side: the panel grows towards the container (left: right, right: left). */
    private int[] resizeButtonRect() {
        return new int[]{shown.left() ? x + w - CORNER : x, y + h - CORNER};
    }

    private void startDrag(boolean resize, double mx, double my) {
        drag = new LayoutDrag(resize, (int) Math.floor(mx), (int) Math.floor(my), shown);
        popupEntry = -1;
        search.setFocused(false);
    }

    /** Once per frame while dragging: only the layout is computed again, nothing is written. */
    private void updateDrag(int mx, int my) {
        LayoutDrag d = drag;
        if (!d.moved && mx == d.startX && my == d.startY) {
            return;
        }
        d.moved = true;
        PanelLayout.Screen g = geometry(currentTabColumn());
        PanelLayout.Values v = d.resize ? PanelLayout.resize(d.start, g, mx - d.startX, my - d.startY)
                : PanelLayout.move(d.start, g, mx - d.startX, my - d.startY);
        if (!v.equals(d.current)) {
            d.current = v;
            layout();
        }
    }

    /** The press that started the drag was released (the loader glue calls this): the layout is kept, once. */
    void mouseReleased() {
        if (drag != null) {
            finishDrag(debugShift != null ? debugShift : Minecraft.getInstance().hasShiftDown());
        }
    }

    private void finishDrag(boolean asDefault) {
        LayoutDrag d = drag;
        drag = null;
        if (!d.moved && !asDefault) {
            return; // only a click: remembering would make a layout that was adapted to this screen size the wanted one
        }
        commitLayout(d.current, asDefault);
    }

    /**
     * Remembers {@code v} for this screen type (not if it is the default), or, with {@code asDefault} (Shift while
     * letting go), writes it into the panel options and forgets this screen type's own layout. Written once.
     */
    private void commitLayout(PanelLayout.Values v, boolean asDefault) {
        var layouts = PersistentState.get().layouts;
        PanelLayout.Screen g = geometry(currentTabColumn());
        if (asDefault) {
            FastCraftBookConfig.setValue(PANEL_SIDE, v.left() ? PanelSide.LEFT : PanelSide.RIGHT);
            FastCraftBookConfig.setValue(PANEL_OFFSET_SIDE, Math.min(1000, v.offsetSide()));
            FastCraftBookConfig.setValue(PANEL_OFFSET_TOP, Math.min(1000, v.offsetTop()));
            FastCraftBookConfig.setValue(PANEL_OFFSET_BOTTOM, Math.min(1000, v.offsetBottom()));
            FastCraftBookConfig.setValue(PANEL_COLUMNS, Math.max(PanelLayout.MIN_COLUMNS, Math.min(PanelLayout.MAX_COLUMNS, v.columns())));
            PersistentState.get().defaultRef = remembered(configValues(), g);
            layouts.remove(layoutKey);
        } else if (v.equals(defaultValues(g))) {
            layouts.remove(layoutKey);
        } else {
            PersistentState.putLayout(layoutKey, remembered(v, g));
        }
        PersistentState.save();
        invalidate();
    }

    /** Right click on a corner button: the position (move) or the size (resize) of this screen type back to the defaults. */
    private void resetLayout(boolean position) {
        PanelLayout.Screen g = geometry(currentTabColumn());
        PanelLayout.Values v = position ? PanelLayout.resetPosition(wantedValues(g), defaultValues(g), g)
                : PanelLayout.resetSize(wantedValues(g), defaultValues(g), g);
        commitLayout(v, false);
    }

    /** Right click on the book button: position and size of this screen type back to the defaults. */
    private void resetScreenLayout() {
        drag = null;
        if (PersistentState.get().layouts.remove(layoutKey) != null) {
            PersistentState.save();
        }
        invalidate();
    }

    /** {@code /fastcraftbook resetlayout}: every screen type and the panel options themselves as after the installation. */
    public static void resetToFactory() {
        FastCraftBookConfig.setValue(PANEL_SIDE, PANEL_SIDE.getDefault());
        FastCraftBookConfig.setValue(PANEL_OFFSET_SIDE, PANEL_OFFSET_SIDE.getDefault());
        FastCraftBookConfig.setValue(PANEL_OFFSET_TOP, PANEL_OFFSET_TOP.getDefault());
        FastCraftBookConfig.setValue(PANEL_OFFSET_BOTTOM, PANEL_OFFSET_BOTTOM.getDefault());
        FastCraftBookConfig.setValue(PANEL_COLUMNS, PANEL_COLUMNS.getDefault());
        PersistentState.get().defaultRef = null;
        resetAllLayouts();
    }

    /** For the diagnostics report: what of the book is on this screen and why. */
    String describe() {
        String s = screen.getClass().getName() + " " + screen.width + "x" + screen.height;
        if (laidOutFor != null) {
            s += ", container " + laidOutFor.hostLeft() + " to " + laidOutFor.hostRight();
        }
        if (index != null && station.isEmpty()) {
            return s + ": no book, no recipes for this screen";
        }
        String recipes = index == null ? " (recipes not ready)" : "";
        if (fullscreen) {
            return s + ": fullscreen" + (fullscreenForced ? ", no room beside the container" : "") + recipes;
        }
        if (isActive()) {
            return s + ": panel " + (shown.left() ? "left" : "right") + " at " + x + "," + y + " " + w + "x" + h + ", " + cols + " of "
                    + shown.columns() + " columns" + recipes;
        }
        return s + ": " + (sideAvailable ? "closed" : "no room beside the container") + ", button at " + buttonX + "," + buttonY + recipes;
    }

    /** The settings button "reset all": every screen type uses the panel options again. */
    public static void resetAllLayouts() {
        PersistentState.get().layouts.clear();
        PersistentState.save();
        BookController.invalidate();
    }

    private void renderLayoutButtons(GuiGraphicsExtractor g, int mx, int my) {
        if (fullscreen) {
            return;
        }
        for (int k = 0; k < 2; k++) {
            boolean resize = k == 1;
            int[] r = resize ? resizeButtonRect() : moveButtonRect();
            boolean dragging = drag != null && drag.resize == resize;
            boolean hover = drag == null && in(mx, my, r[0], r[1], CORNER, CORNER);
            if (hover || dragging) {
                g.fill(r[0], r[1], r[0] + CORNER - 1, r[1] + CORNER - 1, 0x66FFFFFF);
            }
            g.blitSprite(RenderPipelines.GUI_TEXTURED, resize ? ICON_RESIZE : ICON_MOVE, r[0], r[1], CORNER, CORNER);
            if (hover) {
                String which = resize ? "resize" : "move";
                tooltip.add(Component.translatable("fastcraftbook.layout." + which));
                tooltip.add(Component.translatable("fastcraftbook.layout.explain").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("fastcraftbook.layout.reset." + which).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
    }

    // ------------------------------------------------------------------ rendering

    /**
     * Called twice per frame: after the host's background ({@code afterScreen} false) and after the whole
     * screen. Since 1.21.6 there is no depth: what is drawn later lies above what it overlaps, and every
     * stratum lies above the previous ones. The side panel draws in the background stratum, so the host's
     * contents, the item on the cursor and all tooltips (their own later strata) stay above it, as with the
     * old depth of +100. The fullscreen book draws after the screen and covers everything.
     */
    void render(GuiGraphicsExtractor g, int mx, int my, boolean afterScreen) {
        if (!hasStation()) {
            return;
        }
        boolean top = fullscreen && isActive();
        if (!afterScreen && !top) {
            // ghost recipe of the hovered entry is set below; draw last frame's ghost into the host grid
            GhostRecipeFiller.render(g, screen, CycleLock.step());
        }
        if (afterScreen != top) {
            return;
        }
        if (top) {
            g.nextStratum();
        }
        frameStart = System.nanoTime();
        if (drag != null) {
            if (isActive() && !fullscreen) {
                updateDrag(mx, my);
            } else {
                drag = null;
                layout();
            }
        }
        boolean active = isActive();
        if (active && !wasActive && renderedFrames > 0) {
            // opened later (toggle key, fullscreen): measure that as an open of its own
            firstFrame = true;
            readyNanos = frameStart;
            openWork = 0;
            openList = 0;
        }
        wasActive = active;
        renderedFrames++;
        drawnFrames++;
        ensureList();
        if (firstFrame) {
            openList += System.nanoTime() - frameStart;
        }
        tooltip.clear();
        tooltipStack = ItemStack.EMPTY;
        hoveredEntry = -1;
        hoveredRecipe = -1;
        int step = CycleLock.step();

        if (!isActive()) {
            renderToggle(g, mx, my); // also while the recipes are not ready: the book must always be reachable
            renderTooltip(g, mx, my, top);
            finishFrame();
            return;
        }
        if (fullscreen) {
            g.fill(0, 0, screen.width, screen.height, 0xC0101010);
        }
        sprite(g, BG, x, y, w, h);
        if (!fullscreen) {
            renderToggle(g, mx, my);
        }
        pullViewerSearch();
        renderSearch(g, mx, my);
        renderHeaderButtons(g, mx, my);
        renderLayoutButtons(g, mx, my);

        if (index == null || list == null) {
            if (Viewers.anyInstalled()) {
                int ty = gridY + 20;
                for (var line : font.split(indexingText(), w - 2 * PAD)) { // "Loading recipe index... 80 %" is wider than a narrow panel
                    g.text(font, line, x + (w - font.width(line)) / 2, ty, 0xFFFFFFFF, true);
                    ty += font.lineHeight + 1;
                }
            } else {
                // no JEI, EMI or REI: say so instead of "building" forever
                int ty = gridY + 20;
                for (var line : font.split(Component.translatable("fastcraftbook.noViewer"), w - 2 * PAD)) {
                    g.text(font, line, x + (w - font.width(line)) / 2, ty, 0xFF404040, false); // like vanilla labels
                    ty += font.lineHeight + 1;
                }
            }
            renderTooltip(g, mx, my, top);
            return;
        }
        if (categoryRowY >= 0) {
            renderCategoryRow(g, mx, my);
        }
        if (bool(RBIP_ENABLE)) {
            renderTabs(g, mx, my);
        }
        long t0 = System.nanoTime();
        long exact0 = BookRuntime.matcher() == null ? 0 : BookRuntime.matcher().checkNanos;
        long checks0 = BookRuntime.matcher() == null ? 0 : BookRuntime.matcher().checks;
        renderGrid(g, mx, my, step);
        Diagnostics.grid(System.nanoTime() - t0);
        if (BookRuntime.matcher() != null && BookRuntime.matcher().checks != checks0) {
            Diagnostics.exactPage(BookRuntime.matcher().checkNanos - exact0);
        }
        renderFooter(g, mx, my);
        if (popupEntry >= 0) {
            renderPopup(g, mx, my, step);
        }

        if (hoveredRecipe != amountRecipe) {
            amountRecipe = -1;
        }
        if (hoveredRecipe < 0) {
            GhostRecipeFiller.clearHover();
        }
        renderTooltip(g, mx, my, top);
        finishFrame();
    }

    /**
     * The book's tooltip. In the background stratum it goes through vanilla's deferred tooltip, drawn in
     * a stratum of its own at the end of this frame (replacing a tooltip the host set for a slot under
     * the book); after the screen that has happened already, so it is drawn right away, one stratum up.
     */
    private void renderTooltip(GuiGraphicsExtractor g, int mx, int my, boolean afterScreen) {
        if (tooltip.isEmpty() || debugHideTooltip) {
            return;
        }
        List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>(tooltip.size());
        for (Component c : tooltip) {
            lines.add(c.getVisualOrderText());
        }
        if (afterScreen) {
            g.nextStratum();
            g.tooltip(font, lines.stream().map(net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent::create).toList(),
                    mx, my, net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, null, false);
        } else {
            g.setTooltipForNextFrame(font, lines,
                    net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, mx, my, true);
        }
    }

    /** A GUI sprite, stretched, tiled or nine-sliced as its metadata says (vanilla batches the draw calls itself). */
    private static void sprite(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, id, x, y, w, h);
    }

    private void finishFrame() {
        if (!firstFrame || !isActive()) {
            return;
        }
        long now = System.nanoTime();
        if (list != null) {
            firstFrame = false;
            Diagnostics.open(openWork + now - frameStart, openList, now - readyNanos);
        } else {
            openWork += now - frameStart;
        }
    }

    private void renderToggle(GuiGraphicsExtractor g, int mx, int my) {
        int tx = toggleX();
        int ty = toggleY();
        boolean hover = in(mx, my, tx, ty, TOGGLE_W, 18);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, hover ? BOOK_BUTTON_HL : BOOK_BUTTON, tx, ty, TOGGLE_W, 18);
        if (hover) {
            tooltip.add(Component.translatable(isActive() ? "fastcraftbook.toggle.hide" : "fastcraftbook.toggle.show"));
            if (!sideAvailable) {
                tooltip.add(Component.translatable("fastcraftbook.toggle.noRoom").withStyle(ChatFormatting.GOLD));
            }
            if (index == null && Viewers.anyInstalled()) {
                tooltip.add(indexingText().copy().withStyle(ChatFormatting.GRAY));
            }
            tooltip.add(Component.translatable("fastcraftbook.toggle.keys", Keys.TOGGLE_BOOK.getTranslatedKeyMessage(),
                    Keys.FULLSCREEN.getTranslatedKeyMessage()).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("fastcraftbook.toggle.shift").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("fastcraftbook.toggle.reset").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private void renderSearch(GuiGraphicsExtractor g, int mx, int my) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, search.isFocused() ? TEXT_FIELD_HL : TEXT_FIELD, searchBoxX, searchBoxY, searchBoxW, 14);
        search.extractRenderState(g, mx, my, 0);
        boolean overClear = overSearchClear(mx, my);
        if (!search.getValue().isEmpty()) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, ICON_CLOSE, searchBoxX + searchBoxW - SEARCH_CLEAR_W, searchBoxY + 3, 8, 8, overClear ? 0xFFFFFFFF : 0xFF909090);
        }
        if (overClear) {
            tooltip.add(Component.translatable("fastcraftbook.search.clear"));
        } else if (in(mx, my, searchBoxX, searchBoxY, searchBoxW, 14) && !search.isFocused()) {
            addSyntaxHelp(tooltip);
        }
    }

    /** The search syntax with the prefix characters and fields in use. */
    private static void addSyntaxHelp(List<Component> out) {
        SearchQuery.Syntax syntax = ItemSearch.syntax();
        SearchQuery.Mode[] modes = ItemSearch.modes();
        StringBuilder fields = new StringBuilder();
        for (SearchQuery.Field f : SearchQuery.Field.values()) {
            if (modes[f.ordinal()] != SearchQuery.Mode.DISABLED) {
                fields.append(", ").append(syntax.prefix(f)).append(net.minecraft.client.resources.language.I18n.get(
                        "fastcraftbook.search.field." + f.name().toLowerCase(java.util.Locale.ROOT)));
            }
        }
        out.add(Component.translatable("fastcraftbook.search.syntax", fields.toString()));
        out.add(Component.translatable("fastcraftbook.search.operators").withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("fastcraftbook.search.clearHint").withStyle(ChatFormatting.GRAY));
    }

    // ---- option syncViewerSearch: the book's search text and the viewer's, both ways
    private static @Nullable String viewerSearchSeen;

    /** The search key put the focus into the book's field with the mode BOTH: the viewer's field gets the text as it is typed. */
    private boolean viewerMirror;

    private static void pushViewerSearch(String text, boolean force) {
        if (!force && !bool(SYNC_VIEWER_SEARCH)) {
            return;
        }
        RecipeViewer v = Viewers.lookup();
        if (v != null && !text.equals(viewerSearchSeen)) {
            try {
                v.setSearchText(text);
                viewerSearchSeen = text;
            } catch (RuntimeException e) {
                // the viewer's overlay is not there (yet): try again on the next change
            }
        }
    }

    /** Once per frame: the viewer's text changed, take it; first time: align them. */
    private void pullViewerSearch() {
        boolean session = viewerMirror;
        if (session) {
            sessionViewerFocus();
        }
        if (!bool(SYNC_VIEWER_SEARCH) && !session) {
            viewerSearchSeen = null;
            return;
        }
        RecipeViewer v = Viewers.lookup();
        String text;
        try {
            text = v == null ? null : v.searchText();
        } catch (RuntimeException e) {
            text = null;
        }
        if (text == null) {
            return;
        }
        if (viewerSearchSeen == null && text.isEmpty() && !search.getValue().isEmpty()) {
            pushViewerSearch(search.getValue(), false); // switched on with text in the book: the book's wins
            return;
        }
        if (!text.equals(viewerSearchSeen)) {
            viewerSearchSeen = text;
            if (!text.equals(search.getValue())) {
                search.setValue(text);
            }
        }
    }

    private boolean sawViewerFocus;

    private static void blurViewerSearch() {
        RecipeViewer v = Viewers.lookup();
        if (v != null) {
            try {
                v.blurSearch();
            } catch (RuntimeException e) {
                // the viewer's overlay is not there
            }
        }
    }

    /**
     * Search key session (mode BOTH): once the viewer's field has had the focus and loses it (Enter or a click there),
     * the book's field ends too. The viewer may also take the typed characters before the book does (REI);
     * {@link #pullViewerSearch} then copies its text into the book.
     */
    private void sessionViewerFocus() {
        if (!search.isFocused()) {
            viewerMirror = false;
            sawViewerFocus = false;
            return;
        }
        RecipeViewer v = Viewers.lookup();
        boolean focused;
        try {
            focused = v != null && v.searchFocused();
        } catch (RuntimeException e) {
            focused = false;
        }
        if (focused) {
            sawViewerFocus = true;
        } else if (sawViewerFocus) {
            search.setFocused(false);
            viewerMirror = false;
            sawViewerFocus = false;
        }
    }

    /** The x at the right end of the search field (only there while the field has text). */
    private boolean overSearchClear(double mx, double my) {
        return !search.getValue().isEmpty()
                && in(mx, my, searchBoxX + searchBoxW - SEARCH_CLEAR_W - 2, searchBoxY, SEARCH_CLEAR_W + 2, 14);
    }

    private void renderHeaderButtons(GuiGraphicsExtractor g, int mx, int my) {
        int bx = x + w - PAD - 12;
        int by = y + PAD + 3;
        // fullscreen / close
        smallButton(g, mx, my, bx, by, fullscreen ? ICON_CLOSE : ICON_FULLSCREEN);
        if (in(mx, my, bx, by, 12, 12)) {
            tooltip.add(Component.translatable(fullscreen ? "fastcraftbook.fullscreen.close" : "fastcraftbook.fullscreen.open"));
        }
        if (bool(SETTINGS_BUTTON)) {
            bx -= 14;
            smallButton(g, mx, my, bx, by, ICON_SETTINGS);
            if (in(mx, my, bx, by, 12, 12)) {
                tooltip.add(Component.translatable("fastcraftbook.settings"));
            }
        }
    }

    private void smallButton(GuiGraphicsExtractor g, int mx, int my, int bx, int by, Identifier icon) {
        boolean hover = in(mx, my, bx, by, 12, 12);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, hover ? BUTTON_HL : BUTTON, bx, by, 12, 12);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, icon, bx + 2, by + 2, 8, 8);
    }

    // ---- the category row: "all" and the station's categories, 20 px apart; scrolls when they do not fit

    /** Cells in the row: "all" and one per category. */
    private int categoryCells() {
        return station.categories().length + 1;
    }

    private int categoryRowRight() {
        return x + w - PAD;
    }

    /** True if not every cell fits: the row then has an arrow at each end and scrolls. */
    private boolean categoryOverflow() {
        return categoryCells() * 20 - 2 > categoryRowRight() - gridX;
    }

    private int categoryVisible() {
        int width = categoryRowRight() - gridX - (categoryOverflow() ? 20 : 0);
        return Math.max(1, Math.min(categoryCells(), (width + 2) / 20));
    }

    private int categoryFirstX() {
        return gridX + (categoryOverflow() ? 10 : 0);
    }

    private void clampCategoryScroll() {
        categoryScroll = Math.max(0, Math.min(categoryScroll, categoryCells() - categoryVisible()));
    }

    /** Scrolls the row so that the selected category is in view (on open, and when the index arrives). */
    private void revealCategory() {
        int cell = selectedCategory + 1;
        int visible = categoryVisible();
        if (cell < categoryScroll) {
            categoryScroll = cell;
        } else if (cell >= categoryScroll + visible) {
            categoryScroll = cell - visible + 1;
        }
        clampCategoryScroll();
    }

    /** Only the drawn cells (18 px wide) and the arrows react; everything else of the row does nothing. */
    private void clickCategoryRow(double mx) {
        if (index == null) {
            return;
        }
        int visible = categoryVisible();
        if (categoryOverflow()) {
            if (mx >= gridX && mx < gridX + 10) {
                categoryScroll -= visible;
                clampCategoryScroll();
                return;
            }
            if (mx >= categoryRowRight() - 10 && mx < categoryRowRight()) {
                categoryScroll += visible;
                clampCategoryScroll();
                return;
            }
        }
        double rel = mx - categoryFirstX();
        int v = (int) Math.floor(rel / 20);
        if (rel < 0 || v >= visible || rel - v * 20 >= 18) {
            return;
        }
        int cell = categoryScroll + v;
        if (cell >= categoryCells()) {
            return;
        }
        selectedCategory = cell - 1;
        universe = universeOf(index, activeCategories());
        rebuild(false);
    }

    private void renderCategoryRow(GuiGraphicsExtractor g, int mx, int my) {
        clampCategoryScroll();
        int visible = categoryVisible();
        int n = station.categories().length;
        for (int v = 0; v < visible && categoryScroll + v <= n; v++) {
            int i = categoryScroll + v - 1;
            int cx = categoryFirstX() + v * 20;
            boolean selected = i == selectedCategory;
            boolean hover = in(mx, my, cx, categoryRowY, 18, 18);
            g.fill(cx, categoryRowY, cx + 18, categoryRowY + 18, selected ? 0xFF8B8B8B : hover ? 0xFF6B6B6B : 0xFF4A4A4A);
            if (i < 0) {
                g.centeredText(font, "*", cx + 9, categoryRowY + 5, 0xFFFFFFFF);
                if (hover) tooltip.add(Component.translatable("fastcraftbook.category.all"));
            } else {
                int cat = station.categories()[i];
                RecipeViewer viewer = BookRuntime.viewer();
                Object category = index != null && viewer != null ? index.categoryHandle[cat] : null;
                ItemStack icon = categoryIcon(cat, viewer, category);
                if (!icon.isEmpty()) {
                    g.item(icon, cx + 1, categoryRowY + 1);
                } else if (category != null) {
                    viewer.drawCategoryIcon(g, category, cx + 1, categoryRowY + 1);
                }
                if (hover && category != null) tooltip.add(viewer.categoryTitle(category));
            }
        }
        if (categoryOverflow()) {
            g.text(font, "<", gridX + 1, categoryRowY + 5, categoryScroll > 0 ? 0xFFFFFFFF : 0xFF606060);
            g.text(font, ">", categoryRowRight() - 6, categoryRowY + 5,
                    categoryScroll + visible < categoryCells() ? 0xFFFFFFFF : 0xFF606060);
        }
    }

    private static RecipeIndex iconIndex;
    private static ItemStack[] icons = new ItemStack[0];

    /** First catalyst of a category, looked up once per category and index. */
    private ItemStack categoryIcon(int cat, @Nullable RecipeViewer viewer, @Nullable Object category) {
        if (category == null || viewer == null || index == null) {
            return ItemStack.EMPTY;
        }
        if (iconIndex != index) {
            iconIndex = index;
            icons = new ItemStack[index.categoryCount()];
        }
        if (cat < 0 || cat >= icons.length) {
            return ItemStack.EMPTY;
        }
        if (icons[cat] == null) {
            try {
                icons[cat] = viewer.categoryCatalyst(category);
            } catch (RuntimeException e) {
                icons[cat] = ItemStack.EMPTY;
            }
        }
        return icons[cat];
    }

    private void renderTabs(GuiGraphicsExtractor g, int mx, int my) {
        List<CreativeModeTab> tabs = CreativeTabFilter.tabs();
        boolean arrows = !verticalTabs && !bool(RBIP_HIDE_TAB_PAGE_BUTTONS);
        int visible = tabsVisible(arrows);
        tabScroll = Math.max(0, Math.min(tabScroll, Math.max(0, tabs.size() + 2 - visible)));
        int shaded = 0;
        if (tabShade.length < visible) {
            tabShade = new int[visible];
        }
        for (int v = 0; v < visible; v++) {
            int i = tabScroll + v - 2; // -2 = favorites, -1 = all
            if (i >= tabs.size()) break;
            int[] pos = tabPos(v, arrows);
            CreativeModeTab tab = i < 0 ? null : tabs.get(i);
            boolean selected = i == -2 ? favoritesTab : !favoritesTab && tab == selectedTab;
            boolean hover = in(mx, my, pos[0], pos[1], 18, 18);
            g.fill(pos[0], pos[1], pos[0] + 18, pos[1] + 18, selected ? 0xFF8B8B8B : hover ? 0xFF6B6B6B : 0xFF4A4A4A);
            if (i == -2) {
                sprite(g, STAR, pos[0] + 4, pos[1] + 4, 10, 10);
                boolean empty = favoritesEmpty();
                if (empty) {
                    tabShade[shaded++] = v;
                }
                if (hover) {
                    tooltip.add(Component.translatable("fastcraftbook.tab.favorites"));
                    if (empty) {
                        tooltip.add(Component.translatable("fastcraftbook.tab.empty").withStyle(ChatFormatting.GRAY));
                    }
                }
            } else if (tab == null) {
                g.centeredText(font, "*", pos[0] + 9, pos[1] + 5, 0xFFFFFFFF);
                if (hover) tooltip.add(Component.translatable("fastcraftbook.tab.all"));
            } else {
                g.item(CreativeTabFilter.icon(tab), pos[0] + 1, pos[1] + 1);
                boolean empty = isTabEmpty(tab);
                if (empty) {
                    tabShade[shaded++] = v;
                }
                if (hover) {
                    tooltip.add(tab.getDisplayName());
                    if (empty) {
                        tooltip.add(Component.translatable("fastcraftbook.tab.empty").withStyle(ChatFormatting.GRAY));
                    }
                }
            }
        }
        for (int k = 0; k < shaded; k++) {
            int[] pos = tabPos(tabShade[k], arrows);
            // overlay render type: drawn over the item regardless of the item's depth
            g.fill(pos[0], pos[1], pos[0] + 18, pos[1] + 18, 0xC0303030);
        }
        if (arrows) {
            int ay = tabRowY + 4;
            g.text(font, "<", x + PAD + 1, ay, tabScroll > 0 ? 0xFFFFFFFF : 0xFF606060);
            g.text(font, ">", x + w - PAD - 6, ay, tabScroll + visible < tabs.size() + 2 ? 0xFFFFFFFF : 0xFF606060);
        }
    }

    /** True if no favorite passes the filters here (station, search); false while that is unknown. */
    private boolean favoritesEmpty() {
        if (tabRequest == null || list == null || index == null) {
            return false;
        }
        Boolean known = tabEmpty.get(null);
        if (known != null) {
            return known;
        }
        if (tabResults == null) {
            tabResults = list.acceptedResults(tabRequest, universe);
        }
        boolean empty = true;
        for (int item : FavoriteManager.favoriteItems(index)) {
            if (item >= 0 && (item >>> 6) < tabResults.length && RecipeIndex.bit(tabResults, item)) {
                empty = false;
                break;
            }
        }
        tabEmpty.put(null, empty); // the favorites tab under the key null
        return empty;
    }

    /** True if no listed recipe here has a result in this tab; false while that is unknown. */
    private boolean isTabEmpty(CreativeModeTab tab) {
        if (tabRequest == null || list == null) {
            return false;
        }
        Boolean known = tabEmpty.get(tab);
        if (known != null) {
            return known;
        }
        long[] items = CreativeTabFilter.itemsIfBuilt(tab);
        if (items == null) {
            return false; // tab contents not built yet: never build them just for this
        }
        if (tabResults == null) {
            tabResults = list.acceptedResults(tabRequest, universe);
        }
        boolean empty = true;
        for (int i = 0, n = Math.min(items.length, tabResults.length); i < n && empty; i++) {
            empty = (items[i] & tabResults[i]) == 0;
        }
        tabEmpty.put(tab, empty);
        return empty;
    }

    private int tabsVisible(boolean arrows) {
        if (verticalTabs) {
            return Math.max(1, (footerY - gridY) / 20);
        }
        int width = (x + w - PAD) - (x + PAD) - (arrows ? 20 : 0);
        return Math.max(1, width / 20);
    }

    private int[] tabPos(int v, boolean arrows) {
        if (verticalTabs) {
            return new int[]{x + PAD, gridY + v * 20};
        }
        return new int[]{x + PAD + (arrows ? 10 : 0) + v * 20, tabRowY};
    }

    /**
     * Empty page. If only the 2x2 grid filter of the inventory hides everything, say so and offer
     * to list all recipes here instead of leaving a blank page that looks like missing recipes.
     */
    private void renderEmpty(GuiGraphicsExtractor g, int mx, int my) {
        int width = cols * CELL;
        int cx = gridX + width / 2;
        BookList.Request req = lastRequest;
        if (req == null) {
            return;
        }
        if (req.favoritesOnly) {
            int ty = gridY + 6;
            for (var line : font.split(Component.translatable("fastcraftbook.tab.favorites.empty",
                    Keys.FAVORITE.getTranslatedKeyMessage()), width - 6)) {
                g.text(font, line, cx - font.width(line) / 2, ty, 0xFFC0C0C0);
                ty += 10;
            }
            return;
        }
        if (SEARCH.lastPending() && ITEM_SEARCH.tooltipProgress() >= 0) {
            int pct = (int) (ITEM_SEARCH.tooltipProgress() * 100);
            int ty = gridY + 6;
            for (var line : font.split(Component.translatable("fastcraftbook.search.readingTooltips", pct), width - 6)) {
                g.text(font, line, cx - font.width(line) / 2, ty, 0xFFC0C0C0);
                ty += 10;
            }
            return;
        }
        if (emptyCraftable == null) {
            // does only the craftable-only switch hide everything?
            emptyCraftable = req.craftableOnly && list.anyAccepted(req, universe);
        }
        if (emptyFits == null) {
            BookList.Request wide = req.copy();
            wide.fits = null;
            emptyFits = req.fits != null && list.anyAccepted(wide, universe);
        }
        String text;
        String button;
        if (emptyCraftable) {
            text = "fastcraftbook.empty.craftable";
            button = "fastcraftbook.empty.showUncraftable";
        } else if (emptyFits) {
            text = "fastcraftbook.empty.fits2x2";
            button = "fastcraftbook.empty.showAll";
        } else {
            g.centeredText(font, Component.translatable("fastcraftbook.empty"), cx, gridY + 20, 0xFFA0A0A0);
            return;
        }
        emptyButtonShowsAll = !emptyCraftable;
        int ty = gridY + 6;
        for (var line : font.split(Component.translatable(text), width - 6)) {
            g.text(font, line, cx - font.width(line) / 2, ty, 0xFFC0C0C0);
            ty += 10;
        }
        Component label = Component.translatable(button);
        int bw = Math.min(width - 4, font.width(label) + 10);
        int bx = cx - bw / 2;
        int by = ty + 4;
        boolean hover = in(mx, my, bx, by, bw, 14);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, hover ? BUTTON_HL : BUTTON, bx, by, bw, 14);
        g.centeredText(font, label, cx, by + 3, 0xFFFFFFFF);
        if (hover) {
            tooltip.add(Component.translatable(button + ".tooltip").withStyle(ChatFormatting.GRAY));
        }
        emptyButton = new int[]{bx, by, bw, 14};
    }

    private void renderGrid(GuiGraphicsExtractor g, int mx, int my, int step) {
        BookList l = list;
        RecipeIndex idx = index;
        CraftabilityState st = BookRuntime.state();
        if (l == null || idx == null || st == null) {
            return;
        }
        emptyButton = null;
        if (l.size() == 0) {
            renderEmpty(g, mx, my);
            return;
        }
        int offset = animation.offset(cols * CELL);
        if (offset != 0) {
            g.enableScissor(gridX, gridY, gridX + cols * CELL, gridY + rows * CELL);
        }
        int start = page * pageSize();
        int end = Math.min(l.size(), start + pageSize());
        ItemStack carried = screen.getMenu().getCarried();
        int carriedItem = carried.isEmpty() ? -1 : BuiltInRegistries.ITEM.getId(carried.getItem());
        boolean partialMarking = bool(PARTIAL_MARKING_ENABLED);
        boolean onlyCarrying = bool(PARTIAL_ONLY_WHEN_CARRYING);
        boolean bounce = bool(NEW_RECIPES_ENABLE_BOUNCE);
        boolean hideIncompatibleMark = bool(HIDE_INCOMPATIBLE_MARK);
        int n = end - start;
        if (cellFlags.length < n) {
            cellFlags = new int[n];
            cellBob = new int[n];
            cellStacks = new ItemStack[n];
        }
        // Three passes, each in a stratum of its own: slot backgrounds, icons, then counts and markers.
        // Since 1.21.6 vanilla places every element on a layer by scanning the elements of the current
        // stratum for an overlap (GuiRenderState.findAppropriateNode), linear per element, so a stratum
        // with n elements costs O(n^2). One stratum for the whole fullscreen grid (~1500 elements) cost
        // ~3 ms per frame; a stratum per pass keeps each scan to one kind of element.
        // pass 1: slot backgrounds and hover state
        for (int i = start; i < end; i++) {
            int e = l.entryAt(i);
            int slot = i - start;
            int cx = gridX + (slot % cols) * CELL + offset;
            int cy = gridY + (slot / cols) * CELL;
            boolean craftable = l.isEntryCraftable(e);
            boolean via = !craftable && l.isEntryViaIntermediates(e);
            int recipe = displayedMember(l, e, craftable, via, step);
            boolean many = l.entryLength(e) > 1;
            // the entry of an open popup stays hovered, otherwise the popup closes and reopens every frame
            boolean hover = (popupEntry < 0 || popupEntry == e) && in(mx, my, cx, cy, CELL, CELL) && offset == 0;

            int bob = 0;
            RecipeHolder<?> holder = idx.recipeHandle[recipe] instanceof RecipeHolder<?> rh ? rh : null;
            boolean isNew = holder != null && VanillaRecipeBook.willHighlight(holder);
            if (isNew && bounce) {
                bob = (int) Math.round(Math.sin((System.currentTimeMillis() % 1000) / 1000.0 * Math.PI * 2) * 1.5);
            }
            boolean ok = craftable || via;
            sprite(g, ok ? (many ? SLOT_MANY_OK : SLOT_OK) : (many ? SLOT_MANY_NO : SLOT_NO), cx, cy + bob, CELL, CELL);
            ItemStack stack = ResultStacks.shown(idx, recipe);

            boolean partial = !craftable && !via && partialMarking && st.isPartial(recipe)
                    && (!onlyCarrying || (carriedItem >= 0 && usesItem(idx, recipe, carriedItem)));
            boolean incompatible = isIncompatible(idx, recipe);
            cellStacks[slot] = stack;
            cellBob[slot] = bob;
            cellFlags[slot] = (via ? CELL_VIA : 0) | (partial ? CELL_PARTIAL : 0)
                    | (incompatible && !hideIncompatibleMark ? CELL_INCOMPATIBLE : 0)
                    | ((l.flags(e) & BookList.FLAG_FAVORITE) != 0 ? CELL_FAVORITE : 0)
                    | (hover && bool(FAVORITE_STAR) ? CELL_STAR_BUTTON : 0)
                    | (isNew ? CELL_NEW : 0) | (hover ? CELL_HOVER : 0);

            if (hover) {
                hoveredEntry = e;
                hoveredRecipe = recipe;
                if (isNew) {
                    VanillaRecipeBook.removeHighlight(holder);
                }
                if (popupEntry != e) { // the popup has its own tooltips; this one would cover it
                    buildTooltip(idx, st, l, e, recipe, stack, craftable, partial, incompatible);
                }
                if (bool(AUTO_FILL_GHOST_RECIPE) && !incompatible) {
                    GhostRecipeFiller.show(screen.getMenu(), idx.recipeHandle[recipe], false);
                }
                if (many && bool(ALTERNATIVE_ON_HOVER) && enumValue(ALTERNATIVE_SPLIT_MODE) != SplitMode.FULL) {
                    openPopup(e, cx, cy);
                }
            }
        }
        // pass 2: icons
        g.nextStratum();
        for (int slot = 0; slot < n; slot++) {
            g.item(cellStacks[slot], gridX + (slot % cols) * CELL + offset + 4, gridY + (slot / cols) * CELL + 4 + cellBob[slot]);
        }
        // pass 3: counts and markers, one element each where possible (see above)
        g.nextStratum();
        int viaColor = viaColor();
        for (int slot = 0; slot < n; slot++) {
            int cx = gridX + (slot % cols) * CELL + offset;
            int cy = gridY + (slot / cols) * CELL;
            int bob = cellBob[slot];
            int f = cellFlags[slot];
            g.itemDecorations(font, cellStacks[slot], cx + 4, cy + 4 + bob, (f & CELL_HOVER) != 0 ? amountText(hoveredRecipe) : null);
            if ((f & CELL_VIA) != 0) {
                // craftable via intermediates: colored frame inside the slot
                g.blitSprite(RenderPipelines.GUI_TEXTURED, VIA_FRAME, cx + 1, cy + 1 + bob, CELL - 2, CELL - 2, viaColor);
            }
            if ((f & CELL_PARTIAL) != 0) {
                // "you have some of the ingredients": amber corner
                sprite(g, PARTIAL_CORNER, cx + 2, cy + 2, 5, 5);
            }
            if ((f & CELL_INCOMPATIBLE) != 0) {
                sprite(g, SWITCH_CROSS, cx + CELL - 9, cy + 2, 8, 6);
            }
            if ((f & CELL_FAVORITE) != 0) {
                sprite(g, STAR_SMALL, cx + CELL - 7, cy + CELL - 7, 6, 6);
            } else if ((f & CELL_STAR_BUTTON) != 0) {
                sprite(g, STAR_SMALL_OFF, cx + CELL - 7, cy + CELL - 7, 6, 6);
            }
            if ((f & CELL_NEW) != 0) {
                g.fill(cx + 2, cy + CELL - 4, cx + 5, cy + CELL - 2, 0xFF55FF55);
            }
            if ((f & CELL_HOVER) != 0) {
                g.fill(cx + 1, cy + 1, cx + CELL - 1, cy + CELL - 1, 0x40FFFFFF);
            }
        }
        java.util.Arrays.fill(cellStacks, 0, n, null);
        if (offset != 0) {
            g.disableScissor();
        }
    }

    // per visible cell, reused every frame (renderGrid draws in passes)
    private static final int CELL_VIA = 1, CELL_PARTIAL = 2, CELL_INCOMPATIBLE = 4, CELL_FAVORITE = 8, CELL_NEW = 16,
            CELL_HOVER = 32, CELL_STAR_BUTTON = 64;
    private int[] cellFlags = new int[0];
    private int[] cellBob = new int[0];
    private ItemStack[] cellStacks = new ItemStack[0];
    private int[] tabShade = new int[0];

    /** The alternative an entry shows and crafts right now. */
    private int displayedMember(BookList l, int e, int step) {
        boolean craftable = l.isEntryCraftable(e);
        return displayedMember(l, e, craftable, !craftable && l.isEntryViaIntermediates(e), step);
    }

    private int displayedMember(BookList l, int e, boolean craftable, boolean via, int step) {
        int len = l.entryLength(e);
        if (len == 1) {
            return l.member(e, 0);
        }
        boolean locked = CycleLock.lockedAtStep(); // sampled by CycleLock.step() just before: one key query per frame
        if (via && !locked) {
            return preferred(l, e, true);
        }
        if (craftable && !locked) {
            return preferred(l, e, false);
        }
        if (craftable) {
            // cycle lock held: the mouse wheel steps through the craftable members
            int craftableCount = 0;
            for (int k = 0; k < len; k++) {
                if (l.isRecipeCraftable(l.member(e, k))) craftableCount++;
            }
            int pick = CycleLock.pick(step, craftableCount);
            for (int k = 0; k < len; k++) {
                if (l.isRecipeCraftable(l.member(e, k)) && pick-- == 0) {
                    return l.member(e, k);
                }
            }
        }
        return l.member(e, CycleLock.pick(step, len));
    }

    /**
     * The alternative an entry craftable directly (or via intermediates) shows and crafts: always the same one, so a click never
     * depends on when it happens. The item's own recipe (recipe id namespace = item namespace,
     * e.g. minecraft:stick from planks) wins over extra recipes a pack adds for the same result
     * (e.g. 16 sticks from logs), and a conversion (item silo to item vault) is only taken when
     * nothing else works ({@link RecipePreference}); among equals the first one in base order.
     */
    private int preferred(BookList l, int e, boolean via) {
        int best = -1;
        for (int k = 0; k < l.entryLength(e); k++) {
            int r = l.member(e, k);
            if (best >= 0 && RecipePreference.rank(index, r) >= RecipePreference.rank(index, best)) {
                continue;
            }
            if (via ? l.isRecipeViaIntermediates(r) : l.isRecipeCraftable(r)) {
                best = r;
            }
        }
        return best >= 0 ? best : l.member(e, 0);
    }

    private static boolean usesItem(RecipeIndex idx, int recipe, int item) {
        for (int s = idx.recipeSlotOffsets[recipe]; s < idx.recipeSlotOffsets[recipe + 1]; s++) {
            if (idx.ingredientContainsItem(idx.recipeSlotIng[s], item)) {
                return true;
            }
        }
        return false;
    }

    /** Shown but not craftable at this station (grid too small / no handler). */
    private boolean isIncompatible(RecipeIndex idx, int recipe) {
        if (station.grid() == StationResolver.Grid.SMALL && !RecipeIndex.bit(idx.fits2x2, recipe)) {
            return true;
        }
        int cat = idx.recipeCategoryId[recipe];
        for (int c : station.categories()) {
            if (c == cat) return false;
        }
        return true;
    }

    /** Craftable here only thanks to the open terminal's storage network. */
    private static boolean needsNetwork(int recipe) {
        int[] net = BookRuntime.networkCounts();
        ExactMatcher m = BookRuntime.matcher();
        return net != null && m != null && !m.checkWithout(recipe, net);
    }

    private static final int MISSING_LINES = 5;
    private List<ExactMatcher.Missing> missing = List.of();
    private int missingRecipe = -1;
    private long missingCounts;
    private @Nullable ExactMatcher missingMatcher;

    /**
     * Names the ingredients that are missing for one craft and how many of each (M38). An ingredient that accepts several
     * items shows one of them in turn, like the ghost items. False if there is nothing to name.
     */
    private boolean addMissing(RecipeIndex idx, CraftabilityState st, int recipe) {
        ExactMatcher m = BookRuntime.matcher();
        if (m == null || st.index != idx) {
            return false;
        }
        if (m != missingMatcher || recipe != missingRecipe || st.countsVersion() != missingCounts) {
            missing = m.missing(recipe); // once per hovered recipe and inventory change, not per frame
            missingMatcher = m;
            missingRecipe = recipe;
            missingCounts = st.countsVersion();
        }
        if (missing.isEmpty()) {
            return false;
        }
        tooltip.add(Component.translatable("fastcraftbook.tooltip.missingHeader").withStyle(ChatFormatting.GOLD));
        // six lines are shown in full: "and 1 more" would take the same room
        int shown = missing.size() <= MISSING_LINES + 1 ? missing.size() : MISSING_LINES;
        for (int i = 0; i < shown; i++) {
            ExactMatcher.Missing x = missing.get(i);
            int from = idx.ingItemOffsets[x.ingredient()];
            int n = idx.ingItemOffsets[x.ingredient() + 1] - from;
            Component name = n == 0 ? Component.literal("?")
                    : ResultStacks.stackOf(idx.ingItemValues[from + CycleLock.pick(CycleLock.step(), n)]).getHoverName();
            if (n > 1) {
                name = Component.translatable("fastcraftbook.tooltip.missingSimilar", name);
            }
            int have = x.need() - x.missing();
            tooltip.add((have > 0 ? Component.translatable("fastcraftbook.tooltip.missingSome", x.missing(), name, have, x.need())
                    : Component.translatable("fastcraftbook.tooltip.missingItem", x.missing(), name)).withStyle(ChatFormatting.GRAY));
        }
        if (shown < missing.size()) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.missingMore", missing.size() - shown)
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    private void buildTooltip(RecipeIndex idx, CraftabilityState st, BookList l, int e, int recipe, ItemStack stack,
                              boolean craftable, boolean partial, boolean incompatible) {
        tooltipStack = stack;
        tooltip.addAll(Screen.getTooltipFromItem(mc, stack));
        if (!station.transfer()) {
            RecipeViewer v = BookRuntime.viewer();
            tooltip.add(Component.translatable("fastcraftbook.tooltip.noTransfer", v == null ? "" : v.displayName())
                    .withStyle(ChatFormatting.GOLD));
        }
        if (station.categories().length > 1) {
            RecipeViewer viewer = BookRuntime.viewer();
            Object cat = idx.categoryHandle[idx.recipeCategoryId[recipe]];
            if (viewer != null && cat != null) {
                tooltip.add(viewer.categoryTitle(cat).copy().withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        if (incompatible && !bool(HIDE_INCOMPATIBLE_MARK)) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.incompatible").withStyle(ChatFormatting.RED));
        } else if (!craftable && l.isRecipeViaIntermediates(recipe)) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.intermediates").withStyle(ChatFormatting.LIGHT_PURPLE));
            List<IntermediatePlanner.Step> plan = planner == null ? null : planner.plan(recipe, Math.max(1, amountOf(recipe)));
            if (plan != null) {
                for (int k = 0; k < plan.size() - 1; k++) {
                    IntermediatePlanner.Step s = plan.get(k);
                    tooltip.add(Component.translatable("fastcraftbook.tooltip.intermediateStep",
                            s.times() * idx.recipeResultCount[s.recipe()], ResultStacks.get(idx, s.recipe()).getHoverName())
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        } else if (craftable) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.craftable").withStyle(ChatFormatting.GREEN));
            if (needsNetwork(recipe)) {
                tooltip.add(Component.translatable("fastcraftbook.tooltip.fromNetwork").withStyle(ChatFormatting.DARK_AQUA));
            }
        } else if (addMissing(idx, st, recipe)) {
            // the lines are in the tooltip
        } else if (partial) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.partial", st.satisfied(recipe), st.required(recipe))
                    .withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.missing").withStyle(ChatFormatting.GRAY));
        }
        if (amountOf(recipe) > 0) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.amount", amountItems(recipe)).withStyle(ChatFormatting.YELLOW));
        }
        if (l.entryLength(e) > 1) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.alternatives", l.entryLength(e)).withStyle(ChatFormatting.GRAY));
        }
        if (bool(SHOW_MOD_NAME)) {
            String ns = idx.recipeModId[recipe];
            if (!ns.isEmpty()) {
                tooltip.add(Component.literal(ModNameProvider.name(ns)).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
            }
        }
        if (FavoriteManager.isFavorite(idx, recipe)) {
            tooltip.add(Component.translatable("fastcraftbook.tooltip.favorite").withStyle(ChatFormatting.YELLOW));
        }
        if (Minecraft.getInstance().hasShiftDown()) {
            int step = intValue(AMOUNT_STEP_CTRL);
            int shiftStep = intValue(AMOUNT_STEP_SHIFT);
            if (step + shiftStep > 0 && amountAllowed(idx, recipe)) {
                tooltip.add(Component.translatable("fastcraftbook.tooltip.amountKeys", step, shiftStep).withStyle(ChatFormatting.DARK_GRAY));
            }
            tooltip.add(Component.translatable("fastcraftbook.tooltip.keys", Keys.FAVORITE.getTranslatedKeyMessage(),
                    Keys.RECIPE_VIEW.getTranslatedKeyMessage(), Keys.USAGE_VIEW.getTranslatedKeyMessage(),
                    Keys.CYCLE_LOCK.getTranslatedKeyMessage()).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private void openPopup(int entry, int cx, int cy) {
        if (popupEntry == entry || list == null) {
            return;
        }
        popupEntry = entry;
        int len = list.entryLength(entry);
        popupCols = Math.min(len, 5);
        int popupRows = (len + popupCols - 1) / popupCols;
        int pw = popupCols * CELL + 8;
        int ph = popupRows * CELL + 8;
        popupX = Math.min(cx - 4, screen.width - pw - 2);
        popupY = cy + CELL;
        if (popupY + ph > screen.height - 2) {
            popupY = cy - ph;
        }
        popupX = Math.max(2, popupX);
        popupY = Math.max(2, popupY);
    }

    private int[] popupRect() {
        int len = list == null || popupEntry < 0 ? 0 : list.entryLength(popupEntry);
        int r = (len + popupCols - 1) / Math.max(1, popupCols);
        return new int[]{popupX, popupY, popupCols * CELL + 8, r * CELL + 8};
    }

    private void renderPopup(GuiGraphicsExtractor g, int mx, int my, int step) {
        BookList l = list;
        RecipeIndex idx = index;
        if (l == null || idx == null) {
            popupEntry = -1;
            return;
        }
        int[] r = popupRect();
        // drawn after the grid: its background covers the grid's icons and counts below it
        sprite(g, BG, r[0], r[1], r[2], r[3]);
        int len = l.entryLength(popupEntry);
        int hoveredCell = -1;
        for (int k = 0; k < len; k++) {
            int recipe = l.member(popupEntry, k);
            int cx = r[0] + 4 + (k % popupCols) * CELL;
            int cy = r[1] + 4 + (k / popupCols) * CELL;
            boolean ok = l.isRecipeCraftable(recipe);
            sprite(g, ok ? SLOT_OK : SLOT_NO, cx, cy, CELL, CELL);
            ItemStack stack = ResultStacks.shown(idx, recipe);
            g.item(stack, cx + 4, cy + 4);
            if (in(mx, my, cx, cy, CELL, CELL)) {
                hoveredCell = k;
                hoveredEntry = popupEntry;
                hoveredRecipe = recipe;
                tooltip.clear();
                CraftabilityState st = BookRuntime.state();
                if (st != null) {
                    buildTooltip(idx, st, l, popupEntry, recipe, stack, ok, false, isIncompatible(idx, recipe));
                }
                if (bool(AUTO_FILL_GHOST_RECIPE) && !isIncompatible(idx, recipe)) {
                    GhostRecipeFiller.show(screen.getMenu(), idx.recipeHandle[recipe], false);
                }
            }
        }
        int hovered = hoveredCell;
        for (int k = 0; k < len; k++) {
            int cx = r[0] + 4 + (k % popupCols) * CELL;
            int cy = r[1] + 4 + (k / popupCols) * CELL;
            g.itemDecorations(font, ResultStacks.shown(idx, l.member(popupEntry, k)), cx + 4, cy + 4,
                    k == hovered ? amountText(l.member(popupEntry, k)) : null);
            if (k == hovered) {
                g.fill(cx + 1, cy + 1, cx + CELL - 1, cy + CELL - 1, 0x40FFFFFF);
            }
        }
        // close the hover popup when the mouse left both the popup and its entry
        if (bool(ALTERNATIVE_ON_HOVER) && !in(mx, my, r[0], r[1], r[2], r[3]) && hoveredEntry != popupEntry) {
            popupEntry = -1;
        }
    }

    private void renderFooter(GuiGraphicsExtractor g, int mx, int my) {
        int pages = pageCount();
        int fy = footerY + 2;
        boolean wrap = bool(SCROLL_AROUND);
        if (pages > 1) {
            int bx = x + PAD;
            boolean canBack = wrap || page > 0;
            boolean canFwd = wrap || page < pages - 1;
            if (canBack) g.blitSprite(RenderPipelines.GUI_TEXTURED, in(mx, my, bx, fy, 12, 17) ? PAGE_BACK_HL : PAGE_BACK, bx, fy, 12, 17);
            int fx = x + PAD + 16 + pagerTextWidth() + 4;
            if (canFwd) g.blitSprite(RenderPipelines.GUI_TEXTURED, in(mx, my, fx, fy, 12, 17) ? PAGE_FWD_HL : PAGE_FWD, fx, fy, 12, 17);
            String text = (page + 1) + "/" + pages;
            if (font.width(text) > pagerTextWidth() + 2) {
                text = String.valueOf(page + 1); // two columns: "12/217" would run into the arrows
            }
            g.centeredText(font, text, x + PAD + 16 + pagerTextWidth() / 2, fy + 5, 0xFFFFFFFF);
        }
        fy = buttonsY();
        int[] fb = footerButtons();
        if (fb[SORT_X] >= 0) {
            int sx = fb[SORT_X];
            int sw = fb[SORT_W];
            boolean hover = in(mx, my, sx, fy, sw, 16);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, hover ? OWN_SWITCH_OFF_HL : OWN_SWITCH_OFF, sx, fy, sw, 16);
            g.text(font, SORT_LABEL, sx + (sw - font.width(SORT_LABEL) + 1) / 2, fy + 4, 0xFFFFFFFF);
            if (hover) {
                tooltip.add(Component.translatable("fastcraftbook.sort"));
                tooltip.add(Component.translatable("fastcraftbook.sort.explain").withStyle(ChatFormatting.GRAY));
            }
        }
        if (fb[CRAFTABLE_X] >= 0) {
            boolean on = bool(CRAFTABLE_ONLY_ENABLED);
            boolean hover = in(mx, my, fb[CRAFTABLE_X], fy, fb[CRAFTABLE_W], 16);
            drawSwitch(g, fb[CRAFTABLE_X], fy, fb[CRAFTABLE_W], on, hover, craftableOnlyIcon(),
                    on ? SWITCH_CHECK : SWITCH_CROSS, on ? 9 : 8);
            if (hover) {
                tooltip.add(Component.translatable(on ? "fastcraftbook.craftableOnly.on" : "fastcraftbook.craftableOnly.off"));
                tooltip.add(Component.translatable("fastcraftbook.craftableOnly.explain").withStyle(ChatFormatting.GRAY));
            }
        }
        if (fb[INSTANT_X] >= 0) {
            InstantCraftMode mode = instantMode();
            boolean hover = in(mx, my, fb[INSTANT_X], fy, fb[INSTANT_W], 16);
            drawSwitch(g, fb[INSTANT_X], fy, fb[INSTANT_W], mode != InstantCraftMode.OFF, hover, instantCraftIcon(),
                    switch (mode) {
                        case OFF -> SWITCH_CROSS;
                        case INTERMEDIATES -> SWITCH_CHAIN;
                        case INSTANT -> SWITCH_CHECK;
                    }, mode == InstantCraftMode.INSTANT ? 9 : 8);
            if (hover) {
                String key = "fastcraftbook.instant." + mode.name().toLowerCase(java.util.Locale.ROOT);
                tooltip.add(Component.translatable(key));
                tooltip.add(Component.translatable(key + ".explain").withStyle(ChatFormatting.GRAY));
                if (mode == InstantCraftMode.INSTANT) {
                    int items = intValue(INSTANT_CRAFT_SHIFT_AMOUNT);
                    tooltip.add((items > 0 ? Component.translatable("fastcraftbook.instant.shift", items)
                            : Component.translatable("fastcraftbook.instant.shift.all")).withStyle(ChatFormatting.GRAY));
                }
                tooltip.add(Component.translatable("fastcraftbook.instant.click." + mode.next().name().toLowerCase(java.util.Locale.ROOT))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        renderVerifyHint(g, footerY + 2, pages);
    }

    /** Top of the footer's sort button and switches. */
    private int buttonsY() {
        return footerY + 2 + (pagerRow ? PAGER_ROW_H : 0);
    }

    /** Right end of the pager's room. */
    private int pagerRight() {
        return pagerRow ? x + w - PAD : footerButtonsLeft();
    }

    /** Centre of the move (false) or size (true) button (in-game test). */
    public int[] debugLayoutButton(boolean resize) {
        int[] r = resize ? resizeButtonRect() : moveButtonRect();
        return new int[]{r[0] + CORNER / 2, r[1] + CORNER / 2};
    }

    /** {x, y, w, h} of the panel and the number of grid columns (in-game test). */
    public int[] debugPanelRect() {
        return new int[]{x, y, w, h, cols};
    }

    public boolean debugPanelLeft() {
        return shown.left();
    }

    /** Whether the panel has room beside the container (in-game test). */
    public boolean debugSideAvailable() {
        return sideAvailable;
    }

    public boolean debugDragging() {
        return drag != null;
    }

    /** The key under which this screen's layout is remembered (in-game test). */
    public String debugLayoutKey() {
        return layoutKey;
    }

    /** The tooltip lines of the last frame, one per line (in-game test). */
    public String debugTooltipText() {
        StringBuilder sb = new StringBuilder();
        for (Component c : tooltip) {
            sb.append(c.getString()).append('\n');
        }
        return sb.toString();
    }

    /** "Building recipe index... 42 %" while a build runs, "Loading recipe index... 80 %" for a cache load. */
    private static Component indexingText() {
        BuildProgress bp = BookRuntime.progress();
        if (bp == null || bp.kind() == BuildProgress.Kind.VERIFY) {
            String waiting = BookRuntime.waitingViewer();
            if (waiting != null) {
                int percent = BookRuntime.waitingPercent();
                return percent < 0 ? Component.translatable("fastcraftbook.waiting", waiting)
                        : Component.translatable("fastcraftbook.waiting.percent", waiting, percent);
            }
            return Component.translatable("fastcraftbook.indexing");
        }
        return Component.translatable(bp.kind() == BuildProgress.Kind.LOAD ? "fastcraftbook.loading.percent"
                : "fastcraftbook.indexing.percent", bp.percent());
    }

    /**
     * While the index thread compares the recipes taken from the cache file with the viewer's (background check
     * after a cache load), a small gray hint in the footer, between the pager and the buttons. The book works
     * as usual meanwhile. The longer text if it fits, else the short one, else nothing.
     */
    private void renderVerifyHint(GuiGraphicsExtractor g, int fy, int pages) {
        int[] spot = verifyHintSpot(pages);
        CraftProgress crafting = CraftProgress.visible(System.nanoTime());
        drawnProgress = crafting == null ? -1 : crafting.percent();
        if (crafting != null) {
            // the four pixels between the last row and the footer's buttons are free in every layout
            int bw = w - 2 * PAD;
            g.fill(x + PAD, footerY - 2, x + PAD + bw, footerY + 2, 0xFF373737);
            g.fill(x + PAD + 1, footerY - 1, x + PAD + 1 + (bw - 2) * drawnProgress / 100, footerY + 1, 0xFF5FBF3F);
        }
        Component text = crafting != null ? craftingText(spot[2]) : verifyHint(spot[2]);
        if (text != null) {
            g.text(font, text, spot[0], spot[1], 0xFF707070, false);
        }
    }

    /**
     * Where the hint goes: {x, y, room}. In the strip between the grid and the footer when the rows leave one (the
     * footer itself is full of pager and switches in a narrow panel), else in the footer between pager and buttons.
     */
    private int[] verifyHintSpot(int pages) {
        int bottom = gridY + rows * CELL;
        int gap = footerY - 2 - bottom;
        if (gap >= 8) {
            return new int[]{x + PAD, bottom + (gap - 8) / 2 + 1, w - 2 * PAD};
        }
        int left = pages > 1 ? x + PAD + 16 + pagerTextWidth() + 4 + 12 + 6 : x + PAD;
        return new int[]{left, footerY + 2 + 5, pagerRight() - 4 - left};
    }

    /** What the progress bar of a longer craft shows, in words if they fit into {@code room} pixels, else the number, else null. */
    private @Nullable Component craftingText(int room) {
        Component text = Component.translatable("fastcraftbook.crafting", drawnProgress);
        if (font.width(text) > room) {
            text = Component.literal(drawnProgress + " %");
        }
        return font.width(text) <= room ? text : null;
    }

    /** The hint that fits into {@code room} pixels, or null: no check running, or no room. */
    private @Nullable Component verifyHint(int room) {
        BuildProgress bp = BookRuntime.progress();
        if (bp == null || bp.kind() != BuildProgress.Kind.VERIFY) {
            return null;
        }
        Component text = Component.translatable("fastcraftbook.verifying", bp.percent());
        if (font.width(text) > room) {
            text = Component.translatable("fastcraftbook.verifying.short", bp.percent());
        }
        return font.width(text) <= room ? text : null;
    }

    /** What the footer says about the background check now, "" for nothing (in-game test). */
    public String debugVerifyHint() {
        Component c = verifyHint(verifyHintSpot(pageCount())[2]);
        return c == null ? "" : c.getString();
    }

    /** Where the hint would go and how much room it has (in-game test). */
    public String debugVerifyInfo() {
        return java.util.Arrays.toString(verifyHintSpot(pageCount())) + " gap=" + (footerY - 2 - (gridY + rows * CELL)) + " long="
                + font.width(Component.translatable("fastcraftbook.verifying", 35)) + " short="
                + font.width(Component.translatable("fastcraftbook.verifying.short", 35)) + " progress=" + BookRuntime.progress();
    }

    /** What the panel says while there is no index (in-game test). */
    public String debugIndexingText() {
        return indexingText().getString();
    }

    /**
     * One footer switch: the book's own frame, the mark (check or cross, sprites with a shadow) on the left and
     * the icon on the right; compact: the icon alone with the mark over its corner. Both switches are drawn here,
     * so they look the same (the instant craft switch used to be vanilla's filter sprite, whose cross has no
     * shadow and which has no check at all). Mark and frame are sprites, font glyphs for them are missing with
     * some font mods.
     */
    private void drawSwitch(GuiGraphicsExtractor g, int sx, int sy, int sw, boolean on, boolean hover, ItemStack icon,
                            Identifier markSprite, int markW) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, on ? (hover ? OWN_SWITCH_ON_HL : OWN_SWITCH_ON) : (hover ? OWN_SWITCH_OFF_HL : OWN_SWITCH_OFF),
                sx, sy, sw, 16);
        boolean compact = sw < SWITCH_W;
        g.pose().pushMatrix();
        g.pose().translate(sx + (compact ? 2 : 11), sy + 1.5f);
        g.pose().scale(0.8125f, 0.8125f);
        g.item(icon, 0, 0);
        g.pose().popMatrix();
        g.blitSprite(RenderPipelines.GUI_TEXTURED, markSprite, compact ? sx + sw - markW - 1 : sx + 2,
                compact ? sy + 16 - 7 : sy + 5, markW, 6);
    }

    // indices into footerButtons()
    private static final int SORT_X = 0;
    private static final int SORT_W = 1;
    private static final int CRAFTABLE_X = 2;
    private static final int CRAFTABLE_W = 3;
    private static final int INSTANT_X = 4;
    private static final int INSTANT_W = 5;

    /**
     * Places the footer buttons from the right: instant craft switch, craftable only switch, sort button (only
     * with stableOrder, which is what it undoes); x = -1 for a hidden one. The switches get compact (16 px) one
     * after the other when the pager would have too little room; the sort button is left out when even then the
     * pager would not fit.
     */
    private int[] footerButtons() {
        boolean instant = bool(INSTANT_CRAFT_SHOW_BUTTON);
        boolean craftable = bool(CRAFTABLE_ONLY_SHOW_BUTTON);
        int sortW = font.width(SORT_LABEL) + 6;
        int room = w - 2 * PAD - (pagerRow ? 0 : 12 + 4 + font.width("99/99") + 4 + 12 + 2);
        int minRoom = w - 2 * PAD - (pagerRow ? 0 : 12 + 4 + font.width("9/9") + 4 + 12 + 2);
        int[][] widths = {{SWITCH_W, SWITCH_W}, {SWITCH_W, SWITCH_COMPACT_W}, {SWITCH_COMPACT_W, SWITCH_COMPACT_W}};
        if (bool(STABLE_ORDER)) {
            for (int[] v : widths) {
                if (footerWidth(instant, v[0], craftable, v[1], sortW) <= room) {
                    return placeFooter(instant, v[0], craftable, v[1], sortW);
                }
            }
            for (int[] v : widths) {
                if (footerWidth(instant, v[0], craftable, v[1], sortW) <= minRoom) {
                    return placeFooter(instant, v[0], craftable, v[1], sortW);
                }
            }
        }
        for (int[] v : widths) {
            if (footerWidth(instant, v[0], craftable, v[1], 0) <= room) {
                return placeFooter(instant, v[0], craftable, v[1], 0);
            }
        }
        return placeFooter(instant, SWITCH_COMPACT_W, craftable, SWITCH_COMPACT_W, 0);
    }

    private static int footerWidth(boolean instant, int instantW, boolean craftable, int craftableW, int sortW) {
        int total = 0;
        if (instant) total += instantW + 3;
        if (craftable) total += craftableW + 3;
        if (sortW > 0) total += sortW + 3;
        return Math.max(0, total - 3);
    }

    private int[] placeFooter(boolean instant, int instantW, boolean craftable, int craftableW, int sortW) {
        int[] out = {-1, 0, -1, 0, -1, 0};
        int right = x + w - PAD;
        if (instant) {
            out[INSTANT_X] = right - instantW;
            out[INSTANT_W] = instantW;
            right = out[INSTANT_X] - 3;
        }
        if (craftable) {
            out[CRAFTABLE_X] = right - craftableW;
            out[CRAFTABLE_W] = craftableW;
            right = out[CRAFTABLE_X] - 3;
        }
        if (sortW > 0) {
            out[SORT_X] = right - sortW;
            out[SORT_W] = sortW;
        }
        return out;
    }

    /** Left edge of the leftmost footer button, or the right edge of the footer without any. */
    private int footerButtonsLeft() {
        int[] fb = footerButtons();
        int left = x + w - PAD + 3;
        for (int i = 0; i < fb.length; i += 2) {
            if (fb[i] >= 0) {
                left = Math.min(left, fb[i]);
            }
        }
        return left - 3;
    }

    /** Room for the page text; narrower than "999/999" when the footer buttons leave less space. */
    private int pagerTextWidth() {
        int wide = font.width("999/999");
        int room = pagerRight() + (pagerRow ? 0 : 3 - 2) - (x + PAD + 16 + 4 + 12);
        return Math.max(font.width("9/9"), Math.min(wide, room));
    }

    /**
     * Sorts the list again like reopening the screen does (stableOrder keeps entries in place until then):
     * craftable first, then via intermediates, then the rest, favorites on top; back to the first page.
     */
    void sortAgain() {
        sticky = new BookList.StickyOrder();
        list = null;
        rebuild(false);
    }

    void toggleCraftableOnly() {
        FastCraftBookConfig.set(CRAFTABLE_ONLY_ENABLED, !bool(CRAFTABLE_ONLY_ENABLED));
        rebuild(false);
    }

    // ------------------------------------------------------------------ input

    boolean isMouseOver(double mx, double my) {
        if (fullscreen) {
            return true;
        }
        if (isActive()) {
            if (popupEntry >= 0) {
                int[] r = popupRect();
                if (in(mx, my, r[0], r[1], r[2], r[3])) return true;
            }
            return in(mx, my, x, y, w, h);
        }
        return in(mx, my, toggleX(), toggleY(), TOGGLE_W, 18);
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (!isMouseOver(mx, my)) {
            if (search.isFocused()) {
                search.setFocused(false);
            }
            if (popupEntry >= 0 && !bool(ALTERNATIVE_ON_HOVER)) {
                popupEntry = -1;
            }
            return false;
        }
        if (in(mx, my, toggleX(), toggleY(), TOGGLE_W, 18) && !fullscreen) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                resetScreenLayout();
            } else if (debugShift != null ? debugShift : Minecraft.getInstance().hasShiftDown()) {
                setFullscreen(true);
            } else {
                toggle();
            }
            return true;
        }
        if (!isActive()) {
            return true;
        }
        if (fullscreen && !in(mx, my, x, y, w, h)) {
            setFullscreen(false);
            return true;
        }
        if (drag != null) {
            finishDrag(debugShift != null ? debugShift : Minecraft.getInstance().hasShiftDown()); // a press during a drag: its release was lost
            return true;
        }
        if (!fullscreen) {
            int[] mv = moveButtonRect();
            int[] rs = resizeButtonRect();
            boolean onMove = in(mx, my, mv[0], mv[1], CORNER, CORNER);
            boolean onResize = in(mx, my, rs[0], rs[1], CORNER, CORNER);
            if (onMove || onResize) {
                if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                    startDrag(onResize, mx, my);
                } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                    resetLayout(onMove);
                }
                return true;
            }
        }
        if (emptyButton != null && in(mx, my, emptyButton[0], emptyButton[1], emptyButton[2], emptyButton[3])) {
            emptyButton = null;
            if (emptyButtonShowsAll) {
                FastCraftBookConfig.set(SHOW_ALL_RECIPES_IN_SURVIVAL, true);
                invalidate();
            } else {
                toggleCraftableOnly();
            }
            return true;
        }
        // popup first: it is drawn on top
        if (popupEntry >= 0) {
            int[] r = popupRect();
            if (in(mx, my, r[0], r[1], r[2], r[3])) {
                int k = (int) ((mx - r[0] - 4) / CELL) + (int) ((my - r[1] - 4) / CELL) * popupCols;
                if (list != null && k >= 0 && k < list.entryLength(popupEntry) && mx >= r[0] + 4 && my >= r[1] + 4
                        && mx < r[0] + 4 + popupCols * CELL) {
                    if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
                        toggleFavorite(list.member(popupEntry, k));
                    } else {
                        clickRecipe(list.member(popupEntry, k), button);
                    }
                }
                return true;
            }
        }
        if (overSearchClear(mx, my)) {
            search.setValue("");
            search.setFocused(false);
            return true;
        }
        search.setFocused(in(mx, my, searchBoxX, searchBoxY, searchBoxW, 14));
        if (search.isFocused()) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                search.setValue("");
            }
            search.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mx, my,
                    new net.minecraft.client.input.MouseButtonInfo(button, 0)), false);
            return true;
        }
        int bx = x + w - PAD - 12;
        int by = y + PAD + 3;
        if (in(mx, my, bx, by, 12, 12)) {
            setFullscreen(!fullscreen);
            return true;
        }
        if (bool(SETTINGS_BUTTON) && in(mx, my, bx - 14, by, 12, 12)) {
            BookController.openSettings(screen);
            return true;
        }
        if (index == null) {
            return true; // indexing: only the switch and the search field above work
        }
        if (categoryRowY >= 0 && my >= categoryRowY && my < categoryRowY + 18) {
            clickCategoryRow(mx);
            return true;
        }
        if (bool(RBIP_ENABLE) && clickTabs(mx, my)) {
            return true;
        }
        int fy = buttonsY();
        int[] fb = footerButtons();
        if (fb[SORT_X] >= 0 && in(mx, my, fb[SORT_X], fy, fb[SORT_W], 16)) {
            sortAgain();
            return true;
        }
        if (fb[CRAFTABLE_X] >= 0 && in(mx, my, fb[CRAFTABLE_X], fy, fb[CRAFTABLE_W], 16)) {
            toggleCraftableOnly();
            return true;
        }
        if (fb[INSTANT_X] >= 0 && in(mx, my, fb[INSTANT_X], fy, fb[INSTANT_W], 16)) {
            FastCraftBookConfig.setValue(INSTANT_CRAFT_MODE, instantMode().next());
            return true;
        }
        fy = footerY + 2;
        if (in(mx, my, x + PAD, fy, 12, 17)) {
            flip(-1, false);
            return true;
        }
        if (in(mx, my, x + PAD + 16 + pagerTextWidth() + 4, fy, 12, 17)) {
            flip(1, false);
            return true;
        }
        if (list != null && in(mx, my, gridX, gridY, cols * CELL, rows * CELL)) {
            int slot = slotAt(mx, my);
            int position = page * pageSize() + slot;
            if (position < list.size()) {
                int e = list.entryAt(position);
                int cellX = gridX + (slot % cols) * CELL;
                int cellY = gridY + (slot / cols) * CELL;
                if (button == InputConstants.MOUSE_BUTTON_MIDDLE
                        || (button == InputConstants.MOUSE_BUTTON_LEFT && bool(FAVORITE_STAR) && overStar(mx, my, cellX, cellY))) {
                    toggleFavorite(displayedMember(list, e, CycleLock.step()));
                    return true;
                }
                if (list.entryLength(e) > 1 && !bool(ALTERNATIVE_ON_HOVER)
                        && enumValue(ALTERNATIVE_SPLIT_MODE) != SplitMode.FULL) {
                    openPopup(e, gridX + (slot % cols) * CELL, gridY + (slot / cols) * CELL);
                    return true;
                }
                clickRecipe(displayedMember(list, e, CycleLock.step()), button);
            }
        }
        return true;
    }

    /** The clickable star in the bottom right corner of a cell (option favoriteStar). */
    private static boolean overStar(double mx, double my, int cellX, int cellY) {
        return in(mx, my, cellX + CELL - 10, cellY + CELL - 10, 9, 9);
    }

    private void toggleFavorite(int recipe) {
        if (index != null) {
            FavoriteManager.toggle(index, recipe);
            popupEntry = -1;
        }
    }

    private int slotAt(double mx, double my) {
        return (int) ((mx - gridX) / CELL) + (int) ((my - gridY) / CELL) * cols;
    }

    private boolean clickTabs(double mx, double my) {
        List<CreativeModeTab> tabs = CreativeTabFilter.tabs();
        boolean arrows = !verticalTabs && !bool(RBIP_HIDE_TAB_PAGE_BUTTONS);
        int visible = tabsVisible(arrows);
        if (arrows && my >= tabRowY && my < tabRowY + 18) {
            if (mx < x + PAD + 10) {
                tabScroll = Math.max(0, tabScroll - visible);
                return true;
            }
            if (mx >= x + w - PAD - 10) {
                tabScroll += visible;
                return true;
            }
        }
        for (int v = 0; v < visible; v++) {
            int i = tabScroll + v - 2;
            if (i >= tabs.size()) break;
            int[] pos = tabPos(v, arrows);
            if (in(mx, my, pos[0], pos[1], 18, 18)) {
                favoritesTab = i == -2;
                selectedTab = i < 0 ? null : tabs.get(i);
                rebuild(false);
                return true;
            }
        }
        return false;
    }

    private void clickRecipe(int recipe, int button) {
        RecipeIndex idx = index;
        if (idx == null || button != InputConstants.MOUSE_BUTTON_LEFT || !station.transfer()) {
            return; // no transfer here: the tooltip says why
        }
        boolean max = debugShift != null ? debugShift : Minecraft.getInstance().hasShiftDown();
        boolean instant = instantMode() == InstantCraftMode.INSTANT;
        int chosen = amountOf(recipe);
        if (chosen > 0 && !StackCrafter.running()) {
            chosen = Math.min(chosen, Math.max(1, possibleCrafts(idx, recipe, chosen))); // some may be gone since
        }
        max |= chosen > 0;
        int crafts = chosen > 0 ? chosen : max && instant ? shiftCrafts(idx, recipe) : 0;
        if (crafts > 0 && StackCrafter.more(idx, recipe, crafts) || StackCrafter.holding()) {
            return; // the same again is added; anything else waits the few ticks until the cursor is free
        }
        StackCrafter.stop();
        ChainCrafter.stop(); // a plain click replaces a running chain: its next step would overwrite this transfer
        if (startChain(idx, recipe, max, chosen)) {
            return;
        }
        int[] outputs = outputsFor(idx, List.of(new IntermediatePlanner.Step(recipe, 1)));
        if (outputs.length > 0 && list != null && list.isRecipeCraftable(recipe)) {
            // the recipe needs items from the station's output slots: move them out first (M03)
            GhostRecipeFiller.clear();
            ChainCrafter.start(screen, List.of(new IntermediatePlanner.Step(recipe, 1)),
                    instant || chosen > 0, max, outputs, chosen);
            rememberPosition();
            return;
        }
        TransferService.Result result = TransferService.transfer(screen, recipe, max, true);
        if (result == TransferService.Result.TRANSFERRED) {
            GhostRecipeFiller.clear();
            if (crafts > 0 && InstantCraftManager.findResultSlot(screen.getMenu()) >= 0) {
                StackCrafter.start(screen, idx, recipe, crafts);
            } else if (instant) {
                InstantCraftManager.arm(screen.getMenu(), idx.recipeResultItem[recipe], ResultCheck.expected(idx, recipe), max);
            }
            if (fullscreen) {
                setFullscreen(false);
            }
        } else if (!isIncompatible(idx, recipe)) {
            // like vanilla: show what is missing as a ghost recipe that stays until the grid changes
            GhostRecipeFiller.show(screen.getMenu(), idx.recipeHandle[recipe], true);
        }
        rememberPosition(); // written to disk when the screen closes, not on every click
    }

    /** Output slots of the station whose items some step of the plan can use. */
    private int[] outputsFor(RecipeIndex idx, List<IntermediatePlanner.Step> plan) {
        var menu = screen.getMenu();
        int[] out = new int[menu.slots.size()];
        int n = 0;
        int result = InstantCraftManager.findResultSlot(menu);
        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.slots.get(i);
            if (mc.player == null || i == result || slot.container == mc.player.getInventory()
                    || !org.overengineer.fastcraftbook.InventoryWatcher.isOutputSlot(slot, mc.player)) {
                continue;
            }
            int item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(slot.getItem().getItem());
            for (IntermediatePlanner.Step step : plan) {
                if (usesItem(idx, step.recipe(), item)) {
                    out[n++] = i;
                    break;
                }
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    private static InstantCraftMode instantMode() {
        return enumValue(INSTANT_CRAFT_MODE);
    }

    /**
     * A recipe craftable only via intermediates (M02). Instant craft OFF: only the first missing intermediate's
     * recipe goes into the grid, the player crafts it and clicks again (M32); INTERMEDIATES: the chain crafts
     * the intermediates and puts the recipe into the grid; INSTANT: the recipe is crafted and taken too.
     *
     * @param chosen crafts set with the mouse wheel (0: none): they are made like with INSTANT, also for a recipe that can be
     *               crafted directly, but not that often
     */
    private boolean startChain(RecipeIndex idx, int recipe, boolean max, int chosen) {
        BookList l = list;
        IntermediatePlanner pl = planner;
        if (l == null || pl == null || InstantCraftManager.findResultSlot(screen.getMenu()) < 0) {
            return false;
        }
        ExactMatcher matcher = BookRuntime.matcher();
        boolean direct = l.isRecipeCraftable(recipe);
        if (direct ? chosen == 0 || intValue(INTERMEDIATES_DEPTH) <= 0 || matcher == null || matcher.maxCrafts(recipe, chosen) >= chosen
                : !l.isRecipeViaIntermediates(recipe)) {
            return false;
        }
        InstantCraftMode mode = chosen > 0 ? InstantCraftMode.INSTANT : instantMode();
        int limit = chosen > 0 ? chosen : shiftCrafts(idx, recipe);
        int cap = limit == 0 ? CraftAmount.GRID_SETS
                : mode == InstantCraftMode.INSTANT ? limit : Math.min(limit, CraftAmount.GRID_SETS);
        int sets = max && mode != InstantCraftMode.OFF ? Math.max(1, pl.maxSets(recipe, cap)) : 1;
        List<IntermediatePlanner.Step> plan = pl.plan(recipe, sets);
        if (plan == null || direct && plan.size() == 1) {
            return false;
        }
        if (mode == InstantCraftMode.OFF) {
            // nothing is crafted for the player: the first missing intermediate waits in the grid (one set)
            plan = List.of(new IntermediatePlanner.Step(plan.get(0).recipe(), 1));
        }
        GhostRecipeFiller.clear();
        ChainCrafter.start(screen, plan, mode == InstantCraftMode.INSTANT, max, outputsFor(idx, plan), chosen > 0 ? sets : 0);
        if (fullscreen) {
            setFullscreen(false);
        }
        rememberPosition();
        return true;
    }

    /** The book button and its key. Leaving fullscreen keeps whether the side panel is open. */
    void toggle() {
        if (fullscreen) {
            setFullscreen(false);
            return;
        }
        if (!sideAvailable) {
            setFullscreen(true);
            fullscreenForced = true;
            return;
        }
        setOpen(!isOpen());
        if (!isOpen()) {
            GhostRecipeFiller.clear();
            search.setFocused(false);
        }
    }

    boolean mouseScrolled(double mx, double my, double delta) {
        if (!isActive() || !isMouseOver(mx, my)) {
            return false;
        }
        int dir = delta > 0 ? -1 : 1;
        if (CycleLock.isLocked() && hoveredEntry >= 0) {
            CycleLock.scroll(-dir);
            return true;
        }
        if (categoryRowY >= 0 && my >= categoryRowY && my < categoryRowY + 18) {
            if (categoryOverflow()) {
                categoryScroll += dir;
                clampCategoryScroll();
            }
            return true; // the row's wheel does not turn pages
        }
        if (bool(RBIP_ENABLE) && ((tabRowY >= 0 && my >= tabRowY && my < tabRowY + 18)
                || (verticalTabs && mx < gridX))) {
            tabScroll = Math.max(0, tabScroll + dir);
            return true;
        }
        if (scrollAmount(delta > 0)) {
            return true;
        }
        flip(dir, true);
        return true;
    }

    /**
     * Ctrl or Shift + wheel over a recipe that can be crafted: how many a click makes, until the mouse leaves the recipe.
     * False: the wheel turns the page.
     */
    private boolean scrollAmount(boolean up) {
        RecipeIndex idx = index;
        int recipe = hoveredRecipe;
        if (idx == null || recipe < 0) {
            return false;
        }
        boolean shift = debugShift != null ? debugShift : Minecraft.getInstance().hasShiftDown();
        if (!shift && !(debugCtrl != null ? debugCtrl : Minecraft.getInstance().hasControlDown())) {
            return false;
        }
        int now = amountOf(recipe);
        int step = intValue(shift ? AMOUNT_STEP_SHIFT : AMOUNT_STEP_CTRL);
        if (step <= 0 || !amountAllowed(idx, recipe)) {
            return now > 0;
        }
        if (!up && now <= 1) {
            amountRecipe = -1; // down from a single craft: a click does the usual again
            return true;
        }
        int per = idx.recipeResultCount[recipe];
        int most = possibleCrafts(idx, recipe, CraftAmount.crafts(CraftAmount.MAX_ITEMS, per));
        amount = CraftAmount.scrolled(Math.max(1, now), step, per, up, most);
        amountRecipe = recipe;
        return true;
    }

    /** Crafts set with the wheel for this recipe, 0 = none. */
    private int amountOf(int recipe) {
        return recipe >= 0 && recipe == amountRecipe ? amount : 0;
    }

    private int amountItems(int recipe) {
        return amountOf(recipe) * Math.max(1, index.recipeResultCount[recipe]);
    }

    /** The number on the icon instead of the count of one craft; null = the usual count. */
    private @Nullable String amountText(int recipe) {
        return amountOf(recipe) == 0 ? null : ChatFormatting.YELLOW.toString() + amountItems(recipe);
    }

    /** Only where the result can be taken again and again: a crafting grid or a storage terminal. */
    private boolean amountAllowed(RecipeIndex idx, int recipe) {
        BookList l = list;
        if (l == null || !station.transfer() || !l.isRecipeCraftable(recipe) && !l.isRecipeViaIntermediates(recipe)
                || isIncompatible(idx, recipe)) {
            return false;
        }
        var menu = screen.getMenu();
        int slot = InstantCraftManager.findResultSlot(menu);
        return slot >= 0 && (menu.getSlot(slot) instanceof net.minecraft.world.inventory.ResultSlot
                || org.overengineer.fastcraftbook.compat.StorageNetworks.isTerminal(menu));
    }

    /** How often the recipe can be crafted with what is there, with intermediates where they are on; at most {@code cap}. */
    private int possibleCrafts(RecipeIndex idx, int recipe, int cap) {
        ExactMatcher m = BookRuntime.matcher();
        int direct = m == null ? 0 : m.maxCrafts(recipe, cap);
        IntermediatePlanner pl = planner;
        return direct >= cap || pl == null || intValue(INTERMEDIATES_DEPTH) <= 0 ? direct : Math.max(direct, pl.maxSets(recipe, cap));
    }

    private void flip(int dir, boolean wheel) {
        int pages = pageCount();
        int next = page + dir;
        if (next < 0 || next >= pages) {
            if (!bool(SCROLL_AROUND) || pages <= 1) {
                return;
            }
            next = Math.floorMod(next, pages);
        }
        long t0 = System.nanoTime();
        page = next;
        popupEntry = -1;
        animation.flip(dir, wheel);
        // verify the new page right away so the first frame already shows the right order
        if (list != null) {
            int end = Math.min(list.size(), (page + 1) * pageSize());
            if (end > 0) list.entryAt(end - 1);
        }
        Diagnostics.page(System.nanoTime() - t0);
    }

    boolean keyPressed(int key, int scan, int mods) {
        if (search.isFocused() && !isActive()) {
            search.setFocused(false);
        }
        if (search.isFocused()) {
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN) {
                search.setFocused(false);
                boolean mirrored = viewerMirror;
                viewerMirror = false;
                if (mirrored) {
                    blurViewerSearch(); // a viewer with an API for it (REI) would keep eating keys
                }
                // Enter also ends the viewer's field that the search key focused (the host screen ignores Enter);
                // Escape stays ours: it must not close the screen, and the viewer's field loses its focus when you
                // click elsewhere or press Enter/Escape there
                return !(mirrored && key == InputConstants.KEY_RETURN);
            }
            search.keyPressed(new net.minecraft.client.input.KeyEvent(key, scan, mods));
            return true; // swallow everything (e.g. 'E' must not close the screen while typing)
        }
        if (fullscreen && key == InputConstants.KEY_ESCAPE) {
            setFullscreen(false);
            return true;
        }
        if (Keys.matches(Keys.FULLSCREEN, key, scan, mods)) {
            setFullscreen(!fullscreen);
            return true;
        }
        if (Keys.matches(Keys.TOGGLE_BOOK, key, scan, mods)) {
            toggle();
            return true;
        }
        if (isActive() && Keys.matches(Keys.FOCUS_SEARCH, key, scan, mods)) {
            FastCraftBookConfig.SearchFocus mode = enumValue(SEARCH_FOCUS);
            if (mode == FastCraftBookConfig.SearchFocus.VIEWER) {
                return false; // the viewer alone gets the key
            }
            search.setFocused(true);
            viewerMirror = mode == FastCraftBookConfig.SearchFocus.BOTH;
            sawViewerFocus = false;
            if (viewerMirror) {
                RecipeViewer v = Viewers.lookup();
                if (v != null) {
                    try {
                        v.focusSearch(); // REI has an API for it; JEI and EMI focus on the key that goes on
                    } catch (RuntimeException e) {
                        // the viewer's overlay is not there
                    }
                }
            }
            // BOOK: the key is ours. BOTH: it goes on, so the viewer focuses its own field as well; what is typed
            // is consumed here (never delivered twice) and passed on to the viewer's field as it changes
            return mode == FastCraftBookConfig.SearchFocus.BOOK;
        }
        if (hostTextFieldFocused()) {
            return false; // typing into a text field of the host screen (terminal search, anvil name): not ours
        }
        if (hoveredRecipe >= 0 && index != null && isActive()) {
            if (Keys.matches(Keys.FAVORITE, key, scan, mods)) {
                toggleFavorite(hoveredRecipe);
                return true;
            }
            if (Keys.matches(Keys.RECIPE_VIEW, key, scan, mods)) {
                RecipeViewer viewer = Viewers.lookup();
                return viewer != null && viewer.showRecipe(index, hoveredRecipe);
            }
            if (Keys.matches(Keys.USAGE_VIEW, key, scan, mods)) {
                RecipeViewer viewer = Viewers.lookup();
                return viewer != null && viewer.showUsages(ResultStacks.get(index, hoveredRecipe));
            }
        }
        return isActive() && actsOnHoveredSlot(key, scan) && isMouseOver(mouseX(), mouseY());
    }

    /**
     * Host keys that act on the slot under the mouse (drop, hotbar swap, offhand swap, pick). The
     * host still computes its hovered slot under the book (fullscreen, popup), so over the book
     * these keys are swallowed instead of throwing or swapping a stack the player cannot see.
     */
    private boolean hostTextFieldFocused() {
        return screen.getFocused() instanceof EditBox box && box != search && box.canConsumeInput();
    }

    private boolean actsOnHoveredSlot(int key, int scan) {
        var ev = new net.minecraft.client.input.KeyEvent(key, scan, 0);
        if (mc.options.keyDrop.matches(ev) || mc.options.keySwapOffhand.matches(ev)
                || mc.options.keyPickItem.matches(ev)) {
            return true;
        }
        for (var hotbar : mc.options.keyHotbarSlots) {
            if (hotbar.matches(ev)) {
                return true;
            }
        }
        return false;
    }

    private double mouseX() {
        return mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
    }

    private double mouseY() {
        return mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
    }

    boolean charTyped(int codePoint, int mods) {
        if (search.isFocused()) {
            search.charTyped(new net.minecraft.client.input.CharacterEvent(codePoint));
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ util

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private static Identifier sprite(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    private static Identifier ownSprite(String path) {
        return Identifier.fromNamespaceAndPath(org.overengineer.fastcraftbook.FastCraftBookClient.MOD_ID, path);
    }

    // test hooks (devtest)
    public int[] debugCraftableOnlyButtonCenter() {
        int[] fb = footerButtons();
        return new int[]{fb[CRAFTABLE_X] + fb[CRAFTABLE_W] / 2, buttonsY() + 8};
    }

    /** Center of the sort button, or null when it is not shown. */
    public int[] debugSortButtonCenter() {
        int[] fb = footerButtons();
        return fb[SORT_X] < 0 ? null : new int[]{fb[SORT_X] + fb[SORT_W] / 2, buttonsY() + 8};
    }

    /**
     * Footer elements that overlap or leave the panel, as text (empty = none): the pager (arrows and page text),
     * the sort button and the two switches.
     */
    public String debugFooterOverlaps() {
        java.util.List<int[]> boxes = new java.util.ArrayList<>();
        java.util.List<String> names = new java.util.ArrayList<>();
        int px = x + PAD;
        boxes.add(new int[]{px, px + 16 + pagerTextWidth() + 4 + 12});
        names.add("pager");
        int[] fb = footerButtons();
        String[] n = {"sort", "craftableOnly", "instant"};
        for (int i = 0; i < 3; i++) {
            if (fb[2 * i] >= 0) {
                boxes.add(new int[]{fb[2 * i], fb[2 * i] + fb[2 * i + 1]});
                names.add(n[i]);
            }
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < boxes.size(); i++) {
            int[] a = boxes.get(i);
            if (a[0] < x + PAD || a[1] > x + w - PAD) {
                out.append(names.get(i)).append(" outside the panel; ");
            }
            for (int j = i + 1; j < boxes.size(); j++) {
                int[] b = boxes.get(j);
                if (a[0] < b[1] && b[0] < a[1] && !(pagerRow && i == 0)) { // the pager may have a row of its own
                    out.append(names.get(i)).append(" overlaps ").append(names.get(j)).append("; ");
                }
            }
        }
        return out.toString();
    }

    public int debugPanelWidth() {
        return w;
    }

    /** x and width of the sort button, the craftable only and the instant craft switch (x = -1: hidden). */
    public int[] debugFooterButtons() {
        return footerButtons();
    }

    /** Top of the footer buttons. */
    public int debugFooterY() {
        return buttonsY();
    }

    /** {x, y, w} of the search field's box, its clear button included. */
    public int[] debugSearchBox() {
        return new int[]{searchBoxX, searchBoxY, searchBoxW};
    }

    /** Test hook: no tooltip (it would cover what a pixel check looks at). */
    public static boolean debugHideTooltip;

    public void debugSetPage(int p) {
        page = Math.max(0, Math.min(p, pageCount() - 1));
    }

    /** Test hooks read the list like the next frame would see it (a config reload drops it in between). */
    private void debugEnsureList() {
        if (list == null) {
            ensureList();
        }
    }

    public int debugListSize() {
        debugEnsureList();
        return list == null ? -1 : list.size();
    }

    /** Whether the i-th creative tab is shown as empty (devtest). */
    public String debugTabState(int i) {
        CreativeModeTab tab = CreativeTabFilter.tabs().get(i);
        return "request=" + (tabRequest != null) + " built=" + (CreativeTabFilter.itemsIfBuilt(tab) != null) + " empty=" + isTabEmpty(tab);
    }

    /** Brings the list up to date like the next frame would (devtest). */
    public void debugRefresh() {
        ensureList();
    }

    /** Centre of the "show all recipes" button of an empty inventory page, or null. */
    public int[] debugEmptyButtonCenter() {
        int[] b = emptyButton;
        return b == null ? null : new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    public int debugPage() {
        return page;
    }

    public int debugEntryRecipe(int position) {
        debugEnsureList();
        if (list == null || position >= list.size()) return -1;
        int e = list.entryAt(position);
        return list.member(e, 0);
    }

    /** True if the entry at this position is craftable via intermediates (violet border). */
    public boolean debugEntryViaIntermediates(int position) {
        return list != null && position < list.size() && !list.isEntryCraftable(list.entryAt(position))
                && list.isEntryViaIntermediates(list.entryAt(position));
    }

    /** True if the entry's shown recipe is craftable only thanks to the storage network. */
    public boolean debugNeedsNetwork(int position) {
        return list != null && position < list.size() && needsNetwork(debugDisplayedRecipe(position));
    }

    /** The recipe under the mouse as of the last frame (-1: none); key actions use it. */
    public int debugHoveredRecipe() {
        return hoveredRecipe;
    }

    /** Percent of the craft progress bar in the last frame, -1 = no bar. */
    public int debugCraftProgress() {
        return drawnProgress;
    }

    /** Items a click on the recipe under the mouse makes as set with the wheel, 0 = nothing set. */
    public int debugAmount() {
        return amountOf(hoveredRecipe) == 0 ? 0 : amountItems(hoveredRecipe);
    }

    public int debugPageSize() {
        return pageSize();
    }

    public int debugEntryMember(int position, int k) {
        return list == null || position >= list.size() ? -1 : list.member(list.entryAt(position), k);
    }

    public int debugEntryLength(int position) {
        return list == null || position >= list.size() ? 0 : list.entryLength(list.entryAt(position));
    }

    /** The alternative the entry shows right now, i.e. the one a click would craft. */
    public int debugDisplayedRecipe(int position) {
        debugEnsureList();
        if (list == null || position >= list.size()) return -1;
        int e = list.entryAt(position);
        return displayedMember(list, e, CycleLock.step());
    }

    /** True if the hover popup belongs to the entry at this position. */
    public boolean debugPopupOpenFor(int position) {
        return list != null && popupEntry >= 0 && position < list.size() && list.entryAt(position) == popupEntry;
    }

    public boolean debugEntryCraftable(int position) {
        return list != null && position < list.size() && list.isEntryCraftable(list.entryAt(position));
    }

    /** Screen coordinates of the centre of a grid cell on the current page, or null. */
    public int[] debugCellCenter(int slot) {
        if (!isActive() || slot >= pageSize()) return null;
        return new int[]{gridX + (slot % cols) * CELL + CELL / 2, gridY + (slot / cols) * CELL + CELL / 2};
    }

    /** A point inside the search field's text area (left of the clear button). */
    /** Writes the position file if it changed, like closing the screen does (devtest). */
    public void debugSavePosition() {
        savePosition();
    }

    /** Whether the list is up to date and the panel has an index (devtest). */
    public boolean debugHasIndex() {
        return index != null;
    }

    public int debugSelectedCategory() {
        return selectedCategory;
    }

    public int debugCategoryScroll() {
        return categoryScroll;
    }

    public boolean debugCategoryOverflow() {
        return categoryRowY >= 0 && categoryOverflow();
    }

    /** Cells the row draws at most at once (all and the categories). */
    public int debugCategoryVisible() {
        return categoryVisible();
    }

    /**
     * Centre of the cell of category {@code i} of the station (-1 = all) in the row, or null if it is not drawn now.
     */
    public int[] debugCategoryCell(int i) {
        if (categoryRowY < 0 || !isActive()) return null;
        int v = i + 1 - categoryScroll;
        if (v < 0 || v >= categoryVisible()) return null;
        return new int[]{categoryFirstX() + v * 20 + 9, categoryRowY + 9};
    }

    /** A point of the row between the first two cells (inside the row, on no cell), or null. */
    public int[] debugCategoryGap() {
        if (categoryRowY < 0 || !isActive()) return null;
        return new int[]{categoryFirstX() + 18, categoryRowY + 9};
    }

    /** Centre of the row's left (-1) or right (1) scroll arrow, or null if the row does not overflow. */
    public int[] debugCategoryArrow(int dir) {
        if (categoryRowY < 0 || !isActive() || !categoryOverflow()) return null;
        return new int[]{dir < 0 ? gridX + 5 : categoryRowRight() - 5, categoryRowY + 9};
    }

    public int[] debugSearchBoxPoint() {
        return new int[]{searchBoxX + 8, searchBoxY + 7};
    }

    /** Whether the book's search field has the keyboard focus (loader glue: Fabric focuses its char forwarder then). */
    boolean searchFocused() {
        return search.isFocused() && isActive();
    }

    public boolean debugSearchFocused() {
        return search.isFocused();
    }

    public int[] debugSearchClearCenter() {
        return new int[]{searchBoxX + searchBoxW - SEARCH_CLEAR_W / 2 - 1, searchBoxY + 7};
    }

    /** Centre of a tab of the strip (-2 favorites, -1 all, else creative tab index), or null if not shown. */
    public int[] debugTabCenter(int i) {
        if (!bool(RBIP_ENABLE) || !isActive()) return null;
        boolean arrows = !verticalTabs && !bool(RBIP_HIDE_TAB_PAGE_BUTTONS);
        int v = i + 2 - tabScroll;
        if (v < 0 || v >= tabsVisible(arrows)) return null;
        int[] pos = tabPos(v, arrows);
        return new int[]{pos[0] + 9, pos[1] + 9};
    }

    /** Selects a creative tab (null: all items) like a click on it would. */
    public void debugSelectTab(@Nullable CreativeModeTab tab) {
        favoritesTab = false;
        selectedTab = tab;
        rebuild(false);
    }

    public boolean debugFavoritesTab() {
        return favoritesTab;
    }

    /** Number of favorite entries at the top of the list. */
    public int debugFavoriteCount() {
        debugEnsureList();
        return list == null ? -1 : list.favoriteCount();
    }

    /** A point on the clickable star of a cell of the current page. */
    public int[] debugStarPoint(int slot) {
        return new int[]{gridX + (slot % cols) * CELL + CELL - 4, gridY + (slot / cols) * CELL + CELL - 4};
    }

    /** True while the last search waits for item tooltips to be read. */
    public boolean debugSearchPending() {
        return SEARCH.lastPending();
    }

    public String debugSearchText() {
        return search.getValue();
    }

    public void debugSearch(String text) {
        search.setValue(text);
    }

    /** Test hook: pretends Shift is (not) held for the click that asks for as many sets as possible; null = the real key. */
    public static Boolean debugShift;

    /** The same for Ctrl and the mouse wheel. */
    public static Boolean debugCtrl;

    /** Centre of the pager's arrow (-1 previous, 1 next). */
    public int[] debugPagerArrow(int dir) {
        int fy = footerY + 2;
        return new int[]{dir < 0 ? x + PAD + 6 : x + PAD + 16 + pagerTextWidth() + 4 + 6, fy + 8};
    }

    /** Centre of the book button (beside the host screen when closed, top left of the panel when open). */
    public int[] debugToggleCenter() {
        return new int[]{toggleX() + TOGGLE_W / 2, toggleY() + 9};
    }

    /** Centre of the fullscreen button in the panel's header. */
    public int[] debugFullscreenButton() {
        return new int[]{x + w - PAD - 12 + 6, y + PAD + 3 + 6};
    }

    /** Centre of the settings button in the panel's header, or null when the option settingsButton is off. */
    public int[] debugSettingsButton() {
        return bool(SETTINGS_BUTTON) ? new int[]{x + w - PAD - 12 - 14 + 6, y + PAD + 3 + 6} : null;
    }

    public void debugSetOpen(boolean open) {
        if (isOpen() != open) {
            toggle();
        }
    }

    public void debugSetFullscreen(boolean fs) {
        setFullscreen(fs);
    }

    /** open: list build + exact check of the first page, as on screen open. Nanoseconds. */
    public long debugMeasureOpen() {
        long t0 = System.nanoTime();
        list = null;
        ensureList();
        if (list != null && list.size() > 0) {
            list.entryAt(Math.min(list.size(), pageSize()) - 1);
        }
        return System.nanoTime() - t0;
    }

    /** page: flip forward including the exact check of the new page. Nanoseconds. */
    public long debugMeasurePage() {
        long t0 = System.nanoTime();
        flip(1, false);
        return System.nanoTime() - t0;
    }

    /** search: set the query (list rebuild) and verify the first page. Nanoseconds. */
    public long debugMeasureSearch(String query) {
        long t0 = System.nanoTime();
        search.setValue(query);
        if (list != null && list.size() > 0) {
            list.entryAt(Math.min(list.size(), pageSize()) - 1);
        }
        return System.nanoTime() - t0;
    }

    /**
     * craftable only: switch it on, build the list (exact check of every candidate), switch it
     * back. Returns {nanoseconds, entries}.
     */
    public long[] debugMeasureCraftableOnly() {
        boolean was = bool(CRAFTABLE_ONLY_ENABLED);
        FastCraftBookConfig.set(CRAFTABLE_ONLY_ENABLED, true);
        long t0 = System.nanoTime();
        rebuild(false);
        int n = list == null ? -1 : list.size();
        long t = System.nanoTime() - t0;
        FastCraftBookConfig.set(CRAFTABLE_ONLY_ENABLED, was);
        rebuild(false);
        return new long[]{t, n};
    }

    public boolean isFullscreenForTest() {
        return fullscreen;
    }

    public boolean debugIsActive() {
        return isActive();
    }

    /** Frames in which this panel drew anything (toggle or panel). */
    public int debugDrawnFrames() {
        return drawnFrames;
    }

    /** Whether the book belongs to this screen; false once the index says the screen has no station. */
    public boolean debugHasStation() {
        return hasStation();
    }

    public int[] debugStationCategories() {
        return station.categories();
    }

    /** False if clicks cannot move recipes into this screen (the viewer has no handler for it). */
    public boolean debugStationTransfer() {
        return station.transfer();
    }

    public int debugEntryFlags(int position) {
        debugEnsureList();
        return list == null || position >= list.size() ? 0 : list.flags(list.entryAt(position));
    }
}
