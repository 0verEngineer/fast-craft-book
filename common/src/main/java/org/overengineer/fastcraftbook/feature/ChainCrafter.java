package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.IntermediatePlanner;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.transfer.TransferService;

import java.util.List;

/**
 * Crafts a recipe through its intermediates (M02): for each step of the plan, transfer one set,
 * wait for the result, take it into the inventory, repeat; the recipe itself last. The last step
 * only fills the grid unless instant craft is on, like a normal click.
 *
 * <p>Stops as soon as something does not match: another screen, a refused transfer, an unexpected
 * result, or no progress within {@link #TIMEOUT_TICKS}. What was crafted so far stays in the
 * inventory. Client thread only.
 */
public final class ChainCrafter {
    private static final int TIMEOUT_TICKS = 40;

    private enum Phase { TAKE_OUTPUTS, WAIT_OUTPUTS, TRANSFER, WAIT_RESULT, WAIT_TAKEN }

    private static @Nullable List<IntermediatePlanner.Step> steps;
    private static @Nullable AbstractContainerScreen<?> screen;
    private static int stepIndex;
    private static int done;
    private static Phase phase;
    private static int wait;
    private static int countBefore;
    private static boolean takeLast;
    private static boolean maxLast;
    private static int lastCrafts;
    private static int[] outputs = new int[0];
    private static @Nullable RecipeIndex chainIndex; // the plan's recipe ids belong to this index

    private ChainCrafter() {
    }

    /**
     * @param takeLast    instant craft: also take the final result into the inventory
     * @param maxLast     shift: the last step transfers as many sets as possible and takes as many as
     *                    {@code instantCraft.shiftAmount} says
     * @param outputSlots output slots of the station (M03) to move into the inventory first, because
     *                    the plan needs their items and transfer handlers only take from the inventory
     */
    public static void start(AbstractContainerScreen<?> host, List<IntermediatePlanner.Step> plan, boolean takeLast,
                             boolean maxLast, int[] outputSlots) {
        start(host, plan, takeLast, maxLast, outputSlots, 0);
    }

    /** @param lastCrafts with {@code maxLast}: how often the last step is crafted, 0 = as the option says */
    public static void start(AbstractContainerScreen<?> host, List<IntermediatePlanner.Step> plan, boolean takeLast,
                             boolean maxLast, int[] outputSlots, int lastCrafts) {
        if (plan.isEmpty()) {
            return;
        }
        outputs = outputSlots;
        chainIndex = BookRuntime.index();
        steps = plan;
        screen = host;
        stepIndex = 0;
        done = 0;
        phase = outputSlots.length > 0 ? Phase.TAKE_OUTPUTS : Phase.TRANSFER;
        ChainCrafter.takeLast = takeLast;
        ChainCrafter.maxLast = maxLast;
        ChainCrafter.lastCrafts = lastCrafts;
        int crafts = 0;
        for (IntermediatePlanner.Step step : plan.subList(0, plan.size() - 1)) {
            crafts += step.times();
        }
        CraftProgress.begin(crafts + Math.max(1, takeLast ? lastStepCrafts(plan.get(plan.size() - 1).recipe()) : 1), System.nanoTime());
        InstantCraftManager.disarm();
    }

    /** How often {@link StackCrafter} makes the last step, 0 = it is taken once or by one shift click. */
    private static int lastStepCrafts(int recipe) {
        RecipeIndex idx = chainIndex;
        return !maxLast || idx == null ? 0 : lastCrafts > 0 ? lastCrafts : FastCraftBookConfig.shiftCrafts(idx, recipe);
    }

    public static boolean running() {
        return steps != null;
    }

    public static void stop() {
        steps = null;
        CraftProgress.end();
        screen = null;
        chainIndex = null;
    }

    private static void abort(Minecraft mc, String why) {
        if (Diagnostics.debug()) {
            List<IntermediatePlanner.Step> plan = steps;
            Diagnostics.debug("intermediate crafting stopped at step {}/{}: {}", stepIndex + 1, plan == null ? 0 : plan.size(), why);
        }
        if (mc.gui != null) {
            mc.gui.hud.setOverlayMessage(Component.translatable("fastcraftbook.chain.stopped"), false);
        }
        stop();
    }

