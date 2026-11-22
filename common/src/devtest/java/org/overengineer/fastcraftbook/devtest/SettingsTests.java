package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.DiagnosticsReport;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.DiagnosticsButton;
import org.overengineer.fastcraftbook.ui.RegenerateButton;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The settings screen (on 1.20.1 the book's own {@code BookSettingsScreen}): the "regenerate recipe
 * data" button drops the index and its disk cache and builds them again. The "open config file"
 * button is not pressed: it would open an editor on the desktop.
 */
final class SettingsTests {
    private SettingsTests() {
    }

    static void add(Scenario s) {
        int[] before = {-1};
        s.run("settings: open", mc -> Platform.get().openConfigScreen(null));
        s.step("settings: screen", 100, mc -> mc.screen != null && find(mc.screen, b -> true) != null);
        s.run("settings: client section", mc -> {
            // the book's own screen has the button on its only page; kept for the loaders' generated
            // screens (master), whose first page lists one button per config type
            if (regenerate(mc.screen) != null) {
                return;
            }
            Button section = find(mc.screen, b -> b.isActive() && !b.getMessage().getString().equals(Component.translatable("gui.done").getString()));
            s.check(section != null, "the settings screen offers the client section");
            if (section != null) section.onPress();
        });
        s.step("settings: section screen", 100, mc -> mc.screen != null && regenerate(mc.screen) != null);
        s.run("settings: regenerate", mc -> {
            Button b = regenerate(mc.screen);
            s.check(b != null, "the client settings end with the regenerate recipe data button");
            s.screenshot(mc, "settings-regenerate");
            // M19: "copy diagnostics" next to it; the report goes to a capture, not the user's clipboard
            Button diag = find(mc.screen, x -> x.getMessage().getString().equals(Component.translatable(DiagnosticsButton.BUTTON).getString()));
            s.check(diag != null, "the client settings have the copy diagnostics button");
            if (diag != null) {
                String[] copied = {null};
                java.util.function.Consumer<String> clipboard = DiagnosticsReport.clipboard;
                DiagnosticsReport.clipboard = text -> copied[0] = text;
                try {
                    diag.onPress();
                } finally {
                    DiagnosticsReport.clipboard = clipboard;
                }
                String r = copied[0] == null ? "" : copied[0];
                s.check(r.startsWith("Fast Craft Book diagnostics") && r.contains("fastcraftbook@") && r.contains("minecraft@")
                        && r.contains("recipes=" + BookRuntime.index().recipeCount) && r.contains("source " + BookRuntime.viewer().id())
                        && r.contains("JEI/EMI Optimizations: ") && r.contains("log level: ") && r.contains("warnings: "),
                        "the button copies the report (versions, viewer, index, JEI/EMI Optimizations, log level, warnings)");
                s.log("diagnostics report: " + r.replace('\n', '|'));
            }
            before[0] = BookRuntime.index().recipeCount;
            s.check(cacheFiles() > 0, "an index cache file exists before (" + cacheFiles() + ")");
            b.onPress();
            s.check(BookRuntime.index() == null, "the button drops the index");
            s.check(cacheFiles() == 0, "and deletes the disk cache (" + cacheFiles() + ")");
            s.check(!b.active, "the button is greyed out after the click");
            mc.setScreen(null);
        });
        s.step("settings: index rebuilt", 20 * 120, mc -> BookRuntime.state() != null);
        s.step("settings: cache written again", 20 * 30, mc -> cacheFiles() > 0);
        s.run("settings: rebuilt index", mc -> s.check(BookRuntime.index().recipeCount == before[0],
                "the index is built again from the viewer (" + BookRuntime.index().recipeCount + "/" + before[0] + ")"));
    }

    private static @Nullable Button regenerate(GuiEventListener root) {
        String label = Component.translatable(RegenerateButton.BUTTON).getString();
        return find(root, b -> b.getMessage().getString().equals(label));
    }

    /** Depth-first search through the screen's widgets, including those in option lists. */
    private static @Nullable Button find(GuiEventListener node, Predicate<Button> test) {
        if (node instanceof Button b && test.test(b)) {
            return b;
        }
        if (node instanceof ContainerEventHandler c) {
            for (GuiEventListener child : c.children()) {
                Button found = find(child, test);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static long cacheFiles() {
        Path dir = Platform.get().gameDir().resolve("fastcraftbook").resolve("cache");
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.toString().endsWith(".bin")).count();
        } catch (IOException e) {
            return -1;
        }
    }
}
