package org.overengineer.fastcraftbook.fabric;

import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.v5.ModConfigEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.fml.config.ModConfig;
import org.overengineer.fastcraftbook.FastCraftBookClient;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.command.FastCraftBookCommand;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.Keys;

/**
 * Fabric entry point: installs {@link FabricPlatform}, registers the config through Forge Config
 * API Port and forwards Fabric API's events. Fabric's screen events are per screen and
 * registered when a screen is initialised; "allow" events returning false cancel.
 */
public final class FastCraftBookFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Platform.set(new FabricPlatform());
        org.overengineer.fastcraftbook.ConfigMigration.migrateFile(Platform.get().configDir()); // instantCraft.enabled -> mode (M32)
        ConfigRegistry.INSTANCE.register(FastCraftBookClient.MOD_ID, ModConfig.Type.CLIENT, FastCraftBookConfig.SPEC);
        ModConfigEvents.reloading(FastCraftBookClient.MOD_ID).register(config -> FastCraftBookClient.configFileReloaded());
        FabricPlatform.registerConfigScreen();
        Keys.all().forEach(KeyMappingHelper::registerKeyMapping);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> FastCraftBookClient.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> FastCraftBookClient.loggingOut());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
                FastCraftBookCommand.<FabricClientCommandSource>build(FabricClientCommandSource::sendFeedback,
                        FabricClientCommandSource::sendError)));

        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            BookController.onInit(screen);
            if (!(screen instanceof AbstractContainerScreen<?>)) {
                return;
            }
            CharForwarder chars = new CharForwarder(screen);
            Screens.getWidgets(screen).add(chars);
            ScreenEvents.afterBackground(screen).register((s, g, mouseX, mouseY, delta) ->
                    BookController.onRenderBackground(s, g, mouseX, mouseY));
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> BookController.onRender(s, g, mouseX, mouseY));
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (BookController.onMousePressed(s, click.x(), click.y(), click.button())) {
                    s.setFocused(chars); // typed characters reach the book's search field
                    return false;
                }
                return true;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> !BookController.onMouseReleased(s));
            ScreenMouseEvents.allowMouseDrag(screen).register((s, click, dx, dy) -> !BookController.onMouseDragged(s));
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mouseX, mouseY, h, v) ->
                    !BookController.onScroll(s, mouseX, mouseY, v != 0 ? v : h)); // macOS: Shift + wheel scrolls horizontally
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, key) -> {
                boolean consumed = BookController.onKey(s, key.key(), key.scancode(), key.modifiers());
                if (BookController.searchFocused(s)) {
                    s.setFocused(chars); // the search key (also when it goes on to the viewer): typing reaches the book
                }
                return !consumed;
            });
            if (BookController.searchFocused(screen)) {
                screen.setFocused(chars); // the screen was initialised again (resize, back from another screen)
            }
            ScreenEvents.remove(screen).register(BookController::onClosing);
        });

        FastCraftBookClient.init();
    }
}
