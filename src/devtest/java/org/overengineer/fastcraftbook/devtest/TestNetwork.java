package org.overengineer.fastcraftbook.devtest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A storage network built in the test world (AE2 or Refined Storage), filled with one stack of
 * every item, with a crafting terminal the player opens by a server-side right click. Only the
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

    BlockPos base(ServerPlayer player) {
        return player.blockPosition().offset(0, 0, row);
    }

    /** Clears a box around the row so earlier steps cannot be in the way. */
    static void clear(ServerLevel level, BlockPos base) {
        for (int x = -3; x <= 6; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) {
                    level.setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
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
