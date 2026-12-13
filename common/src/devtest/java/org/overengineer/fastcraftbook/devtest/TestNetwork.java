package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A storage network built in the test world (AE2, Refined Storage, Mekanism QIO; or a
 * Sophisticated Storage barrel), filled with one stack of every item (the barrel: until full), with a crafting terminal the player opens by a server-side right click. Only the
 * implementations import the storage mod; they are created only when the mod is loaded.
 */
abstract class TestNetwork {
    /** Row of the network, relative to the player (z offset), clear of the other test blocks. */
    final int row;

    TestNetwork(int row) {
        this.row = row;
    }

    abstract String name();

    /** Server thread: places the blocks. */
    abstract void build(ServerPlayer player, ServerLevel level, BlockPos base);

    /** Server thread, some ticks after build, before fill. */
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
    }

    /** Server thread, some ticks after build: inserts the items, returns the number of item types stored. */
    abstract int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items);

    /** Server thread: takes every stored item of this kind out of the network, returns how many. */
    abstract long extractAll(ServerLevel level, BlockPos base, Item item);

    /** The block (and face) the player right-clicks to open the crafting terminal. */
    abstract BlockPos terminalPos(BlockPos base);

    abstract Direction terminalFace();

    /**
     * Whether the recipe viewer with this id (jei, emi, rei) has a transfer handler for this terminal, so a click moves
     * the ingredients. The storage checks compare it with what the book found instead of skipping the craft checks when
     * the handler is missing; a network without a handler in some viewer overrides this.
     */
    boolean expectsTransfer(String viewerId) {
        return true;
    }

    /** False for a storage whose slots are slots of the menu (counted like a station's, no network marker). */
    boolean isNetwork() {
        return true;
    }

    /**
     * True for a storage with room left (a backpack): crafted results go into its own slots. False
     * for networks (results only go to the player inventory) and full storages.
     */
    boolean resultsIntoStorage() {
        return false;
    }

    /** The least number of item types {@link #fill} must store (and the book count) for the checks to mean something. */
    int minTypes() {
        return isNetwork() ? 1000 : 20;
    }

    /** True if the storage has a switch for where crafted results go ({@link #setResultsToStorage}). */
    boolean hasResultToggle() {
        return false;
    }

    /** Server thread: the storage's own switch "results into the storage first" (only where {@link #hasResultToggle}). */
    void setResultsToStorage(ServerPlayer player, boolean on) {
        throw new UnsupportedOperationException(name());
    }

    /**
     * True if the storage's result slot can be made to refuse pickups from the client ({@link #setResultTab}): Traveler's
     * Backpack gives the result out only while its crafting tab is open.
     */
    boolean hasResultTab() {
        return false;
    }

    /** Client thread: opens or closes what the result slot depends on (only where {@link #hasResultTab}). */
    void setResultTab(Minecraft mc, boolean open) {
        throw new UnsupportedOperationException(name());
    }

    /**
     * True if the storage's screen has a tab for the crafting upgrade (Sophisticated): after the book's transfer it must be open
     * on the screen like after a player's click on it ({@link #craftingTabOpen}), not only in the menu's state.
     */
    boolean hasScreenTab() {
        return false;
    }

    /** Client thread: true if the screen shows the crafting upgrade's tab open (only where {@link #hasScreenTab}). */
    boolean craftingTabOpen(Minecraft mc) {
        throw new UnsupportedOperationException(name());
    }

    /** Client thread: closes the screen's open tab (only where {@link #hasScreenTab}). */
    void closeCraftingTab(Minecraft mc) {
        throw new UnsupportedOperationException(name());
    }

    /** Server thread: puts the stack into the storage (only where {@link #resultsIntoStorage}). */
    void insert(ServerPlayer player, ItemStack stack) {
        throw new UnsupportedOperationException(name());
    }

    /** Server thread: fills the storage's empty slots with full stacks of other items (only where {@link #resultsIntoStorage}). */
    void fillUp(ServerPlayer player, List<Item> items) {
        throw new UnsupportedOperationException(name());
    }

    /** Client thread, after this network's steps (e.g. takes away what {@link #build} gave the player). */
    void finish(Minecraft mc) {
    }

    /** Client thread, once the terminal screen is open (e.g. opens a crafting window). */
    void afterOpen(Minecraft mc) {
    }

    /** True once the terminal can take a recipe transfer. */
    boolean craftingReady(Minecraft mc) {
        return true;
    }

    /**
     * Sets the terminal's own search, if it has one the adapter must not depend on. Returns the number of entries the
     * terminal's own view shows afterwards, -1 if this terminal has no search to set (a storage whose slots are menu slots).
     */
    int filterView(Minecraft mc, String query) {
        return -1;
    }

    BlockPos base(ServerPlayer player) {
        return player.blockPosition().offset(0, 0, row);
    }

    /**
     * Clears a box around the row so earlier steps cannot be in the way. The test world is kept
     * between runs: blocks of the previous run drop their contents when removed, and the player
     * would pick them up (a full inventory, stray logs), so the dropped items are removed too.
     */
    static void clear(ServerLevel level, BlockPos base) {
        for (int x = -3; x <= 6; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) {
                    level.setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        AABB box = new AABB(net.minecraft.world.phys.Vec3.atCenterOf(base.offset(-5, -1, -3)), net.minecraft.world.phys.Vec3.atCenterOf(base.offset(8, 4, 3)));
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
            item.discard();
        }
    }

    void open(ServerPlayer player, ServerLevel level, BlockPos base) {
        BlockPos pos = terminalPos(base);
        Direction face = terminalFace();
        Vec3 hit = Vec3.atCenterOf(pos).add(face.getStepX() * 0.45, face.getStepY() * 0.45, face.getStepZ() * 0.45);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(hit, face, pos, false));
    }

    /** Every item except air and the debug/creative-only ones, in registry order. */
    static List<Item> allItems() {
        List<Item> out = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) {
                out.add(item);
            }
        }
        return out;
    }
}
