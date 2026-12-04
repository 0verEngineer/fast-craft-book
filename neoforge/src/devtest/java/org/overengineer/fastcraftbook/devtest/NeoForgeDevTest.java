package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.overengineer.fastcraftbook.platform.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * NeoForge glue of the test harness: forwards NeoForge's events to {@link DevTest} and
 * {@link BackgroundWindow} and provides {@link DevHooks}. Storage test networks for AE2, Mekanism
 * and Sophisticated Storage live in this module (they import NeoForge-only mods).
 */
@EventBusSubscriber(modid = "fastcraftbook_devtest", value = Dist.CLIENT)
final class NeoForgeDevTest implements DevHooks {
    static {
        DevHooks.set(new NeoForgeDevTest());
        UpdateCheckTests.early(); // before the first client tick: the start-up update check gets a canned answer
    }

    @Override
    public void click(Screen screen, double x, double y, int button) {
        ClientHooks.onScreenMouseClickedPre(screen,
                new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0)), false);
    }

    @Override
    public void type(Screen screen, char c) {
        var event = new net.minecraft.client.input.CharacterEvent(c);
        if (!ClientHooks.onScreenCharTypedPre(screen, event)) {
            screen.charTyped(event);
        }
    }

    @Override
    public boolean key(Screen screen, int key, int scan, int modifiers) {
        net.minecraft.client.input.KeyEvent event = new net.minecraft.client.input.KeyEvent(key, scan, modifiers);
        if (ClientHooks.onScreenKeyPressedPre(screen, event)) {
            return true;
        }
        screen.keyPressed(event);
        return false;
    }

    @Override
    public boolean scroll(Screen screen, double x, double y, double deltaY) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (ClientHooks.onScreenMouseScrollPre(mc.mouseHandler, screen, 0, deltaY)) {
            return true;
        }
        screen.mouseScrolled(x, y, 0, deltaY);
        return false;
    }

    @Override
    public boolean release(Screen screen, double x, double y, int button) {
        var event = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0));
        if (ClientHooks.onScreenMouseReleasedPre(screen, event)) {
            return true;
        }
        screen.mouseReleased(event);
        return false;
    }

    @Override
    public List<Supplier<TestNetwork>> storageNetworks() {
        List<Supplier<TestNetwork>> out = new ArrayList<>();
        Platform p = Platform.get();
        if (p.isModLoaded("ae2")) {
            out.add(() -> new Ae2TestNetwork());
        }
        if (p.isModLoaded("refinedstorage")) {
            out.add(() -> new RefinedStorageTestNetwork());
        }
        if (p.isModLoaded("sophisticatedstorage")) {
            out.add(() -> new SophisticatedTestStorage());
        }
        if (p.isModLoaded("sophisticatedbackpacks")) {
            out.add(() -> new SophisticatedBackpackTest());
        }
        if (p.isModLoaded("travelersbackpack")) {
            out.add(() -> new NeoForgeTravelersBackpackTest());
        }
        return out;
    }

    @Override
    public boolean measuresBook() {
        return true;
    }

    /** The test recipe type whose result depends on its ingredients (dev runtime only). */
    @EventBusSubscriber(modid = "fastcraftbook_devtest", value = Dist.CLIENT) // a mod bus event: NeoForge picks the bus
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void register(net.neoforged.neoforge.registries.RegisterEvent e) {
            e.register(net.minecraft.core.registries.Registries.RECIPE_SERIALIZER, MaterialVariantRecipe.SERIALIZER_ID,
                    () -> MaterialVariantRecipe.SERIALIZER);
        }
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post e) {
        DevTest.onScreenInit(e.getScreen());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void beforeBook(ScreenEvent.Render.Post e) {
        DevTest.beforeBook();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void afterBook(ScreenEvent.Render.Post e) {
        DevTest.afterBook(e.getGuiGraphics());
    }

    // the side panel draws after the background, the fullscreen book after the screen: measure both
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void beforeBookBackground(ScreenEvent.Render.Background e) {
        DevTest.beforeBook();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void afterBookBackground(ScreenEvent.Render.Background e) {
        DevTest.afterBook(e.getGuiGraphics());
    }

    @SubscribeEvent
    static void onFramePre(RenderFrameEvent.Pre e) {
        BackgroundWindow.onFrame();
    }

    @SubscribeEvent
    static void onFramePost(RenderFrameEvent.Post e) {
        DevTest.onFrame();
    }

    @SubscribeEvent
    static void onTickPre(ClientTickEvent.Pre e) {
        BackgroundWindow.onTickPre();
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post e) {
        DevTest.onTick();
        BackgroundWindow.onTick();
    }
}
