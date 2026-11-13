package org.overengineer.fastcraftbook;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = FastCraftBook.MOD_ID, dist = Dist.CLIENT)
public final class FastCraftBook {
    public static final String MOD_ID = "fastcraftbook";

    public FastCraftBook(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, FastCraftBookConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> BookRuntime.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> BookRuntime.reset());
    }
}
