package org.overengineer.fastcraftbook.devtest;

import com.tiviacz.travelersbackpack.inventory.menu.BackpackBaseMenu;
import com.tiviacz.travelersbackpack.inventory.upgrades.crafting.CraftingUpgrade;
import com.tiviacz.travelersbackpack.network.ServerboundActionTagPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Traveler's Backpack: a backpack the player wears, with a crafting upgrade, opened like its
 * open key does. Compiled in each loader's devtest source set against that loader's Traveler's
 * Backpack; only wearing and opening differ between the loaders (the subclasses), the rest goes
 * through the backpack's menu on the server: its storage, upgrade slots and the upgrade's
 * "shift click into backpack" switch (off by default, switched on here, and off for one check).
 *
 * <p>Also placed: the same backpack set down as a block in front of the player and opened by a right click (its menu is
 * the block entity's, the same class family), and with its crafting tab closed, where the result slot gives nothing out.
 */
abstract class TravelersBackpackTest extends TestNetwork {
    private static final Item[] NEEDED = {Items.GLASS, Items.OBSIDIAN, Items.NETHER_STAR, Items.GHAST_TEAR, Items.ENDER_EYE,
            Items.BLAZE_ROD};
    /** Other item types put in; the backpack keeps the rest of its slots empty. */
    private static final int OTHER_TYPES = 8;

    /** The backpack stands in the world as a block (opened by a right click) instead of being worn. */
    private final boolean placed;

    TravelersBackpackTest(boolean placed) {
        super(-4);
        this.placed = placed;
    }

    /** Server thread: puts the backpack on the player's back. */
    abstract void wear(ServerPlayer player, ItemStack backpack);

    /** Server thread: opens the worn backpack (its menu is then the player's container menu). */
    abstract void openWorn(ServerPlayer player);

    /** Server thread: takes the backpack off again (gone, not into the inventory). */
    abstract void takeOff(ServerPlayer player);

    @Override
    String name() {
        return placed ? "travelers-placed" : "travelers";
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

    @Override
    boolean hasResultTab() {
        return !placed; // the worn backpack is enough for the tab: it is the same slot and the same menu class
    }

    /** The crafting upgrade's tab, opened and closed like its own button does (and like the book's transfer does). */
    @Override
    void setResultTab(Minecraft mc, boolean open) {
        if (mc.player.containerMenu instanceof BackpackBaseMenu m) {
            m.getWrapper().getUpgrade(CraftingUpgrade.class).ifPresent(c ->
                    ServerboundActionTagPacket.create(ServerboundActionTagPacket.UPGRADE_TAB, c.getDataHolderSlot(), open, 0));
        }
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("travelersbackpack", path));
    }

    /** The backpack's menu on the server, opened if it is not. */
    private @Nullable BackpackBaseMenu menu(ServerPlayer player) {
        if (!(player.containerMenu instanceof BackpackBaseMenu)) {
            open(player, player.serverLevel(), base(player));
        }
        return player.containerMenu instanceof BackpackBaseMenu m ? m : null;
    }

    private static ServerPlayer player(ServerLevel level) {
        return level.getServer().getPlayerList().getPlayers().get(0);
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        ItemStack backpack = new ItemStack(item("standard"));
        if (!placed) {
            wear(player, backpack);
            return;
        }
        clear(level, base);
        BlockPos ground = base.below();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false);
        // like a player: the backpack in the hand, a sneaking right click on the ground (a plain one puts it on the back)
        net.minecraft.world.level.block.Block block = ((BlockItem) backpack.getItem()).getBlock(); // the stack is used up
        ItemStack held = player.getMainHandItem().copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, backpack);
        player.setShiftKeyDown(true);
        player.setPose(net.minecraft.world.entity.Pose.CROUCHING); // Fabric's Traveler's asks isCrouching, which is the pose
        var result = player.gameMode.useItemOn(player, level, backpack, InteractionHand.MAIN_HAND, hit);
        player.setShiftKeyDown(false);
        player.setPose(net.minecraft.world.entity.Pose.STANDING);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        if (!level.getBlockState(base).is(block)) {
            StringBuilder near = new StringBuilder();
            for (BlockPos q : BlockPos.betweenClosed(base.offset(-2, -2, -2), base.offset(2, 2, 2))) {
                if (level.getBlockState(q).is(block)) {
                    near.append(q.toShortString()).append(' ');
                }
            }
            throw new IllegalStateException("the backpack was not placed at " + base + " (found at " + near + "; " + level.getBlockState(base) + ", " + result + ")");
        }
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
        if (placed) {
            super.open(player, level, base); // the right click of a player
        } else {
            openWorn(player);
        }
    }

    @Override
    void finish(net.minecraft.client.Minecraft mc) {
        if (placed) {
            DevTest.onServer(mc, p -> clear(p.serverLevel(), base(p)));
        } else {
            DevTest.onServer(mc, this::takeOff);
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
