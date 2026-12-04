package org.overengineer.fastcraftbook.devtest;

import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.network.Network;
import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent;
import com.refinedmods.refinedstorage.api.storage.Actor;
import com.refinedmods.refinedstorage.common.storage.AbstractDiskContainerBlockEntity;
import com.refinedmods.refinedstorage.common.support.network.AbstractBaseNetworkNodeContainerBlockEntity;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * Refined Storage 2 test network: creative controller, a disk drive with a creative storage disk
 * (no type limit) and a crafting grid facing the player; RS blocks connect when adjacent.
 */
final class RefinedStorageTestNetwork extends TestNetwork {
    RefinedStorageTestNetwork() {
        super(8);
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("refinedstorage", path));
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
        Item disk = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("refinedstorage", "creative_storage_disk"));
        player.getInventory().add(new ItemStack(disk));
    }

    @Override
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
        Item disk = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("refinedstorage", "creative_storage_disk"));
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(disk) && level.getBlockEntity(base.east()) instanceof AbstractDiskContainerBlockEntity<?> drive) {
                drive.getDiskInventory().setItem(0, inv.removeItemNoUpdate(i));
                return;
            }
        }
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        if (!(level.getBlockEntity(base.east()) instanceof AbstractBaseNetworkNodeContainerBlockEntity<?> drive)) {
            return -1;
        }
        Network network = drive.getNetworkForItem();
        if (network == null) {
            return -2;
        }
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        int types = 0;
        for (Item item : items) {
            if (storage.insert(new ItemResource(item), 64, Action.EXECUTE, Actor.EMPTY) > 0) {
                types++;
            }
        }
        return types;
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        if (!(level.getBlockEntity(base.east()) instanceof AbstractBaseNetworkNodeContainerBlockEntity<?> drive)
                || drive.getNetworkForItem() == null) {
            return -1;
        }
        return drive.getNetworkForItem().getComponent(StorageNetworkComponent.class)
                .extract(new ItemResource(item), Long.MAX_VALUE, Action.EXECUTE, Actor.EMPTY);
    }

    @Override
    BlockPos terminalPos(BlockPos base) {
        return base.west();
    }

    @Override
    Direction terminalFace() {
        return Direction.NORTH;
    }

    private com.refinedmods.refinedstorage.api.resource.repository.ResourceRepositoryFilter<
            com.refinedmods.refinedstorage.common.api.grid.view.GridResource> savedFilter;

    /** The grid's own search: its view list shows nothing for a query that matches nothing; the book reads the backing list. */
    @Override
    int filterView(net.minecraft.client.Minecraft mc, String query) {
        if (!(mc.player.containerMenu instanceof com.refinedmods.refinedstorage.common.grid.AbstractGridContainerMenu grid)) {
            return -1;
        }
        var repository = grid.getRepository();
        if (query.isEmpty()) {
            if (savedFilter != null) {
                repository.setFilterAndSort(savedFilter);
                savedFilter = null;
            }
        } else {
            var previous = repository.setFilterAndSort((repo, resource) -> false);
            if (savedFilter == null) {
                savedFilter = previous;
            }
        }
        return repository.getViewList().size();
    }
}
