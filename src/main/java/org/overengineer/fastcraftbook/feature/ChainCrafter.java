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

    private enum Phase { TRANSFER, WAIT_RESULT, WAIT_TAKEN }

    private static @Nullable List<IntermediatePlanner.Step> steps;
    private static @Nullable AbstractContainerScreen<?> screen;
    private static int stepIndex;
    private static int done;
    private static Phase phase;
    private static int wait;
    private static int countBefore;
    private static boolean takeLast;
    private static boolean maxLast;

    private ChainCrafter() {
    }

    /**
     * @param takeLast instant craft: also take the final result into the inventory
     * @param maxLast  shift: the last step transfers and takes as many as possible
     */
    public static void start(AbstractContainerScreen<?> host, List<IntermediatePlanner.Step> plan, boolean takeLast,
                             boolean maxLast) {
        if (plan.isEmpty()) {
            return;
        }
        steps = plan;
        screen = host;
        stepIndex = 0;
        done = 0;
        phase = Phase.TRANSFER;
        ChainCrafter.takeLast = takeLast;
        ChainCrafter.maxLast = maxLast;
        InstantCraftManager.disarm();
    }

    public static boolean running() {
        return steps != null;
    }

    public static void stop() {
        steps = null;
        screen = null;
    }

    private static void abort(Minecraft mc, String why) {
        if (Diagnostics.ENABLED) {
            Diagnostics.LOG.info("[diag] intermediate crafting stopped: {}", why);
        }
        if (mc.gui != null) {
            mc.gui.setOverlayMessage(Component.translatable("fastcraftbook.chain.stopped"), false);
        }
        stop();
    }

    public static void tick(Minecraft mc) {
        List<IntermediatePlanner.Step> plan = steps;
        AbstractContainerScreen<?> host = screen;
        if (plan == null || host == null) {
            return;
        }
        if (mc.player == null || mc.screen != host || mc.player.containerMenu != host.getMenu()) {
            abort(mc, "screen changed");
            return;
        }
        RecipeIndex idx = BookRuntime.index();
        CraftabilityState st = BookRuntime.state();
        if (idx == null || st == null) {
            abort(mc, "no index");
            return;
        }
        AbstractContainerMenu menu = host.getMenu();
        IntermediatePlanner.Step step = plan.get(stepIndex);
        boolean last = stepIndex == plan.size() - 1;
        int resultItem = idx.recipeResultItem[step.recipe()];
        switch (phase) {
            case TRANSFER -> {
                TransferService.Result r = TransferService.transfer(host, step.recipe(), last && maxLast, true);
                if (r != TransferService.Result.TRANSFERRED) {
                    abort(mc, "transfer " + r + " for recipe " + step.recipe());
                    return;
                }
                if (last && !takeLast) {
                    stop(); // like a normal click: the recipe waits in the grid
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
                if (!result.isEmpty() && BuiltInRegistries.ITEM.getId(result.getItem()) == resultItem) {
                    countBefore = st.count(resultItem);
                    InstantCraftManager.takeResult(mc, menu, slot, last && maxLast);
                    phase = Phase.WAIT_TAKEN;
                    wait = TIMEOUT_TICKS;
                } else if (--wait < 0) {
                    abort(mc, "result did not appear");
                }
            }
            case WAIT_TAKEN -> {
                if (st.count(resultItem) > countBefore) {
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
