package org.overengineer.fastcraftbook;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.overengineer.fastcraftbook.command.PageSoundCommand;
import org.overengineer.fastcraftbook.feature.ChainCrafter;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.feature.PinManager;
import org.overengineer.fastcraftbook.query.StationResolver;
import org.overengineer.fastcraftbook.feature.ModNameProvider;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.CreativeTabFilter;
import org.overengineer.fastcraftbook.ui.Keys;

@Mod(value = FastCraftBook.MOD_ID, dist = Dist.CLIENT)
public final class FastCraftBook {
    public static final String MOD_ID = "fastcraftbook";

    public FastCraftBook(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, FastCraftBookConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(Keys::register);
        // fired on NeoForge's config watcher thread: touch the UI on the client thread only
        modBus.addListener((ModConfigEvent.Reloading e) -> Minecraft.getInstance().execute(BookController::invalidate));

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            BookRuntime.tick(mc);
            InstantCraftManager.tick(mc);
            ChainCrafter.tick(mc);
            CreativeTabFilter.tick(mc);
            BookController.tick(mc);
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            BookRuntime.reset();
            InstantCraftManager.disarm();
            ChainCrafter.stop();
            CreativeTabFilter.clear();
            BookController.reset();
        });
        NeoForge.EVENT_BUS.addListener(PageSoundCommand::register);
        BookController.register();
        if (!org.overengineer.fastcraftbook.viewer.Viewers.anyInstalled()) {
            Diagnostics.LOG.warn("No recipe viewer installed (JEI, EMI or REI): the book has no recipes to show");
        }
        BookRuntime.addIndexListener(() -> {
            StationResolver.clear();
            PinManager.onIndexChanged();
            BookPanel.onIndexChanged();
            CreativeTabFilter.schedulePrebuild();
            ModNameProvider.clear(); // the language may have changed
            BookController.invalidate();
        });
    }
}
