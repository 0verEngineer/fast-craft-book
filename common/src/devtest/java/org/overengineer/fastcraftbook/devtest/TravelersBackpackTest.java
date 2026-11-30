package org.overengineer.fastcraftbook.devtest;

import com.tiviacz.travelersbackpack.inventory.menu.BackpackBaseMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Traveler's Backpack: a backpack the player wears, with a crafting upgrade, opened like its
 * open key does. Compiled in each loader's devtest source set against that loader's Traveler's
 * Backpack; only wearing and opening differ between the loaders (the subclasses), the rest goes
 * through the backpack's menu on the server: its storage, upgrade slots and the upgrade's
 * "shift click into backpack" switch (off by default, switched on here, and off for one check).
 */
abstract class TravelersBackpackTest extends TestNetwork {
    private static final Item[] NEEDED = {Items.GLASS, Items.OBSIDIAN, Items.NETHER_STAR, Items.GHAST_TEAR, Items.ENDER_EYE,
            Items.BLAZE_ROD};
    /** Other item types put in; the backpack keeps the rest of its slots empty. */
    private static final int OTHER_TYPES = 8;

    TravelersBackpackTest() {
        super(-4);
    }

    /** Server thread: puts the backpack on the player's back. */
    abstract void wear(ServerPlayer player, ItemStack backpack);

    /** Server thread: opens the worn backpack (its menu is then the player's container menu). */
    abstract void openWorn(ServerPlayer player);

    /** Server thread: takes the backpack off again (gone, not into the inventory). */
    abstract void takeOff(ServerPlayer player);

    @Override
    String name() {
        return "travelers";
    }

    @Override
    boolean isNetwork() {
        return false;
    }

    @Override
    int minTypes() {
        return NEEDED.length + OTHER_TYPES / 2;
    }

    @Override
    boolean resultsIntoStorage() {
        return true;
    }

    @Override
    boolean hasResultToggle() {
        return true;
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("travelersbackpack", path));
    }

    /** The backpack's menu on the server, opened if it is not. */
    private @Nullable BackpackBaseMenu menu(ServerPlayer player) {
        if (!(player.containerMenu instanceof BackpackBaseMenu)) {
            openWorn(player);
        }
        return player.containerMenu instanceof BackpackBaseMenu m ? m : null;
    }

    private static ServerPlayer player(ServerLevel level) {
        return level.getServer().getPlayerList().getPlayers().get(0);
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        wear(player, new ItemStack(item("standard")));
    }

    @Override
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
        BackpackBaseMenu m = menu(player);
        if (m == null) {
            return;
        }
        ItemStack upgrade = new ItemStack(item("crafting_upgrade"));
        for (int i = m.UPGRADE_START; i < m.UPGRADE_END; i++) {
            Slot slot = m.getSlot(i);
            if (!slot.hasItem() && slot.mayPlace(upgrade)) {
                slot.set(upgrade);
                break;
            }
        }
        setResultsToStorage(player, true);
    }

    @Override
    @SuppressWarnings("unchecked")
    void setResultsToStorage(ServerPlayer player, boolean on) {
        BackpackBaseMenu m = menu(player);
        DataComponentType<Boolean> toggle = (DataComponentType<Boolean>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("travelersbackpack", "shift_click_to_backpack"));
        if (m == null || toggle == null) {
            return;
        }
        for (int i = m.UPGRADE_START; i < m.UPGRADE_END; i++) {
            Slot slot = m.getSlot(i);
            if (slot.getItem().is(item("crafting_upgrade"))) {
                // like the upgrade's own button: the switch lives on the upgrade item
                ItemStack copy = slot.getItem().copy();
                copy.set(toggle, on);
                slot.set(copy);
            }
        }
    }

    private static boolean put(BackpackBaseMenu m, ItemStack stack) {
        for (int i = m.BACKPACK_INV_START; i < m.BACKPACK_INV_END; i++) {
            Slot slot = m.getSlot(i);
            if (!slot.hasItem() && slot.mayPlace(stack)) {
                slot.set(stack);
                return true;
            }
        }
        return false;
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        BackpackBaseMenu m = menu(player);
        if (m == null) {
            return -1;
        }
        int types = 0;
        for (Item item : NEEDED) {
            if (put(m, new ItemStack(item, 64))) {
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
            if (put(m, new ItemStack(item, 64))) {
                types++;
            }
        }
        return types;
    }

    @Override
    void insert(ServerPlayer player, ItemStack stack) {
        BackpackBaseMenu m = menu(player);
        if (m != null) {
            put(m, stack);
        }
    }

    @Override
    void fillUp(ServerPlayer player, List<Item> items) {
        BackpackBaseMenu m = menu(player);
        if (m == null) {
            return;
        }
        for (Item item : items) {
            if (item == Items.BLAZE_POWDER || item.getDefaultMaxStackSize() < 64) {
                continue;
            }
            if (!put(m, new ItemStack(item, 64))) {
                return; // full
            }
        }
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        BackpackBaseMenu m = menu(player(level));
        if (m == null) {
            return -1;
        }
        long taken = 0;
        for (int i = m.BACKPACK_INV_START; i < m.BACKPACK_INV_END; i++) {
            Slot slot = m.getSlot(i);
            if (slot.getItem().is(item)) {
                taken += slot.getItem().getCount();
                slot.set(ItemStack.EMPTY);
            }
        }
        return taken;
    }

    @Override
    void open(ServerPlayer player, ServerLevel level, BlockPos base) {
        openWorn(player);
    }

    @Override
    void finish(net.minecraft.client.Minecraft mc) {
        DevTest.onServer(mc, this::takeOff);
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
