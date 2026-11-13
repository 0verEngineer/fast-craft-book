package org.overengineer.fastcraftbook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.overengineer.fastcraftbook.state.CraftabilityState;

/**
 * Detects inventory changes without mixins (plan 5.2): each client tick a cheap hash over the
 * relevant slots (item id + count) is compared with the previous one. Only on a mismatch is a
 * snapshot handed to {@link CraftabilityState#update}, which itself separates type changes
 * (cascade) from count changes (only invalidates the exact-check cache).
 *
 * <p>Relevant slots: the player inventory (main, armor, offhand), the stack carried by the
 * cursor and the crafting grid of the open menu - items in the grid are still "yours".
 */
public final class InventoryWatcher {
    private int[] ids = new int[64];
    private int[] amounts = new int[64];
    private long lastHash = Long.MIN_VALUE;

    public void reset() {
        lastHash = Long.MIN_VALUE;
    }

    public void tick(Player player, CraftabilityState state) {
        long hash = scan(player, false);
        if (hash == lastHash) {
            return;
        }
        lastHash = hash;
        int n = (int) scan(player, true);
        long t0 = System.nanoTime();
        CraftabilityState.Change change = state.update(ids, amounts, n);
        if (change == CraftabilityState.Change.TYPES) {
            Diagnostics.cascade(System.nanoTime() - t0);
        }
    }

    /** Forces the next tick to rescan (e.g. after a screen opened). */
    public void invalidate() {
        lastHash = Long.MIN_VALUE;
    }

    /**
     * @param collect false: return a hash; true: fill ids/amounts and return the entry count
     */
    private long scan(Player player, boolean collect) {
        Inventory inv = player.getInventory();
        Acc acc = new Acc(collect);
        for (ItemStack s : inv.items) acc.add(s);
        for (ItemStack s : inv.armor) acc.add(s);
        for (ItemStack s : inv.offhand) acc.add(s);
        AbstractContainerMenu menu = player.containerMenu;
        if (menu != null) {
            acc.add(menu.getCarried());
            for (Slot slot : menu.slots) {
                Container c = slot.container;
                if (c != inv && c instanceof CraftingContainer) {
                    acc.add(slot.getItem());
                }
            }
        }
        return collect ? acc.n : acc.hash;
    }

    private final class Acc {
        final boolean collect;
        long hash = 1;
        int n;

        Acc(boolean collect) {
            this.collect = collect;
        }

        void add(ItemStack s) {
            if (s.isEmpty()) {
                hash = hash * 31;
                return;
            }
            int id = BuiltInRegistries.ITEM.getId(s.getItem());
            int variant = BookRuntime.variants().variantOf(s);
            hash = ((hash * 31 + id) * 31 + variant) * 31 + s.getCount();
            if (collect) {
                put(id, s.getCount());
                if (variant >= 0) {
                    put(variant, s.getCount());
                }
            }
        }

        private void put(int id, int count) {
            if (n == ids.length) {
                ids = java.util.Arrays.copyOf(ids, n * 2);
                amounts = java.util.Arrays.copyOf(amounts, n * 2);
            }
            ids[n] = id;
            amounts[n] = count;
            n++;
        }
    }
}
