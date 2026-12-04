package org.overengineer.fastcraftbook.devtest;

import mekanism.api.Action;
import mekanism.api.security.SecurityMode;
import mekanism.client.gui.element.tab.window.GuiCraftingWindowTab;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import mekanism.common.lib.frequency.Frequency;
import mekanism.common.lib.frequency.FrequencyType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.qio.TileEntityQIOComponent;
import mekanism.common.tile.qio.TileEntityQIODriveArray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Mekanism QIO test network: a drive array with two supermassive drives and a QIO dashboard on
 * the same public frequency. The dashboard opens without a crafting window; {@link #afterOpen}
 * opens one through the dashboard's crafting window tab, as a player would.
 */
final class QioTestNetwork extends TestNetwork {
    private static final String FREQUENCY = "fcbtest";

    QioTestNetwork() {
        super(11);
    }

    @Override
    String name() {
        return "qio";
    }

    @Override
    void build(ServerPlayer player, ServerLevel level, BlockPos base) {
        clear(level, base);
        level.setBlockAndUpdate(base, MekanismBlocks.QIO_DRIVE_ARRAY.defaultState());
        level.setBlockAndUpdate(terminalPos(base), MekanismBlocks.QIO_DASHBOARD.defaultState());
        for (BlockPos pos : new BlockPos[]{base, terminalPos(base)}) {
            if (level.getBlockEntity(pos) instanceof TileEntityQIOComponent c) {
                c.getFrequencyComponent().setFrequencyFromData(FrequencyType.QIO,
                        new Frequency.FrequencyIdentity(FREQUENCY, SecurityMode.PUBLIC, player.getUUID()), player.getUUID());
            }
        }
    }

    @Override
    void prepare(ServerPlayer player, ServerLevel level, BlockPos base) {
        if (level.getBlockEntity(base) instanceof TileEntityQIODriveArray array) {
            for (int i = 0; i < 2; i++) {
                array.getDriveSlots().get(i).setStack(MekanismItems.SUPERMASSIVE_QIO_DRIVE.asItem().getDefaultInstance());
            }
        }
    }

    private static @Nullable QIOFrequency frequency(ServerLevel level, BlockPos base) {
        return level.getBlockEntity(base) instanceof TileEntityQIOComponent c
                ? c.getFrequencyComponent().getFrequency(FrequencyType.QIO) : null;
    }

    @Override
    int fill(ServerPlayer player, ServerLevel level, BlockPos base, List<Item> items) {
        QIOFrequency freq = frequency(level, base);
        if (freq == null) {
            return -1;
        }
        int types = 0;
        for (Item item : items) {
            if (freq.massInsert(new ItemStack(item), 64, Action.EXECUTE) > 0) {
                types++;
            }
        }
        return types;
    }

    @Override
    long extractAll(ServerLevel level, BlockPos base, Item item) {
        QIOFrequency freq = frequency(level, base);
        return freq == null ? -1 : freq.massExtract(new ItemStack(item), Long.MAX_VALUE, Action.EXECUTE);
    }

    @Override
    BlockPos terminalPos(BlockPos base) {
        return base.west();
    }

    @Override
    Direction terminalFace() {
        return Direction.UP;
    }

    @Override
    void afterOpen(Minecraft mc) {
        if (!(mc.player.containerMenu instanceof QIOItemViewerContainer qio) || qio.getSelectedCraftingGrid() >= 0) {
            return;
        }
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof GuiCraftingWindowTab tab) {
                tab.onClick(tab.getX() + 1, tab.getY() + 1, 0);
                return;
            }
        }
    }

    @Override
    boolean craftingReady(Minecraft mc) {
        return mc.player.containerMenu instanceof QIOItemViewerContainer qio && qio.getSelectedCraftingGrid() >= 0;
    }

    /** The dashboard's own search: the book must still see every item, not just the matches. */
    @Override
    int filterView(Minecraft mc, String query) {
        if (mc.player.containerMenu instanceof QIOItemViewerContainer qio) {
            qio.updateSearch(mc.level, query, false);
            return qio.getQIOItemList().size();
        }
        return -1;
    }
}
