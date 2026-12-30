package org.overengineer.fastcraftbook.neoforge;

import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.overengineer.fastcraftbook.FastCraftBookClient;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.command.FastCraftBookCommand;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.Keys;

/** NeoForge entry point: installs {@link NeoForgePlatform} and forwards NeoForge's events. */
@Mod(value = FastCraftBookClient.MOD_ID, dist = Dist.CLIENT)
public final class FastCraftBookNeoForge {
    public FastCraftBookNeoForge(IEventBus modBus, ModContainer container) {
        Platform.set(new NeoForgePlatform(container));
        org.overengineer.fastcraftbook.ConfigMigration.migrateFile(Platform.get().configDir()); // instantCraft.enabled -> mode (M32)
        container.registerConfig(ModConfig.Type.CLIENT, FastCraftBookConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new ConfigurationScreen(mod, parent, BookConfigSection::new));
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.registerCategory(Keys.CATEGORY);
            Keys.all().forEach(e::register);
        });
        // fired on NeoForge's config watcher thread; the hook hops to the client thread
        modBus.addListener((ModConfigEvent.Reloading e) -> FastCraftBookClient.configFileReloaded());

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> FastCraftBookClient.tick());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> FastCraftBookClient.loggingOut());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(
                FastCraftBookCommand.<CommandSourceStack>build((s, msg) -> s.sendSuccess(() -> msg, false),
                        CommandSourceStack::sendFailure)));

        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post e) -> BookController.onInit(e.getScreen()));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Background e) ->
                BookController.onRenderBackground(e.getScreen(), e.getGuiGraphics(), e.getMouseX(), e.getMouseY()));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post e) ->
                BookController.onRender(e.getScreen(), e.getGuiGraphics(), e.getMouseX(), e.getMouseY()));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ScreenEvent.MouseButtonPressed.Pre e) -> {
            if (BookController.onMousePressed(e.getScreen(), e.getMouseX(), e.getMouseY(), e.getButton())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ScreenEvent.MouseButtonReleased.Pre e) -> {
            if (BookController.onMouseReleased(e.getScreen())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ScreenEvent.MouseDragged.Pre e) -> {
            if (BookController.onMouseDragged(e.getScreen())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ScreenEvent.MouseScrolled.Pre e) -> {
            // macOS turns Shift + wheel into a horizontal scroll
            double delta = e.getScrollDeltaY() != 0 ? e.getScrollDeltaY() : e.getScrollDeltaX();
            if (BookController.onScroll(e.getScreen(), e.getMouseX(), e.getMouseY(), delta)) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ScreenEvent.KeyPressed.Pre e) -> {
            if (BookController.onKey(e.getScreen(), e.getKeyCode(), e.getScanCode(), e.getModifiers())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ScreenEvent.CharacterTyped.Pre e) -> {
            if (BookController.onChar(e.getScreen(), e.getCodePoint(), e.getModifiers())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Closing e) -> BookController.onClosing(e.getScreen()));

        FastCraftBookClient.init();
    }
}