    public static void tick(Minecraft mc) {
        List<IntermediatePlanner.Step> plan = steps;
        AbstractContainerScreen<?> host = screen;
        if (plan == null || host == null) {
            return;
        }
        if (mc.player == null || mc.gui.screen() != host || mc.player.containerMenu != host.getMenu()) {
            abort(mc, "screen changed");
            return;
        }
        RecipeIndex idx = BookRuntime.index();
        CraftabilityState st = BookRuntime.state();
        if (idx == null || st == null) {
            abort(mc, "no index");
            return;
        }
        if (idx != chainIndex) {
            abort(mc, "index changed"); // recipe ids of the old index mean something else now
            return;
        }
        AbstractContainerMenu menu = host.getMenu();
        IntermediatePlanner.Step step = plan.get(stepIndex);
        boolean last = stepIndex == plan.size() - 1;
        int resultItem = idx.recipeResultItem[step.recipe()];
        switch (phase) {
            case TAKE_OUTPUTS -> {
                if (!menu.getCarried().isEmpty()) {
                    abort(mc, "cursor not empty");
                    return;
                }
                for (int slot : outputs) {
                    InstantCraftManager.click(mc, menu, slot, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE);
                }
                phase = Phase.WAIT_OUTPUTS;
                wait = TIMEOUT_TICKS;
            }
            case WAIT_OUTPUTS -> {
                boolean empty = true;
                for (int slot : outputs) {
                    empty &= !menu.getSlot(slot).hasItem();
                }
                if (empty) {
                    phase = Phase.TRANSFER;
                } else if (--wait < 0) {
                    abort(mc, "output slots could not be emptied (inventory full?)");
                }
            }
            case TRANSFER -> {
                TransferService.Result r = TransferService.transfer(host, step.recipe(), last && maxLast, true);
                if (r != TransferService.Result.TRANSFERRED) {
                    abort(mc, "transfer " + r + " for recipe " + step.recipe());
                    return;
                }
                if (last && (!takeLast || InstantCraftManager.findResultSlot(menu) < 0)) {
                    stop(); // like a normal click: the recipe waits in the grid (or the machine works on it)
                    return;
                }
                int crafts = last ? lastStepCrafts(step.recipe()) : 0;
                if (crafts > 0) {
                    CraftProgress before = CraftProgress.current();
                    stop();
                    StackCrafter.start(host, idx, step.recipe(), crafts);
                    CraftProgress.precededBy(before); // one bar for the intermediates and the recipe itself
                    return;
                }
                phase = Phase.WAIT_RESULT;
                wait = TIMEOUT_TICKS;
            }
            case WAIT_RESULT -> {
                int slot = InstantCraftManager.findResultSlot(menu);
                if (slot < 0) {
                    abort(mc, "no result slot");
                    return;
                }
                ItemStack result = menu.getSlot(slot).getItem();
                boolean sameItem = !result.isEmpty() && BuiltInRegistries.ITEM.getId(result.getItem()) == resultItem;
                if (sameItem && ResultCheck.matches(ResultCheck.expected(idx, step.recipe()), result)) {
                    countBefore = st.count(resultItem);
                    InstantCraftManager.takeResult(mc, menu, slot, last && maxLast);
                    phase = Phase.WAIT_TAKEN;
                    wait = TIMEOUT_TICKS;
                } else if (--wait < 0) {
                    // a grid result of the same item with other components is never taken (the stale grid of the
                    // previous step looks like this for a tick or two, so it is waited out like an empty slot)
                    abort(mc, sameItem ? "result is another variant of the item than the recipe's" : "result did not appear");
                }
            }
            case WAIT_TAKEN -> {
                if (st.count(resultItem) > countBefore) {
                    CraftProgress.advance(1);
                    if (++done < step.times() && !last) {
                        phase = Phase.TRANSFER; // the same step again
                    } else if (last) {
                        stop();
                    } else {
                        stepIndex++;
                        done = 0;
                        phase = Phase.TRANSFER;
                    }
                } else if (--wait < 0) {
                    abort(mc, "result was not taken");
                }
            }
        }
    }
}
