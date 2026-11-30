package org.overengineer.fastcraftbook.feature;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.update.BuildInfo;
import org.overengineer.fastcraftbook.update.UpdateCheck;

import java.util.ArrayList;
import java.util.List;

/**
 * Update check (option {@code checkForUpdates}): once per game start, on a background thread, asks
 * GitHub's release list for a newer release of this loader and Minecraft version
 * ({@link UpdateCheck}) and, if there is one, writes one chat message when the player is in a world
 * (the first world join, or later if the answer comes later): the new and the installed version and up
 * to three links, [CurseForge] (only with {@code curseforge_url} set), [Direct] (the release's jar, only
 * if it has one) and [GitHub] (the release page). Failures stay quiet: one DEBUG line, no message.
 * Client thread except the check itself.
 */
public final class UpdateNotifier {
    public static final String KEY_AVAILABLE = "fastcraftbook.update.available";
    public static final String KEY_CURSEFORGE = "fastcraftbook.update.curseforge";
    public static final String KEY_DIRECT = "fastcraftbook.update.direct";
    public static final String KEY_GITHUB = "fastcraftbook.update.github";
    public static final String KEY_LINK_TOOLTIP = "fastcraftbook.update.link.tooltip";

    private static boolean started;
    private static boolean shown;
    private static volatile UpdateCheck.@Nullable Outcome outcome;
    private static volatile int generation; // a reset drops the answer of a check still running
    private static String installed = "?";
    private static @Nullable String curseforge;

    // in-game test hooks (only the devtest source set sets them)
    private static UpdateCheck.@Nullable Source testSource;
    private static @Nullable String testInstalled;
    private static @Nullable String testCurseforge;
    private static int messages;
    private static @Nullable Component lastMessage;
    private static int checks;

    private UpdateNotifier() {
    }

    /** End of every client tick, once the config is loaded. */
    public static void tick(Minecraft mc) {
        if (!FastCraftBookConfig.bool(FastCraftBookConfig.CHECK_FOR_UPDATES)) {
            return; // off: no request, no message
        }
        if (!started) {
            started = true;
            start();
            return;
        }
        UpdateCheck.Outcome o = outcome;
        if (!shown && o != null && mc.player != null && mc.level != null) {
            shown = true;
            if (o.kind() == UpdateCheck.Kind.FOUND && o.update() != null) {
                show(mc, o.update());
            }
        }
    }

    private static void start() {
        BuildInfo build;
        try {
            build = BuildInfo.load();
        } catch (java.io.IOException e) {
            finish(UpdateCheck.Outcome.failed(e.getMessage()));
            return;
        }
        installed = testInstalled != null ? testInstalled : build.version();
        curseforge = testCurseforge != null ? (testCurseforge.isEmpty() ? null : testCurseforge) : build.curseforgeUrl();
        String version = installed;
        String combination = combination(build);
        UpdateCheck.Source source = testSource != null ? testSource : UpdateCheck.github(build.version());
        checks++;
        int gen = generation;
        Thread t = new Thread(() -> {
            UpdateCheck.Outcome o;
            try {
                o = UpdateCheck.run(source, UpdateCheck.GITHUB_RELEASES, version, combination);
            } catch (Throwable e) { // never let the check thread die loudly
                o = UpdateCheck.Outcome.failed(e.toString());
            }
            if (gen == generation) {
                finish(o);
            }
        }, "FastCraftBook-UpdateCheck");
        t.setDaemon(true);
        t.start();
    }

    /** {@code <loader>-<mc>} as in the release tags: the running loader and the Minecraft version the jar is built for. */
    public static String combination(BuildInfo build) {
        return Platform.get().loader() + "-" + build.minecraft();
    }

    private static void finish(UpdateCheck.Outcome o) {
        if (Diagnostics.debug()) {
            Diagnostics.debug("update check: {} {}", o.kind() == UpdateCheck.Kind.FAILED ? "failed, no message:"
                    : o.kind() == UpdateCheck.Kind.FOUND ? "newer version" : "up to date:", o.detail());
        }
        outcome = o;
    }

    private static void show(Minecraft mc, UpdateCheck.Update u) {
        Component message = message(u, installed, curseforge);
        mc.gui.hud.getChat().addClientSystemMessage(message);
        messages++;
        lastMessage = message;
    }

    /**
     * "Fast Craft Book 0.2.12-beta.1 is available (installed: 0.2.11-beta.1): [CurseForge] [Direct] [GitHub]";
     * a link without a URL is left out.
     */
    static Component message(UpdateCheck.Update u, String installed, @Nullable String curseforge) {
        MutableComponent m = Component.translatable(KEY_AVAILABLE, u.version(), installed).withStyle(ChatFormatting.YELLOW);
        link(m, KEY_CURSEFORGE, curseforge);
        link(m, KEY_DIRECT, u.jarUrl());
        link(m, KEY_GITHUB, u.pageUrl());
        return m;
    }

    /**
     * Appends " [label]", underlined, opening {@code url} on click and showing it on hover; nothing without a
     * URL or with one that is not a valid URI (ClickEvent.OpenUrl takes a URI since 1.21.5).
     */
    private static void link(MutableComponent m, String key, @Nullable String url) {
        if (url == null) {
            return;
        }
        java.net.URI uri;
        try {
            uri = java.net.URI.create(url);
        } catch (IllegalArgumentException e) {
            return;
        }
        m.append(Component.literal(" ")).append(Component.literal("[").append(Component.translatable(key)).append("]").withStyle(s -> s
                .withColor(ChatFormatting.AQUA)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenUrl(uri))
                .withHoverEvent(new HoverEvent.ShowText(Component.translatable(KEY_LINK_TOOLTIP, url)))));
    }

    /** The click URLs of a message, in order (in-game test). */
    public static List<String> linkUrls(Component message) {
        List<String> out = new ArrayList<>();
        collect(message, out);
        return out;
    }

    private static void collect(Component c, List<String> out) {
        if (c.getStyle().getClickEvent() instanceof ClickEvent.OpenUrl open) {
            out.add(open.uri().toString());
        }
        for (Component sibling : c.getSiblings()) {
            collect(sibling, out);
        }
    }

    // ---- in-game test hooks

    /**
     * Test client: checks against {@code source} instead of GitHub (null: GitHub), as if
     * {@code installed} were the installed version (null: the real one) and {@code curseforge} the
     * CurseForge page (null: the build's, "": none), and allows the check and the message once more.
     * Call it before the first tick to replace the start-up check.
     */
    public static void debugReset(UpdateCheck.@Nullable Source source, @Nullable String installed, @Nullable String curseforge) {
        testSource = source;
        testInstalled = installed;
        testCurseforge = curseforge;
        generation++;
        started = false;
        shown = false;
        outcome = null;
    }

    /** The outcome of the last check, null while it runs. */
    public static UpdateCheck.@Nullable Outcome debugOutcome() {
        return outcome;
    }

    /** True once the last check's outcome was handled (message shown or not). */
    public static boolean debugSettled() {
        return shown;
    }

    public static int debugMessages() {
        return messages;
    }

    /** Checks started so far (none while the option is off). */
    public static int debugChecks() {
        return checks;
    }

    public static @Nullable Component debugLastMessage() {
        return lastMessage;
    }
}
