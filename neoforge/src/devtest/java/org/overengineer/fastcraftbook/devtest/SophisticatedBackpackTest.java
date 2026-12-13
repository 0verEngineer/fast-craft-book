package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeWrapper;

import java.util.List;

/**
 * Sophisticated Backpacks: a netherite backpack with a crafting upgrade in the player's off hand,
 * opened from there. Unlike the barrel it keeps empty slots, so crafted results go into the
 * backpack (its crafting upgrade's "shift click into storage" is on by default, and switched off for one check).
 */
final class SophisticatedBackpackTest extends TestNetwork {
    private static final Item[] NEEDED = {Items.GLASS, Items.OBSIDIAN, Items.NETHER_STAR, Items.GHAST_TEAR, Items.ENDER_EYE,
            Items.BLAZE_ROD};
    /** Other item types put in, so the book has something to count; the backpack keeps most slots empty. */
    private static final int OTHER_TYPES = 30;

    SophisticatedBackpackTest() {
        super(-4);
    }

    @Override
    String name() {
        return "backpack";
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
    boolean resultsIntoStorage() {
        return true;
    }

    @Override
    boolean hasResultToggle() {
        return true;
    }

    /** The crafting upgrade's own "shift click into storage" setting, as its button sets it. */
    @Override
    void setResultsToStorage(ServerPlayer player, boolean on) {
        for (CraftingUpgradeWrapper crafting : backpack(player).getUpgradeHandler().getWrappersThatImplement(CraftingUpgradeWrapper.class)) {
            crafting.setShiftClickIntoStorage(on);
        }
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.NETHERITE_BACKPACK.get()));
    }

    private static IBackpackWrapper backpack(ServerPlayer player) {
        return BackpackWrapper.fromStack(player.getOffhandItem());
    }

    @Override
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
        IBackpackWrapper backpack = backpack(player);
        backpack.getInventoryHandler(); // gives the new backpack its contents id: before that its upgrade handler is a dummy
        backpack.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.CRAFTING_UPGRADE.get()));
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        InventoryHandler inv = backpack(player).getInventoryHandler();
        int types = 0;
        for (Item item : NEEDED) {
            if (insert(inv, item, 64) == 64) {
                types++;
            }
        }
        for (Item item : items) {
            if (types >= NEEDED.length + OTHER_TYPES) {
                break;
            }
            if (List.of(NEEDED).contains(item) || item == Items.BLAZE_POWDER || item == Items.BEACON
                    || item.getDefaultMaxStackSize() < 64) {
                continue;
            }
            if (insert(inv, item, 64) == 64) {
                types++;
            }
        }
        return types;
    }

    @Override
    void insert(ServerPlayer player, ItemStack stack) {
        insert(backpack(player).getInventoryHandler(), stack.getItem(), stack.getCount());
    }

    @Override
    void fillUp(ServerPlayer player, List<Item> items) {
        InventoryHandler inv = backpack(player).getInventoryHandler();
        for (Item item : items) {
            if (item == Items.BLAZE_POWDER || item.getDefaultMaxStackSize() < 64) {
                continue;
            }
            if (insert(inv, item, 64) < 64) {
                return; // full
            }
        }
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().get(0);
        InventoryHandler inv = backpack(player).getInventoryHandler();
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

    /** Inserts through NeoForge's transfer API (1.21.9+); returns how many went in. */
    private static int insert(InventoryHandler inv, Item item, int count) {
        try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
            int n = inv.insert(net.neoforged.neoforge.transfer.item.ItemResource.of(item), count, tx);
            tx.commit();
            return n;
        }
    }

    @Override
    void open(ServerPlayer player, ServerLevel level, BlockPos base) {
        player.gameMode.useItem(player, level, player.getOffhandItem(), InteractionHand.OFF_HAND);
    }

    @Override
    void finish(Minecraft mc) {
        DevTest.cmd(mc, "item replace entity @p weapon.offhand with minecraft:air");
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
