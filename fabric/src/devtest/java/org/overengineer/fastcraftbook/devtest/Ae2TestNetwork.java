package org.overengineer.fastcraftbook.devtest;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPartHost;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.util.List;

/**
 * AE2 test network without a controller (an ad-hoc network allows 8 channels): four drives with
 * ten 64k cells each (63 item types per cell, ~2500 types in total), a creative energy cell, and
 * a cable with a crafting terminal facing the player.
 */
final class Ae2TestNetwork extends TestNetwork {
    private static final int DRIVES = 4;

    Ae2TestNetwork() {
        super(5);
    }

    @Override
    String name() {
        return "ae2";
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        clear(level, base);
        level.setBlockAndUpdate(base.east(DRIVES), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        for (int i = 0; i < DRIVES; i++) {
            BlockPos pos = base.east(i);
            level.setBlockAndUpdate(pos, AEBlocks.DRIVE.block().defaultBlockState());
            if (level.getBlockEntity(pos) instanceof DriveBlockEntity drive) {
                for (int slot = 0; slot < drive.getInternalInventory().size(); slot++) {
                    drive.getInternalInventory().setItemDirect(slot, AEItems.ITEM_CELL_64K.stack());
                }
            }
        }
        IPartHost host = PartHelper.getOrPlacePartHost(level, terminalPos(base), true, player);
        if (host != null) {
            host.addPart(AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT), null, player);
            host.addPart(AEParts.CRAFTING_TERMINAL.asItem(), terminalFace(), player);
        }
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        if (!(level.getBlockEntity(base) instanceof DriveBlockEntity drive)) {
            return -1;
        }
        IGrid grid = drive.getMainNode().getGrid();
        if (grid == null) {
            return -2;
        }
        var storage = grid.getStorageService().getInventory();
        int types = 0;
        for (Item item : items) {
            if (storage.insert(AEItemKey.of(item), 64, Actionable.MODULATE, IActionSource.empty()) > 0) {
                types++;
            }
        }
        return types;
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        if (!(level.getBlockEntity(base) instanceof DriveBlockEntity drive) || drive.getMainNode().getGrid() == null) {
            return -1;
        }
        return drive.getMainNode().getGrid().getStorageService().getInventory()
                .extract(AEItemKey.of(item), Long.MAX_VALUE, Actionable.MODULATE, IActionSource.empty());
    }

    @Override
    BlockPos terminalPos(BlockPos base) {
        return base.west();
    }

    @Override
    Direction terminalFace() {
        return Direction.NORTH;
    }

    /** The terminal's own search: the book must still see every item, not just the matches. */
    @Override
    int filterView(net.minecraft.client.Minecraft mc, String query) {
        if (mc.player.containerMenu instanceof appeng.menu.me.common.MEStorageMenu menu
                && menu.getClientRepo() instanceof appeng.client.gui.me.common.Repo repo) {
            repo.setSearchString(query);
            repo.updateView();
            return repo.size();
        }
        return -1;
    }
}
