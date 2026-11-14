package org.overengineer.fastcraftbook.devtest;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.Optional;

/**
 * Automated in-game test driver. Active only with {@code -Dfastcraftbook.devtest=<scenario>}
 * (gradle task {@code runTestClient}). Creates/opens a flat test world, runs the scenario,
 * writes {@code run-test/fcb-devtest.log} and quits the client.
 */
@EventBusSubscriber(modid = "fastcraftbook", value = Dist.CLIENT)
public final class DevTest {
    static final String SCENARIO = System.getProperty("fastcraftbook.devtest");
    static final String WORLD = "fcb-test";
    private static boolean worldRequested;
    private static Scenario scenario;

    private DevTest() {
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post e) {
        if (SCENARIO == null || worldRequested || !(e.getScreen() instanceof TitleScreen)) {
            return;
        }
        worldRequested = true;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> openOrCreateWorld(mc));
    }

    private static void openOrCreateWorld(Minecraft mc) {
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
        } else {
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            LevelSettings settings = new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules,
                    WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1L, false, false),
                    access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value()
                            .createWorldDimensions(),
                    new TitleScreen());
        }
    }

    static long frames;
    // GPU-synced time of the book's own render listener (normal priority) per frame
    static long bookNanos;
    static long bookFrames;
    private static long bookStart;
    static boolean measureBook;

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGH)
    static void beforeBook(ScreenEvent.Render.Post e) {
        if (measureBook) {
            org.lwjgl.opengl.GL11.glFinish();
            bookStart = System.nanoTime();
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOW)
    static void afterBook(ScreenEvent.Render.Post e) {
        if (measureBook) {
            e.getGuiGraphics().flush();
            org.lwjgl.opengl.GL11.glFinish();
            bookNanos += System.nanoTime() - bookStart;
            bookFrames++;
        }
    }

    @SubscribeEvent
    static void onFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) {
        frames++;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post e) {
        if (SCENARIO == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (scenario == null && mc.player != null && mc.level != null) {
            scenario = Scenarios.create(SCENARIO);
        }
        if (scenario != null) {
            scenario.tick(mc);
        }
    }

    // ---- helpers used by scenarios ----

    static void cmd(Minecraft mc, String command) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) {
            throw new IllegalStateException("no integrated server");
        }
        server.execute(() -> server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), command));
    }

    /** Places a block next to the player on the server and opens its menu. */
    static void openBlock(Minecraft mc, net.minecraft.world.level.block.Block block, int dx) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) {
            throw new IllegalStateException("no integrated server");
        }
        server.execute(() -> {
            net.minecraft.server.level.ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
            net.minecraft.server.level.ServerLevel level = p.serverLevel();
            net.minecraft.core.BlockPos pos = p.blockPosition().offset(dx, 0, 2);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            net.minecraft.world.MenuProvider provider = level.getBlockState(pos).getMenuProvider(level, pos);
            if (provider == null && level.getBlockEntity(pos) instanceof net.minecraft.world.MenuProvider mp) {
                provider = mp;
            }
            if (provider != null) {
                p.openMenu(provider);
            }
        });
    }

    /** Sends a click through NeoForge's screen event path, exactly like a real mouse click. */
    /** Puts the game's idea of the mouse at a GUI position (the real cursor is not moved). */
    static void hover(Minecraft mc, double guiX, double guiY) {
        var w = mc.getWindow();
        try {
            for (String name : new String[]{"xpos", "ypos"}) {
                java.lang.reflect.Field f = net.minecraft.client.MouseHandler.class.getDeclaredField(name);
                f.setAccessible(true);
                double v = name.equals("xpos") ? guiX * w.getScreenWidth() / w.getGuiScaledWidth()
                        : guiY * w.getScreenHeight() / w.getGuiScaledHeight();
                f.setDouble(mc.mouseHandler, v);
            }
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static void click(Minecraft mc, int x, int y, int button) {
        net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(mc.screen, x, y, button);
    }

    /** Phase 0, V1: cost of createRecipeLayoutDrawable and consistency with the index' slots. */
    static void measureLayoutDrawables(Scenario s, int sample) {
        IJeiRuntime jei = BookRuntime.jei();
        RecipeIndex idx = BookRuntime.index();
        if (jei == null || idx == null) {
            s.check(false, "V1 needs JEI runtime and index");
            return;
        }
        IRecipeManager rm = jei.getRecipeManager();
        var empty = jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        int measured = 0;
        int present = 0;
        int mismatched = 0;
        int nonHolder = 0;
        long nanos = 0;
        java.util.Map<String, Integer> mismatchByCat = new java.util.TreeMap<>();
        for (int r = 0; r < idx.recipeCount && measured < sample; r++) {
            Object handle = idx.recipeHandle[r];
            if (handle instanceof RecipeHolder<?>) {
                continue;
            }
            nonHolder++;
            Optional<RecipeType<?>> type = rm.getRecipeType(ResourceLocation.parse(idx.categoryUid[idx.recipeCategoryId[r]]));
            if (type.isEmpty()) {
                continue;
            }
            IRecipeCategory<?> cat = rm.getRecipeCategory(type.get());
            long t0 = System.nanoTime();
            Optional<? extends IRecipeLayoutDrawable<?>> layout = create(rm, cat, handle, empty);
            nanos += System.nanoTime() - t0;
            measured++;
            if (layout.isPresent()) {
                present++;
                long nonEmpty = layout.get().getRecipeSlotsView().getSlotViews(RecipeIngredientRole.INPUT).stream()
                        .filter(v -> !v.isEmpty()).count();
                int ours = idx.recipeSlotOffsets[r + 1] - idx.recipeSlotOffsets[r];
                if (idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:brewing")) {
                    // the three bottle slots are deliberately folded into one
                    nonEmpty = layout.get().getRecipeSlotsView().getSlotViews(RecipeIngredientRole.INPUT).stream()
                            .filter(v -> !v.isEmpty()).map(v -> v.getItemStacks().map(net.minecraft.world.item.ItemStack::hashItemAndComponents).toList())
                            .distinct().count();
                }
                if (nonEmpty != ours && !RecipeIndex.bit(idx.approximated, r)) {
                    mismatched++;
                    String c = idx.categoryUid[idx.recipeCategoryId[r]];
                    mismatchByCat.merge(c + " jei=" + nonEmpty + " ours=" + ours, 1, Integer::sum);
                }
            }
        }
        s.log("V1 createRecipeLayoutDrawable: measured=" + measured + " present=" + present + " avg="
                + (measured == 0 ? "-" : Diagnostics.ms(nanos / measured)) + "ms slotMismatch=" + mismatched
                + " (non-RecipeHolder recipes seen=" + nonHolder + ")");
        mismatchByCat.forEach((k, v) -> s.log("  mismatch " + k + " x" + v));
        s.check(measured == 0 || present == measured, "V1 layout drawable obtainable without rendering");
        s.check(mismatched == 0, "V1 index slot structure matches JEI layout input slots");
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<? extends IRecipeLayoutDrawable<?>> create(IRecipeManager rm, IRecipeCategory<T> cat, Object recipe,
                                                                          mezz.jei.api.recipe.IFocusGroup focus) {
        return rm.createRecipeLayoutDrawable(cat, (T) recipe, focus);
    }

    /** casc.full / casc.delta on a fresh state with the current player inventory. */
    static void measureCascade(Scenario s, Minecraft mc) {
        RecipeIndex idx = BookRuntime.index();
        if (idx == null || mc.player == null) {
            s.check(false, "cascade timing: no index");
            return;
        }
        var inv = mc.player.getInventory();
        int[] ids = new int[inv.items.size()];
        int[] am = new int[ids.length];
        int n = 0;
        for (var stack : inv.items) {
            if (!stack.isEmpty()) {
                ids[n] = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(stack.getItem());
                am[n++] = stack.getCount();
            }
        }
        long full = Long.MAX_VALUE;
        long delta = Long.MAX_VALUE;
        for (int round = 0; round < 10; round++) {
            CraftabilityState st = new CraftabilityState(idx);
            long t0 = System.nanoTime();
            st.update(ids, am, n);
            long t1 = System.nanoTime();
            st.update(ids, am, n - 1); // one item type gone
            long t2 = System.nanoTime();
            full = Math.min(full, t1 - t0);
            delta = Math.min(delta, t2 - t1);
        }
        s.log("V3 casc.full=" + Diagnostics.ms(full) + "ms casc.delta=" + Diagnostics.ms(delta) + "ms (types=" + n + ")");
        s.check(full < 50_000_000L, "casc.full < 50ms");
        s.check(delta < 5_000_000L, "casc.delta < 5ms");
    }

    static void logCandidates(Scenario s, String label) {
        CraftabilityState st = BookRuntime.state();
        ExactMatcher m = BookRuntime.matcher();
        RecipeIndex idx = BookRuntime.index();
        if (st == null || m == null || idx == null) {
            s.check(false, label + ": no state");
            return;
        }
        int exact = 0;
        long t0 = System.nanoTime();
        for (int r = 0; r < idx.recipeCount; r++) {
            if (st.isCandidate(r) && m.canCraft(r)) {
                exact++;
            }
        }
        long t = System.nanoTime() - t0;
        s.log(label + ": present=" + st.presentSize() + " candidates=" + st.candidateCount() + " exact=" + exact
                + " (exact over all candidates " + Diagnostics.ms(t) + "ms)");
    }
}
