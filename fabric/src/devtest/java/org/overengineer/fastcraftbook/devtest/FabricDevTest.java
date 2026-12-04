package org.overengineer.fastcraftbook.devtest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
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
    private static final ResourceLocation BEFORE = ResourceLocation.fromNamespaceAndPath("fastcraftbook_devtest", "before_book");
    private static final ResourceLocation AFTER = ResourceLocation.fromNamespaceAndPath("fastcraftbook_devtest", "after_book");

    @Override
    public void onInitializeClient() {
        DevHooks.set(this);
        UpdateCheckTests.early(); // before the first client tick: the start-up update check gets a canned answer
        // the test recipe type whose result depends on its ingredients (dev runtime only)
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.RECIPE_SERIALIZER,
                MaterialVariantRecipe.SERIALIZER_ID, MaterialVariantRecipe.SERIALIZER);
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            DevTest.onScreenInit(screen);
            var render = ScreenEvents.afterRender(screen);
            render.addPhaseOrdering(BEFORE, Event.DEFAULT_PHASE);
            render.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            render.register(BEFORE, (s, g, mx, my, delta) -> DevTest.beforeBook());
            render.register(AFTER, (s, g, mx, my, delta) -> DevTest.afterBook(g));
            ScreenEvents.beforeRender(screen).register((s, g, mx, my, delta) -> BackgroundWindow.onFrame());
        });
        // frames: once per rendered world frame (the test world is always loaded behind the screens)
        WorldRenderEvents.END.register(ctx -> DevTest.onFrame());
        ClientTickEvents.START_CLIENT_TICK.register(mc -> BackgroundWindow.onTickPre());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            DevTest.onTick();
            BackgroundWindow.onTick();
        });
    }

    @Override
    public void click(Screen screen, double x, double y, int button) {
        if (screen != null) {
            ScreenMouseEvents.allowMouseClick(screen).invoker().allowMouseClick(screen, x, y, button);
        }
    }

    @Override
    public void type(Screen screen, char c) {
        if (screen != null) {
            screen.charTyped(c, 0); // Fabric has no event for it: the screen hands it to its focused child
        }
    }

    @Override
    public boolean key(Screen screen, int key, int scan, int modifiers) {
        if (!ScreenKeyboardEvents.allowKeyPress(screen).invoker().allowKeyPress(screen, key, scan, modifiers)) {
            return true;
        }
        screen.keyPressed(key, scan, modifiers);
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
        if (!ScreenMouseEvents.allowMouseRelease(screen).invoker().allowMouseRelease(screen, x, y, button)) {
            return true;
        }
        screen.mouseReleased(x, y, button);
        return false;
    }

    @Override
    public List<Supplier<TestNetwork>> storageNetworks() {
        List<Supplier<TestNetwork>> out = new ArrayList<>();
        // of the storage mods the test uses, Refined Storage and Traveler's Backpack have a Fabric build for 1.21.1
        if (Platform.get().isModLoaded("refinedstorage")) {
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
