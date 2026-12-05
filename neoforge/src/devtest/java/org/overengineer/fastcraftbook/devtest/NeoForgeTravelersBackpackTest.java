package org.overengineer.fastcraftbook.devtest;

import com.tiviacz.travelersbackpack.attachment.AttachmentUtils;
import com.tiviacz.travelersbackpack.inventory.BackpackContainer;
import com.tiviacz.travelersbackpack.util.Reference;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Traveler's Backpack on NeoForge: worn through its player attachment, opened like its open key does. */
final class NeoForgeTravelersBackpackTest extends TravelersBackpackTest {
    NeoForgeTravelersBackpackTest(boolean placed) {
        super(placed);
    }

    @Override
    void wear(ServerPlayer player, ItemStack backpack) {
        AttachmentUtils.equipBackpack(player, backpack);
    }

    @Override
    void openWorn(ServerPlayer player) {
        BackpackContainer.openBackpack(player, AttachmentUtils.getWearingBackpack(player), Reference.WEARABLE_SCREEN_ID);
    }

    @Override
    void takeOff(ServerPlayer player) {
        AttachmentUtils.getAttachment(player).ifPresent(a -> {
            a.removeWearable();
            a.synchronise();
        });
    }
}
