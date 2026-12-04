package org.overengineer.fastcraftbook.devtest;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.util.Action;
import com.refinedmods.refinedstorage.apiimpl.network.node.diskdrive.DiskDriveNetworkNode;
import com.refinedmods.refinedstorage.blockentity.NetworkNodeBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Refined Storage 1.12 test network: creative controller, a disk drive with a creative storage disk
 * (no type limit) and a crafting grid facing the player; RS blocks connect when adjacent.
 */
final class RefinedStorageTestNetwork extends TestNetwork {
    RefinedStorageTestNetwork() {
        super(8);
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(new ResourceLocation("refinedstorage", path));
    }

    @Override
    String name() {
        return "refinedstorage";
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        clear(level, base);
        level.setBlockAndUpdate(base, block("creative_controller").defaultBlockState());
        level.setBlockAndUpdate(base.east(), block("disk_drive").defaultBlockState());
        level.setBlockAndUpdate(terminalPos(base), block("crafting_grid").defaultBlockState());
        // a disk gets its storage while it ticks in a player inventory; moved into the drive in prepare
        Item disk = BuiltInRegistries.ITEM.get(new ResourceLocation("refinedstorage", "creative_storage_disk"));
        player.getInventory().add(new ItemStack(disk));
    }

    private static @Nullable DiskDriveNetworkNode drive(ServerLevel level, BlockPos base) {
        return level.getBlockEntity(base.east()) instanceof NetworkNodeBlockEntity<?> be
                && be.getNode() instanceof DiskDriveNetworkNode node ? node : null;
    }

    @Override
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
        Item disk = BuiltInRegistries.ITEM.get(new ResourceLocation("refinedstorage", "creative_storage_disk"));
        DiskDriveNetworkNode drive = drive(level, base);
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && drive != null; i++) {
            if (inv.getItem(i).is(disk)) {
                drive.getDisks().insertItem(0, inv.removeItemNoUpdate(i), false);
                return;
            }
        }
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        DiskDriveNetworkNode drive = drive(level, base);
        if (drive == null) {
            return -1;
        }
        INetwork network = drive.getNetwork();
        if (network == null) {
            return -2;
        }
        int types = 0;
        for (Item item : items) {
            ItemStack stack = new ItemStack(item, 64);
            if (network.insertItem(stack, 64, Action.PERFORM).getCount() < 64) {
                types++;
            }
        }
        return types;
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        DiskDriveNetworkNode drive = drive(level, base);
        if (drive == null || drive.getNetwork() == null) {
            return -1;
        }
        long total = 0;
        while (true) {
            ItemStack out = drive.getNetwork().extractItem(new ItemStack(item), 64, Action.PERFORM);
            if (out.isEmpty()) {
                return total;
            }
            total += out.getCount();
        }
    }

    @Override
    BlockPos terminalPos(BlockPos base) {
        return base.west();
    }

    @Override
    Direction terminalFace() {
        return Direction.NORTH;
    }

    /**
     * The grid's own search: its screen filters the view's stacks by the text of its search field; the book reads the
     * unfiltered map. The text is set like typing it, the view sorted again.
     */
    @Override
    int filterView(net.minecraft.client.Minecraft mc, String query) {
        if (!(mc.screen instanceof com.refinedmods.refinedstorage.screen.grid.GridScreen screen) || screen.getView() == null
                || screen.getSearchField() == null) {
            return -1;
        }
        screen.getSearchField().setValue(query);
        screen.getView().forceSort();
        return screen.getView().getStacks().size();
    }
}
