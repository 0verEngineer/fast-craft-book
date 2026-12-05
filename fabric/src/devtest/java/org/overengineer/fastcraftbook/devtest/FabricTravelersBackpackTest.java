package org.overengineer.fastcraftbook.devtest;

import com.tiviacz.travelersbackpack.component.ComponentUtils;
import com.tiviacz.travelersbackpack.inventory.BackpackContainer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Traveler's Backpack on Fabric: worn through its player component, opened like its open key does. */
final class FabricTravelersBackpackTest extends TravelersBackpackTest {
    FabricTravelersBackpackTest(boolean placed) {
        super(placed);
    }

    @Override
    void wear(ServerPlayer player, ItemStack backpack) {
        ComponentUtils.equipBackpack(player, backpack);
    }

    @Override
    void openWorn(ServerPlayer player) {
        BackpackContainer.openBackpack(player, ComponentUtils.getWearingBackpack(player), 2); // 2: the screen of a worn backpack (Reference.WEARABLE_SCREEN_ID)
    }

    @Override
    void takeOff(ServerPlayer player) {
        ComponentUtils.getComponent(player).ifPresent(a -> {
            a.removeWearable();
            a.synchronise();
        });
    }
}
