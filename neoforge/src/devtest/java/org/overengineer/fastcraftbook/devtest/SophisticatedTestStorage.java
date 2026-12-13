package org.overengineer.fastcraftbook.devtest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Sophisticated Storage: a diamond barrel with a crafting upgrade. Not a network: the barrel's
 * slots are slots of the open menu, and Sophisticated's JEI transfer takes ingredients from
 * them. Filled with the beacon, end crystal and blaze powder ingredients first, then other items until full.
 */
final class SophisticatedTestStorage extends TestNetwork {
    private static final Item[] NEEDED = {Items.GLASS, Items.OBSIDIAN, Items.NETHER_STAR, Items.GHAST_TEAR, Items.ENDER_EYE,
            Items.BLAZE_ROD};

    SophisticatedTestStorage() {
        super(-4); // close to the player: further away (row 14) its menu did not open
    }

    @Override
    String name() {
        return "sophisticated";
    }

    @Override
    boolean hasScreenTab() {
        return true;
    }

    @Override
    boolean craftingTabOpen(net.minecraft.client.Minecraft mc) {
        return SophisticatedTabs.craftingTabOpen(mc);
    }

    @Override
    void closeCraftingTab(net.minecraft.client.Minecraft mc) {
        SophisticatedTabs.closeOpenTab(mc);
    }

    @Override
    boolean isNetwork() {
        return false;
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        clear(level, base);
        level.setBlockAndUpdate(terminalPos(base), ModBlocks.DIAMOND_BARREL.get().defaultBlockState());
    }

    @Override
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
        if (level.getBlockEntity(terminalPos(base)) instanceof StorageBlockEntity be) {
            be.getStorageWrapper().getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.CRAFTING_UPGRADE.get()));
        }
    }

    private @Nullable InventoryHandler inventory(ServerLevel level, BlockPos base) {
        return level.getBlockEntity(terminalPos(base)) instanceof StorageBlockEntity be
                ? be.getStorageWrapper().getInventoryHandler() : null;
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        InventoryHandler inv = inventory(level, base);
        if (inv == null) {
            return -1;
        }
        int types = 0;
        for (Item item : NEEDED) {
            if (insert(inv, item) == 64) {
                types++;
            }
        }
        for (Item item : items) {
            if (List.of(NEEDED).contains(item) || item.getDefaultMaxStackSize() < 64) {
                continue;
            }
            if (insert(inv, item) < 64) {
                break; // full
            }
            types++;
        }
        return types;
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        InventoryHandler inv = inventory(level, base);
        if (inv == null) {
            return -1;
        }
        long taken = 0;
        try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
            for (int slot = 0; slot < inv.size(); slot++) {
                if (inv.getStackInSlot(slot).is(item)) {
                    taken += inv.extract(slot, net.neoforged.neoforge.transfer.item.ItemResource.of(item), Integer.MAX_VALUE, tx);
                }
            }
            tx.commit();
        }
        return taken;
    }

    /** Inserts a stack of 64 through NeoForge's transfer API (1.21.9+); returns how many went in. */
    private static int insert(InventoryHandler inv, Item item) {
        try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
            int n = inv.insert(net.neoforged.neoforge.transfer.item.ItemResource.of(item), 64, tx);
            tx.commit();
            return n;
        }
    }

    @Override
    BlockPos terminalPos(BlockPos base) {
        return base;
    }

    @Override
    Direction terminalFace() {
        return Direction.UP;
    }
}
