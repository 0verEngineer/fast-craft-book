package org.overengineer.fastcraftbook.devtest;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.UpdateNotifier;
import org.overengineer.fastcraftbook.update.BuildInfo;
import org.overengineer.fastcraftbook.update.UpdateCheck;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * M23 update check. The test client never asks GitHub: {@link #early} replaces the start-up check's
 * source with a canned answer before the first tick. The scenario then checks the start-up message
 * (once, on the world join, with its links) and runs the check again against canned answers: a newer
 * release of the own combination gives a message with the right links, another combination, the same
 * or an older version, a beta for a full release install, a draft and every error give none, and with
 * the option off nothing is asked at all.
 *
 * <p>Manual check against the real GitHub API: {@code -PrealUpdateCheck=<lower version>} (e.g.
 * {@code 0.2.10-beta.1}) lets the start-up check ask GitHub as if that version were installed, and
 * checks the message and its links for the newest real release of the own combination.
 */
final class UpdateCheckTests {
    /** {@code -PrealUpdateCheck}: the mock installed version for the real GitHub check, empty: canned answers only. */
    static final String REAL = System.getProperty("fastcraftbook.devtest.realUpdateCheck", "").trim();
    private static final String START_INSTALLED = "0.0.1-beta.1";
    private static final String START_NEWER = "0.0.2-beta.1";
    static final String CURSEFORGE = "https://www.curseforge.com/minecraft/mc-mods/fast-craft-book-devtest";

    private UpdateCheckTests() {
    }

    /** Loader glue, at mod construction (before the first client tick): no network in the test client. */
    static void early() {
        if (DevTest.SCENARIO == null) {
            return;
        }
        if (!REAL.isEmpty()) {
            UpdateNotifier.debugReset(null, REAL, null); // GitHub, as if REAL were installed
        } else {
            // built when asked (check thread): the loaders may construct this mod before Fast Craft Book installs its Platform
            UpdateNotifier.debugReset(url -> canned(release(START_NEWER, combination(), true, false, true)).fetch(url),
                    START_INSTALLED, CURSEFORGE);
        }
    }

    static String combination() {
        try {
            return UpdateNotifier.combination(BuildInfo.load());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String installedVersion() {
        try {
            return BuildInfo.load().version();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static String tag(String version, String combination) {
        return "v" + version + "+" + combination;
    }

    /** The tag as GitHub writes it in its links: the "+" percent-encoded ({@code v0.2.11-beta.1%2Bneoforge-1.21.1}). */
    static String tagInUrl(String version, String combination) {
        return tag(version, combination).replace("+", "%2B");
    }

    static String page(String version, String combination) {
        return "https://github.com/0verEngineer/fast-craft-book/releases/tag/" + tagInUrl(version, combination);
    }

    static String jar(String version, String combination) {
        return "https://github.com/0verEngineer/fast-craft-book/releases/download/" + tagInUrl(version, combination) + "/"
                + UpdateCheck.jarName(combination, version);
    }

    /** One entry of GitHub's release list, with the jar and its checksum ({@code withJar}) or only the checksum. */
    static String release(String version, String combination, boolean prerelease, boolean draft, boolean withJar) {
        String name = UpdateCheck.jarName(combination, version);
        String sha = "{\"name\":\"" + name + ".sha256\",\"browser_download_url\":\"" + jar(version, combination) + ".sha256\"}";
        String assets = withJar ? "{\"name\":\"" + name + "\",\"browser_download_url\":\"" + jar(version, combination) + "\"}," + sha : sha;
        return "{\"tag_name\":\"" + tag(version, combination) + "\",\"html_url\":\"" + page(version, combination)
                + "\",\"prerelease\":" + prerelease + ",\"draft\":" + draft + ",\"assets\":[" + assets + "]}";
    }

    static UpdateCheck.Source canned(String... releases) {
        String body = "[" + String.join(",", releases) + "]";
        return url -> new UpdateCheck.Response(200, body);
    }

    static void add(Scenario s) {
        String own = combination();
        s.step("update: start-up check", 20 * 30, mc -> UpdateNotifier.debugSettled());
        s.run("update: start-up message", mc -> {
            UpdateCheck.Outcome o = UpdateNotifier.debugOutcome();
            Component m = UpdateNotifier.debugLastMessage();
            s.log("update check at start: " + (o == null ? "-" : o.kind() + " " + o.detail()));
            s.log("update message: " + (m == null ? "-" : m.getString() + " " + UpdateNotifier.linkUrls(m)));
            s.check(UpdateNotifier.debugChecks() == 1 && UpdateNotifier.debugMessages() == 1,
                    "one check and one chat message at the first world join (" + UpdateNotifier.debugChecks() + ", "
                            + UpdateNotifier.debugMessages() + ")");
            if (!REAL.isEmpty()) {
                // manual check against GitHub: the newest real release of the own combination, its jar and page
                String v = o != null && o.update() != null ? o.update().version() : "?";
                s.check(o != null && o.kind() == UpdateCheck.Kind.FOUND, "GitHub has a release above " + REAL + " for " + own + ": " + v);
                s.check(m != null && UpdateNotifier.linkUrls(m).equals(List.of(jar(v, own), page(v, own))),
                        "the message links the real jar " + jar(v, own) + " and the release page");
            } else {
                s.check(m != null && m.getString().contains(START_NEWER) && m.getString().contains(START_INSTALLED),
                        "the message names the new and the installed version");
                s.check(m != null && UpdateNotifier.linkUrls(m).equals(List.of(CURSEFORGE, jar(START_NEWER, own), page(START_NEWER, own))),
                        "the message links CurseForge, the jar and the release page");
            }
            if (m != null) {
                // once more, so the screenshot shows it (the first one may have faded while the index was built)
                mc.gui.hud.getChat().clearMessages(false);
                mc.gui.hud.getChat().addClientSystemMessage(m);
            }
        });
        s.sleep(3);
        s.run("update: screenshot", mc -> s.screenshot(mc, "update-message"));

        String installed = installedVersion();
        String newer = "99.0.0"; // a full release: offered to every install, betas and full releases
        expect(s, "a newer release of the own combination, no CurseForge page", canned(release(newer, own, false, false, true)),
                installed, "", List.of(jar(newer, own), page(newer, own)));
        expect(s, "a release without its jar: no direct link", canned(release(newer, own, false, false, false)),
                installed, CURSEFORGE, List.of(CURSEFORGE, page(newer, own)));
        String other = (own.startsWith("fabric-") ? "neoforge-" : "fabric-") + own.substring(own.indexOf('-') + 1);
        expect(s, "a newer release only for another loader", canned(release(newer, other, false, false, true),
                release(newer, own.substring(0, own.indexOf('-') + 1) + "0.0.1", false, false, true)), installed, null, null);
        expect(s, "the same version", canned(release(installed, own, true, false, true)), installed, null, null);
        expect(s, "an older version", canned(release("0.0.1-beta.1", own, true, false, true), release("0.0.1", own, false, false, true)),
                installed, null, null);
        expect(s, "a newer beta for a full release install", canned(release("99.0.0-beta.1", own, true, false, true)),
                "98.0.0", null, null);
        expect(s, "a newer draft", canned(release("99.0.0", own, false, true, true)), installed, null, null);
        expect(s, "rate limit (HTTP 403)", url -> new UpdateCheck.Response(403, "{\"message\":\"API rate limit exceeded\"}"),
                installed, null, null);
        expect(s, "HTTP 429", url -> new UpdateCheck.Response(429, ""), installed, null, null);
        expect(s, "no network", url -> {
            throw new IOException("devtest: no network");
        }, installed, null, null);
        expect(s, "a broken answer", url -> new UpdateCheck.Response(200, "[{\"tag_name\": "), installed, null, null);

        // option off: no request at all, no message
        AtomicInteger asked = new AtomicInteger();
        int[] before = new int[2];
        s.run("update: option off", mc -> {
            before[0] = UpdateNotifier.debugChecks();
            before[1] = UpdateNotifier.debugMessages();
            FastCraftBookConfig.set(FastCraftBookConfig.CHECK_FOR_UPDATES, false);
            UpdateNotifier.debugReset(url -> {
                asked.incrementAndGet();
                return new UpdateCheck.Response(200, "[" + release(newer, own, false, false, true) + "]");
            }, installed, null);
        });
        s.sleep(40);
        s.run("update: option off checked", mc -> {
            s.check(asked.get() == 0 && UpdateNotifier.debugChecks() == before[0] && UpdateNotifier.debugMessages() == before[1],
                    "with checkForUpdates off nothing is asked and nothing is shown (" + asked.get() + " requests)");
            UpdateNotifier.debugReset(canned(), installed, null); // the next start-up check finds nothing
            FastCraftBookConfig.set(FastCraftBookConfig.CHECK_FOR_UPDATES, true);
        });
        s.step("update: option on again", 20 * 10, mc -> UpdateNotifier.debugSettled());
        s.run("update: clear chat", mc -> mc.gui.hud.getChat().clearMessages(false));
    }

    /**
     * Runs the check once more against {@code source}; {@code links} null: no message expected, else the
     * message's click URLs in order.
     */
    private static void expect(Scenario s, String what, UpdateCheck.Source source, String installed,
                               @Nullable String curseforge, @Nullable List<String> links) {
        int[] before = new int[1];
        s.run("update: " + what, mc -> {
            before[0] = UpdateNotifier.debugMessages();
            UpdateNotifier.debugReset(source, installed, curseforge == null ? "" : curseforge);
        });
        s.step("update: " + what + " (answer)", 20 * 10, mc -> UpdateNotifier.debugSettled());
        s.run("update: " + what + " (check)", mc -> {
            UpdateCheck.Outcome o = UpdateNotifier.debugOutcome();
            int shown = UpdateNotifier.debugMessages() - before[0];
            Component m = UpdateNotifier.debugLastMessage();
            List<String> urls = shown == 1 && m != null ? UpdateNotifier.linkUrls(m) : new ArrayList<>();
            if (links == null) {
                s.check(shown == 0, "update: no message for " + what + " (" + (o == null ? "-" : o.kind() + " " + o.detail()) + ")");
            } else {
                s.check(shown == 1 && urls.equals(links), "update: message for " + what + " with links " + urls);
            }
            if (Diagnostics.debug()) {
                Diagnostics.debug("devtest update case '{}': {}", what, o == null ? "-" : o.detail());
            }
        });
    }
}
