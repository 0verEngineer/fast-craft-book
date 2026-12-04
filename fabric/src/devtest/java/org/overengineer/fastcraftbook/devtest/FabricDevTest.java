package org.overengineer.fastcraftbook.devtest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.overengineer.fastcraftbook.platform.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Fabric glue of the test harness (entrypoint of the dev-only mod {@code fastcraftbook_devtest}):
 * forwards Fabric API's events to {@link DevTest} and {@link BackgroundWindow} and provides
 * {@link DevHooks}. A click goes through the same per-screen event the book listens to.
 */
public final class FabricDevTest implements ClientModInitializer, DevHooks {
    private static final Identifier BEFORE = Identifier.fromNamespaceAndPath("fastcraftbook_devtest", "before_book");
    private static final Identifier AFTER = Identifier.fromNamespaceAndPath("fastcraftbook_devtest", "after_book");

    @Override
    public void onInitializeClient() {
        DevHooks.set(this);
        UpdateCheckTests.early(); // before the first client tick: the start-up update check gets a canned answer
        // the test recipe type whose result depends on its ingredients (dev runtime only)
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.RECIPE_SERIALIZER,
                MaterialVariantRecipe.SERIALIZER_ID, MaterialVariantRecipe.SERIALIZER);
        // since 1.21.2 Fabric sends a client (and JEI) only the recipes of serializers registered for it
        net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization.synchronizeRecipeSerializer(MaterialVariantRecipe.SERIALIZER);
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            DevTest.onScreenInit(screen);
            // the side panel draws after the background, the fullscreen book after the screen
            var background = ScreenEvents.afterBackground(screen);
            background.addPhaseOrdering(BEFORE, Event.DEFAULT_PHASE);
            background.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            background.register(BEFORE, (s, g, mx, my, delta) -> DevTest.beforeBook());
            background.register(AFTER, (s, g, mx, my, delta) -> DevTest.afterBook(g));
            var render = ScreenEvents.afterExtract(screen);
            render.addPhaseOrdering(BEFORE, Event.DEFAULT_PHASE);
            render.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            render.register(BEFORE, (s, g, mx, my, delta) -> DevTest.beforeBook());
            render.register(AFTER, (s, g, mx, my, delta) -> DevTest.afterBook(g));
            ScreenEvents.beforeExtract(screen).register((s, g, mx, my, delta) -> BackgroundWindow.onFrame());
        });
        // frames: once per rendered world frame (the test world is always loaded behind the screens)
        LevelRenderEvents.END_MAIN.register(ctx -> DevTest.onFrame());
        ClientTickEvents.START_CLIENT_TICK.register(mc -> BackgroundWindow.onTickPre());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            DevTest.onTick();
            BackgroundWindow.onTick();
        });
    }

    @Override
    public void click(Screen screen, double x, double y, int button) {
        if (screen != null) {
            ScreenMouseEvents.allowMouseClick(screen).invoker().allowMouseClick(screen,
                    new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0)));
        }
    }

    @Override
    public void type(Screen screen, char c) {
        if (screen != null) {
            screen.charTyped(new net.minecraft.client.input.CharacterEvent(c)); // Fabric has no event for it: the screen hands it to its focused child
        }
    }

    @Override
    public boolean key(Screen screen, int key, int scan, int modifiers) {
        net.minecraft.client.input.KeyEvent event = new net.minecraft.client.input.KeyEvent(key, scan, modifiers);
        if (!ScreenKeyboardEvents.allowKeyPress(screen).invoker().allowKeyPress(screen, event)) {
            return true;
        }
        screen.keyPressed(event);
        return false;
    }

    @Override
    public boolean scroll(Screen screen, double x, double y, double deltaY) {
        if (!ScreenMouseEvents.allowMouseScroll(screen).invoker().allowMouseScroll(screen, x, y, 0, deltaY)) {
            return true;
        }
        screen.mouseScrolled(x, y, 0, deltaY);
        return false;
    }

    @Override
    public boolean release(Screen screen, double x, double y, int button) {
        var event = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0));
        if (!ScreenMouseEvents.allowMouseRelease(screen).invoker().allowMouseRelease(screen, event)) {
            return true;
        }
        screen.mouseReleased(event);
        return false;
    }

    @Override
    public List<Supplier<TestNetwork>> storageNetworks() {
        List<Supplier<TestNetwork>> out = new ArrayList<>();
        // of the storage mods the test uses, Traveler's Backpack has a Fabric build (Refined Storage's adapter waits for one)
        if (org.overengineer.fastcraftbook.platform.Platform.get().isModLoaded("refinedstorage")) {
            out.add(() -> new RefinedStorageTestNetwork());
        }
        if (Platform.get().isModLoaded("travelersbackpack")) {
            out.add(() -> new FabricTravelersBackpackTest());
        }
        return out;
    }

    @Override
    public boolean measuresBook() {
        return true;
    }

    static Minecraft mc() {
        return Minecraft.getInstance();
    }
}
