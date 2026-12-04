package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.overengineer.fastcraftbook.platform.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Forge glue of the test harness: the dev-only mod, forwards Forge's events to {@link DevTest} and
 * {@link BackgroundWindow} and provides {@link DevHooks}. Storage test networks for AE2, Refined
 * Storage, Mekanism and Sophisticated Storage live in this module (they import Forge-only mods).
 */
@Mod("fastcraftbook_devtest")
public final class ForgeDevTest implements DevHooks {
    static {
        DevHooks.set(new ForgeDevTest());
        UpdateCheckTests.early(); // before the first client tick: the start-up update check gets a canned answer
    }

    public ForgeDevTest() {
        // the dev-only mod; its events are the static subscribers in Events. The test recipe type whose result
        // depends on its ingredients is registered on the mod bus (dev runtime only).
        net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (net.minecraftforge.registries.RegisterEvent e) -> e.register(
                        net.minecraft.core.registries.Registries.RECIPE_SERIALIZER, MaterialVariantRecipe.SERIALIZER_ID,
                        () -> MaterialVariantRecipe.SERIALIZER));
    }

    @Override
    public void click(Screen screen, double x, double y, int button) {
        ForgeHooksClient.onScreenMouseClickedPre(screen, x, y, button);
    }

    @Override
    public void type(Screen screen, char c) {
        if (!ForgeHooksClient.onScreenCharTypedPre(screen, c, 0)) {
            screen.charTyped(c, 0);
        }
    }

    @Override
    public boolean key(Screen screen, int key, int scan, int modifiers) {
        if (ForgeHooksClient.onScreenKeyPressedPre(screen, key, scan, modifiers)) {
            return true;
        }
        screen.keyPressed(key, scan, modifiers);
        return false;
    }

    @Override
    public boolean scroll(Screen screen, double x, double y, double deltaY) {
        if (ForgeHooksClient.onScreenMouseScrollPre(net.minecraft.client.Minecraft.getInstance().mouseHandler, screen, deltaY)) {
            return true;
        }
        screen.mouseScrolled(x, y, deltaY);
        return false;
    }

    @Override
    public boolean release(Screen screen, double x, double y, int button) {
        if (ForgeHooksClient.onScreenMouseReleasedPre(screen, x, y, button)) {
            return true;
        }
        screen.mouseReleased(x, y, button);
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
        if (p.isModLoaded("mekanism")) {
            out.add(() -> new QioTestNetwork());
        }
        if (p.isModLoaded("sophisticatedstorage")) {
            out.add(() -> new SophisticatedTestStorage());
        }
        return out;
    }

    @Override
    public boolean measuresBook() {
        return true;
    }

    @Mod.EventBusSubscriber(modid = "fastcraftbook_devtest", value = Dist.CLIENT)
    static final class Events {
        private Events() {
        }

        @SubscribeEvent
        static void onScreenInit(ScreenEvent.Init.Post e) {
            if (e.getScreen() instanceof net.minecraftforge.client.gui.LoadingErrorScreen screen) {
                loadingErrors(screen);
                return;
            }
            DevTest.onScreenInit(e.getScreen());
        }

        /** Forge's screen for loading errors and warnings: log them; warnings only: go on to the title screen. */
        private static void loadingErrors(net.minecraftforge.client.gui.LoadingErrorScreen screen) {
            int errors = 0;
            for (String name : new String[]{"modLoadErrors", "modLoadWarnings"}) {
                try {
                    java.lang.reflect.Field f = screen.getClass().getDeclaredField(name);
                    f.setAccessible(true);
                    for (Object o : (List<?>) f.get(screen)) {
                        String text = o instanceof net.minecraftforge.fml.ModLoadingException ex ? ex.formatToString()
                                : o instanceof net.minecraftforge.fml.ModLoadingWarning w ? w.formatToString() : String.valueOf(o);
                        org.overengineer.fastcraftbook.Diagnostics.LOG.warn("[devtest] {}: {}", name, text);
                        if (name.equals("modLoadErrors")) {
                            errors++;
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    org.overengineer.fastcraftbook.Diagnostics.LOG.warn("[devtest] cannot read {}", name, ex);
                }
            }
            if (errors == 0) {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                mc.execute(() -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        static void beforeBook(ScreenEvent.Render.Post e) {
            DevTest.beforeBook();
        }

        @SubscribeEvent(priority = EventPriority.LOW)
        static void afterBook(ScreenEvent.Render.Post e) {
            DevTest.afterBook(e.getGuiGraphics());
        }

        @SubscribeEvent
        static void onFrame(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.START) {
                BackgroundWindow.onFrame();
            } else {
                DevTest.onFrame();
            }
        }

        @SubscribeEvent
        static void onTick(TickEvent.ClientTickEvent e) {
            if (e.phase == TickEvent.Phase.START) {
                BackgroundWindow.onTickPre();
            } else {
                DevTest.onTick();
                BackgroundWindow.onTick();
            }
        }
    }
}
