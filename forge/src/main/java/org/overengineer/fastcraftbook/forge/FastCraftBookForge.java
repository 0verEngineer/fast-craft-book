package org.overengineer.fastcraftbook.forge;

import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.overengineer.fastcraftbook.FastCraftBookClient;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.command.FastCraftBookCommand;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.Keys;

/**
 * Forge entry point: installs {@link ForgePlatform} and forwards Forge's events. Client only: on a
 * dedicated server the constructor does nothing (Forge 1.20.1's {@code @Mod} has no dist filter).
 */
@Mod(FastCraftBookClient.MOD_ID)
public final class FastCraftBookForge {
    public FastCraftBookForge() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            Client.init();
        }
    }

    /** Separate class: its client classes are only loaded on the client. */
    private static final class Client {
        static void init() {
            IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
            Platform.set(new ForgePlatform());
            org.overengineer.fastcraftbook.ConfigMigration.migrateFile(Platform.get().configDir()); // instantCraft.enabled -> mode (M32)
            ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, FastCraftBookConfig.SPEC);
            // Forge 1.20.1 has no generic config screen; the mod list's "Config" opens the book's own
            ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory(
                            (mc, parent) -> new org.overengineer.fastcraftbook.ui.BookSettingsScreen(parent)));
            modBus.addListener((RegisterKeyMappingsEvent e) -> Keys.all().forEach(e::register));
            // fired on Forge's config watcher thread; the hook hops to the client thread
            modBus.addListener((ModConfigEvent.Reloading e) -> FastCraftBookClient.configFileReloaded());

            IEventBus bus = MinecraftForge.EVENT_BUS;
            bus.addListener((TickEvent.ClientTickEvent e) -> {
                if (e.phase == TickEvent.Phase.END) {
                    FastCraftBookClient.tick();
                }
            });
            bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> FastCraftBookClient.loggingOut());
            bus.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(
                    FastCraftBookCommand.<CommandSourceStack>build((s, msg) -> s.sendSuccess(() -> msg, false),
                            CommandSourceStack::sendFailure)));

            bus.addListener((ScreenEvent.Init.Post e) -> BookController.onInit(e.getScreen()));
            bus.addListener((ScreenEvent.Render.Post e) ->
                    BookController.onRender(e.getScreen(), e.getGuiGraphics(), e.getMouseX(), e.getMouseY()));
            bus.addListener(EventPriority.HIGH, (ScreenEvent.MouseButtonPressed.Pre e) -> {
                if (BookController.onMousePressed(e.getScreen(), e.getMouseX(), e.getMouseY(), e.getButton())) {
                    e.setCanceled(true);
                }
            });
            bus.addListener(EventPriority.HIGH, (ScreenEvent.MouseButtonReleased.Pre e) -> {
                if (BookController.onMouseReleased(e.getScreen())) {
                    e.setCanceled(true);
                }
            });
            bus.addListener(EventPriority.HIGH, (ScreenEvent.MouseDragged.Pre e) -> {
                if (BookController.onMouseDragged(e.getScreen())) {
                    e.setCanceled(true);
                }
            });
            bus.addListener(EventPriority.HIGH, (ScreenEvent.MouseScrolled.Pre e) -> {
                if (BookController.onScroll(e.getScreen(), e.getMouseX(), e.getMouseY(), e.getScrollDelta())) {
                    e.setCanceled(true);
                }
            });
            bus.addListener(EventPriority.HIGH, (ScreenEvent.KeyPressed.Pre e) -> {
                if (BookController.onKey(e.getScreen(), e.getKeyCode(), e.getScanCode(), e.getModifiers())) {
                    e.setCanceled(true);
                }
            });
            bus.addListener(EventPriority.HIGH, (ScreenEvent.CharacterTyped.Pre e) -> {
                if (BookController.onChar(e.getScreen(), e.getCodePoint(), e.getModifiers())) {
                    e.setCanceled(true);
                }
            });
            bus.addListener((ScreenEvent.Closing e) -> BookController.onClosing(e.getScreen()));

            FastCraftBookClient.init();
        }
    }
}
