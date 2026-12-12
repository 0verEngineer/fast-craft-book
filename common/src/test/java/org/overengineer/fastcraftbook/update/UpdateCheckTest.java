package org.overengineer.fastcraftbook.update;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Version order, tag filter, beta rule, jar link, paging and failures of the update check, without network. */
class UpdateCheckTest {
    private static final String NEO = "neoforge-1.21.1";

    private static SemVer v(String s) {
        SemVer v = SemVer.parse(s);
        assertNotNull(v, s);
        return v;
    }

    private static void assertNewer(String higher, String lower) {
        assertTrue(v(higher).compareTo(v(lower)) > 0, higher + " > " + lower);
        assertTrue(v(lower).compareTo(v(higher)) < 0, lower + " < " + higher);
    }

    @Test
    void semverOrder() {
        assertNewer("0.2.12-beta.1", "0.2.11-beta.1");
        assertNewer("0.2.10", "0.2.9");
        assertNewer("0.3.0", "0.3.0-beta.2");
        assertNewer("0.2.11-beta.2", "0.2.11-beta.1");
        assertNewer("0.2.11-beta.10", "0.2.11-beta.9"); // numerically, not as text
        assertNewer("0.2.11-beta.1", "0.2.11-alpha.3");
        assertNewer("0.2.11-rc.1", "0.2.11-beta.5");
        assertNewer("0.2.11-beta.1.1", "0.2.11-beta.1");
        assertNewer("0.2.11-beta", "0.2.11-1"); // numeric identifiers sort below text
        assertNewer("1.0.0", "0.99.99");
        assertNewer("0.2.12-beta.1", "0.2.11");
        assertEquals(0, v("0.2.11-beta.1").compareTo(v("0.2.11-beta.1+build.5")));
        assertEquals(0, v("1.2").compareTo(v("1.2.0")));
        assertTrue(v("0.2.11-beta.1").isPreRelease());
        assertFalse(v("0.2.11").isPreRelease());
    }

    @Test
    void malformedVersionsAreNull() {
        for (String s : new String[]{"", "v0.2.11", "0.2.x", "0.2.11-", "0.2.11-beta..1", "${mod_version}", "1.2.3.4.5", "beta"}) {
            assertNull(SemVer.parse(s), s);
        }
        assertNull(SemVer.parse(null));
    }

    @Test
    void tagsOfOtherCombinationsAndMalformedTagsAreIgnored() {
        assertEquals(v("0.2.11-beta.1"), UpdateCheck.versionOf("v0.2.11-beta.1+neoforge-1.21.1", NEO));
        assertNull(UpdateCheck.versionOf("v0.2.11-beta.1+fabric-1.21.1", NEO));
        assertNull(UpdateCheck.versionOf("v0.2.11-beta.1+neoforge-1.21.11", NEO)); // not a prefix match
        assertNull(UpdateCheck.versionOf("v0.2.11-beta.1+forge-1.20.1", NEO));
        assertNull(UpdateCheck.versionOf("0.2.11-beta.1+neoforge-1.21.1", NEO)); // no "v"
        assertNull(UpdateCheck.versionOf("v+neoforge-1.21.1", NEO));
        assertNull(UpdateCheck.versionOf("vbanana+neoforge-1.21.1", NEO));
        assertNull(UpdateCheck.versionOf("v0.2.11+x+neoforge-1.21.1", NEO));
        assertNull(UpdateCheck.versionOf("v0.2.11-beta.1", NEO));
        assertEquals(v("0.2.11"), UpdateCheck.versionOf("v0.2.11+forge-1.20.1", "forge-1.20.1"));
    }

    private static UpdateCheck.Release rel(String version, String combination, boolean prerelease) {
        String tag = "v" + version + "+" + combination;
        String name = UpdateCheck.jarName(combination, version);
        return new UpdateCheck.Release(tag, "https://github.com/0verEngineer/fast-craft-book/releases/tag/" + tag, prerelease, false, List.of(
                new UpdateCheck.Asset(name, "https://github.com/0verEngineer/fast-craft-book/releases/download/" + tag + "/" + name),
                new UpdateCheck.Asset(name + ".sha256", "https://github.com/0verEngineer/fast-craft-book/releases/download/" + tag + "/" + name + ".sha256")));
    }

    private static String newest(List<UpdateCheck.Release> releases, String installed) {
        UpdateCheck.Update u = UpdateCheck.newest(releases, v(installed), NEO);
        return u == null ? null : u.version();
    }

    @Test
    void betaRule() {
        List<UpdateCheck.Release> r = List.of(rel("0.2.12-beta.1", NEO, true), rel("0.2.11", NEO, false));
        assertEquals("0.2.12-beta.1", newest(r, "0.2.11-beta.1"), "a beta install gets newer betas");
        assertEquals("0.2.11", newest(List.of(rel("0.2.11", NEO, false)), "0.2.11-beta.1"), "and full releases");
        assertNull(newest(r, "0.2.11"), "a full release install gets no betas");
        assertEquals("0.2.13", newest(List.of(rel("0.2.12-beta.1", NEO, true), rel("0.2.13", NEO, false)), "0.2.11"));
        // a release GitHub marks as pre-release counts as a beta even without a suffix
        assertNull(newest(List.of(rel("0.2.12", NEO, true)), "0.2.11"));
        assertEquals("0.2.12", newest(List.of(rel("0.2.12", NEO, true)), "0.2.11-beta.1"));
    }

    @Test
    void newerBetaWinsOverOlderFullReleaseForABetaInstall() {
        List<UpdateCheck.Release> r = List.of(rel("0.2.12", NEO, false), rel("0.2.13-beta.1", NEO, true));
        assertEquals("0.2.13-beta.1", newest(r, "0.2.12-beta.3"));
        assertEquals("0.2.12", newest(r, "0.2.11"), "a full release install skips the beta");
    }

    @Test
    void sameOrOlderVersionIsNoUpdate() {
        List<UpdateCheck.Release> r = List.of(rel("0.2.11-beta.1", NEO, true), rel("0.2.10-beta.1", NEO, true));
        assertNull(newest(r, "0.2.11-beta.1"));
        assertNull(newest(r, "0.2.12-beta.1"));
    }

    @Test
    void highestVersionWinsWhateverTheOrder() {
        List<UpdateCheck.Release> r = new ArrayList<>(List.of(rel("0.2.12-beta.1", NEO, true), rel("0.2.14-beta.1", NEO, true),
                rel("0.2.13-beta.1", NEO, true), rel("0.2.10-beta.1", NEO, true)));
        for (int i = 0; i < r.size(); i++) {
            java.util.Collections.rotate(r, 1);
            assertEquals("0.2.14-beta.1", newest(r, "0.2.11-beta.1"), "order " + r);
        }
    }

    @Test
    void onlyTheOwnCombinationCounts() {
        List<UpdateCheck.Release> r = List.of(rel("0.2.13-beta.1", "fabric-1.21.1", true), rel("0.2.13-beta.1", "neoforge-1.21.11", true),
                rel("0.2.12-beta.1", NEO, true));
        assertEquals("0.2.12-beta.1", newest(r, "0.2.11-beta.1"));
        assertNull(newest(List.of(rel("0.2.13-beta.1", "fabric-1.21.1", true)), "0.2.11-beta.1"),
                "a newer version only for another loader is no update");
    }

    @Test
    void draftsAndMalformedTagsAreIgnored() {
        UpdateCheck.Release draft = new UpdateCheck.Release("v0.3.0+" + NEO, "https://github.com/0verEngineer/fast-craft-book/releases/draft", false, true);
        UpdateCheck.Release bad = new UpdateCheck.Release("v0.3.0.banana+" + NEO, "https://github.com/0verEngineer/fast-craft-book/releases/bad", false, false);
        UpdateCheck.Release http = new UpdateCheck.Release("v0.3.0+" + NEO, "http://x/plain", false, false);
        assertEquals("0.2.12-beta.1", newest(List.of(draft, bad, http, rel("0.2.12-beta.1", NEO, true)), "0.2.11-beta.1"));
    }

    @Test
    void linksOutsideTheRepositoryAreNeverOffered() {
        String tag = "v0.2.12-beta.1+" + NEO;
        String jar = UpdateCheck.jarName(NEO, "0.2.12-beta.1");
        // a page on another host: the release is ignored, like a lookalike host or a path beside the repository
        for (String page : List.of("https://evil.example/0verEngineer/fast-craft-book/releases/tag/" + tag,
                "https://github.com.evil.example/0verEngineer/fast-craft-book/releases/tag/" + tag,
                "https://github.com/0verEngineer/other-repo/releases/tag/" + tag,
                "https://github.com/0verEngineer/fast-craft-book-evil/releases/tag/" + tag,
                "javascript:alert(1)")) {
            UpdateCheck.Release r = new UpdateCheck.Release(tag, page, true, false);
            assertNull(UpdateCheck.newest(List.of(r), v("0.2.11-beta.1"), NEO), page);
        }
        // the page is the repository's, the download is not: an update without a direct link
        UpdateCheck.Release foreignJar = new UpdateCheck.Release(tag, UpdateCheck.TRUSTED_PREFIX + "releases/tag/" + tag, true, false,
                List.of(new UpdateCheck.Asset(jar, "https://evil.example/" + jar)));
        UpdateCheck.Update u = UpdateCheck.newest(List.of(foreignJar), v("0.2.11-beta.1"), NEO);
        assertNotNull(u);
        assertNull(u.jarUrl());
        // GitHub's own encoding of the + is accepted
        UpdateCheck.Release encoded = new UpdateCheck.Release(tag, UpdateCheck.TRUSTED_PREFIX + "releases/tag/v0.2.12-beta.1%2B" + NEO, true, false,
                List.of(new UpdateCheck.Asset(jar, UpdateCheck.TRUSTED_PREFIX + "releases/download/v0.2.12-beta.1%2B" + NEO + "/" + jar)));
        UpdateCheck.Update e = UpdateCheck.newest(List.of(encoded), v("0.2.11-beta.1"), NEO);
        assertNotNull(e);
        assertTrue(e.jarUrl().contains("%2B"), e.jarUrl());
        // the next page must stay on GitHub's API
        assertNull(UpdateCheck.nextPage("<https://evil.example/releases?page=2>; rel=\"next\""));
    }

    @Test
    void jarLinkIsOnlyTheOwnJar() {
        UpdateCheck.Update u = UpdateCheck.newest(List.of(rel("0.2.12-beta.1", NEO, true)), v("0.2.11-beta.1"), NEO);
        assertNotNull(u);
        assertTrue(u.jarUrl().endsWith("/fast-craft-book-neoforge-1.21.1-0.2.12-beta.1.jar"), u.jarUrl());
        assertTrue(u.pageUrl().endsWith("/tag/v0.2.12-beta.1+neoforge-1.21.1"), u.pageUrl());
        // a release with only other jars (wrong loader or version) and the checksum: no direct link
        String tag = "v0.2.12-beta.1+" + NEO;
        UpdateCheck.Release wrong = new UpdateCheck.Release(tag, "https://github.com/0verEngineer/fast-craft-book/releases/" + tag, true, false, List.of(
                new UpdateCheck.Asset("fast-craft-book-fabric-1.21.1-0.2.12-beta.1.jar", "https://github.com/0verEngineer/fast-craft-book/releases/a.jar"),
                new UpdateCheck.Asset("fast-craft-book-neoforge-1.21.1-0.2.11-beta.1.jar", "https://github.com/0verEngineer/fast-craft-book/releases/b.jar"),
                new UpdateCheck.Asset("fast-craft-book-neoforge-1.21.1-0.2.12-beta.1.jar.sha256", "https://github.com/0verEngineer/fast-craft-book/releases/c")));
        UpdateCheck.Update w = UpdateCheck.newest(List.of(wrong), v("0.2.11-beta.1"), NEO);
        assertNotNull(w);
        assertNull(w.jarUrl());
    }

    private static String json(String version, String combination, boolean prerelease, boolean draft) {
        String tag = "v" + version + "+" + combination;
        String jar = UpdateCheck.jarName(combination, version);
        return "{\"tag_name\":\"" + tag + "\",\"html_url\":\"https://github.com/0verEngineer/fast-craft-book/releases/tag/" + tag
                + "\",\"prerelease\":" + prerelease + ",\"draft\":" + draft + ",\"body\":\"text\",\"assets\":[{\"name\":\"" + jar
                + "\",\"browser_download_url\":\"https://github.com/0verEngineer/fast-craft-book/releases/download/" + tag + "/" + jar + "\"}]}";
    }

    @Test
    void runParsesGitHubsJson() {
        String body = "[" + json("0.2.13-beta.1", NEO, true, true) + "," + json("0.2.12-beta.1", NEO, true, false) + ","
                + json("0.2.14-beta.1", "fabric-1.21.1", true, false) + ",{\"tag_name\":null},42]";
        UpdateCheck.Outcome o = UpdateCheck.run(url -> new UpdateCheck.Response(200, body), "https://api", "0.2.11-beta.1", NEO);
        assertEquals(UpdateCheck.Kind.FOUND, o.kind(), o.detail());
        assertEquals("0.2.12-beta.1", o.update().version());
        assertEquals("https://github.com/0verEngineer/fast-craft-book/releases/download/v0.2.12-beta.1+neoforge-1.21.1/fast-craft-book-neoforge-1.21.1-0.2.12-beta.1.jar",
                o.update().jarUrl());
        assertEquals(UpdateCheck.Kind.NONE, UpdateCheck.run(url -> new UpdateCheck.Response(200, body), "https://api", "0.2.12-beta.1", NEO).kind());
    }

    @Test
    void failuresAreOutcomesNotExceptions() {
        String installed = "0.2.11-beta.1";
        assertFails(url -> new UpdateCheck.Response(403, "{\"message\":\"API rate limit exceeded\"}"), installed, "403");
        assertFails(url -> new UpdateCheck.Response(429, ""), installed, "429");
        assertFails(url -> new UpdateCheck.Response(500, ""), installed, "500");
        assertFails(url -> new UpdateCheck.Response(200, "{\"not\":\"an array\"}"), installed, "bad response");
        assertFails(url -> new UpdateCheck.Response(200, "[{broken"), installed, "bad response");
        assertFails(url -> new UpdateCheck.Response(200, ""), installed, "bad response");
        assertFails(url -> {
            throw new IOException("no network");
        }, installed, "no network");
        assertFails(url -> {
            throw new IllegalStateException("boom");
        }, installed, "boom");
        assertFails(url -> new UpdateCheck.Response(200, "[]"), "${mod_version}", "not a version");
    }

    private static void assertFails(UpdateCheck.Source source, String installed, String reason) {
        UpdateCheck.Outcome o = UpdateCheck.run(source, "https://api", installed, NEO);
        assertEquals(UpdateCheck.Kind.FAILED, o.kind(), o.detail());
        assertNull(o.update());
        assertTrue(o.detail().contains(reason), o.detail());
    }

    @Test
    void followsPagesUpToTheCap() {
        List<String> asked = new ArrayList<>();
        UpdateCheck.Source pages = url -> {
            asked.add(url);
            int n = Integer.parseInt(url.substring(url.lastIndexOf('=') + 1));
            // the highest version is on page 2 (an older release created later, e.g. a re-run)
            String body = n == 2 ? "[" + json("0.2.15-beta.1", NEO, true, false) + "]" : "[" + json("0.2.12-beta.1", NEO, true, false) + "]";
            return new UpdateCheck.Response(200, body, "https://api/releases?page=" + (n + 1));
        };
        UpdateCheck.Outcome o = UpdateCheck.run(pages, "https://api/releases?page=1", "0.2.11-beta.1", NEO);
        assertEquals("0.2.15-beta.1", o.update().version());
        assertEquals(UpdateCheck.MAX_PAGES, asked.size(), "stops after " + UpdateCheck.MAX_PAGES + " pages: " + asked);
    }

    @Test
    void nextPageFromLinkHeader() {
        assertEquals("https://api.github.com/repositories/1/releases?per_page=100&page=2", UpdateCheck.nextPage(
                "<https://api.github.com/repositories/1/releases?per_page=100&page=2>; rel=\"next\", "
                        + "<https://api.github.com/repositories/1/releases?per_page=100&page=5>; rel=\"last\""));
        assertNull(UpdateCheck.nextPage("<https://api.github.com/x?page=1>; rel=\"prev\""));
        assertNull(UpdateCheck.nextPage(null));
        assertNull(UpdateCheck.nextPage("<http://plain/x>; rel=\"next\""));
    }

    @Test
    void buildInfo() throws IOException {
        BuildInfo b = BuildInfo.parse("{\"version\":\"0.2.12-beta.1\",\"minecraft\":\"1.21.1\",\"curseforge\":\"\"}");
        assertEquals("0.2.12-beta.1", b.version());
        assertEquals("1.21.1", b.minecraft());
        assertNull(b.curseforgeUrl(), "no CurseForge link while the property is empty");
        assertEquals("https://www.curseforge.com/minecraft/mc-mods/x",
                BuildInfo.parse("{\"curseforge\":\"https://www.curseforge.com/minecraft/mc-mods/x\"}").curseforgeUrl());
        // the source file has the placeholders Gradle fills in
        String src = Files.readString(Path.of("src/main/resources/assets/fastcraftbook/build.json"), StandardCharsets.UTF_8);
        assertTrue(src.contains("${mod_version}") && src.contains("${minecraft_version}") && src.contains("${curseforge_url}"), src);
    }

    @Test
    void updatePackageHasNoMinecraftImports() throws IOException {
        Pattern mc = Pattern.compile("^import (net\\.minecraft|com\\.mojang|net\\.neoforged|net\\.fabricmc|net\\.minecraftforge)", Pattern.MULTILINE);
        try (var files = Files.list(Path.of("src/main/java/org/overengineer/fastcraftbook/update"))) {
            for (Path f : files.toList()) {
                assertFalse(mc.matcher(Files.readString(f, StandardCharsets.UTF_8)).find(), f + " imports Minecraft or loader classes");
            }
        }
    }

    @Test
    void sharedReleaseOfEveryCombination() {
        // M36: one release v<version> with every combination's jar; it counts only once the own jar is attached
        String tag = "v0.2.23-beta.1";
        String page = "https://github.com/0verEngineer/fast-craft-book/releases/tag/" + tag;
        String base = "https://github.com/0verEngineer/fast-craft-book/releases/download/" + tag + "/";
        String fabric = "fabric-26.1.2";
        UpdateCheck.Release shared = new UpdateCheck.Release(tag, page, true, false, List.of(
                new UpdateCheck.Asset(UpdateCheck.jarName(NEO, "0.2.23-beta.1"), base + UpdateCheck.jarName(NEO, "0.2.23-beta.1")),
                new UpdateCheck.Asset(UpdateCheck.jarName(NEO, "0.2.23-beta.1") + ".sha256", base + UpdateCheck.jarName(NEO, "0.2.23-beta.1") + ".sha256"),
                new UpdateCheck.Asset(UpdateCheck.jarName("neoforge-1.21.11", "0.2.23-beta.1"), base + UpdateCheck.jarName("neoforge-1.21.11", "0.2.23-beta.1"))));
        UpdateCheck.Update u = UpdateCheck.newest(List.of(shared, rel("0.2.22-beta.1", NEO, true)), v("0.2.21-beta.1"), NEO);
        assertEquals("0.2.23-beta.1", u.version());
        assertEquals(page, u.pageUrl());
        assertEquals(base + UpdateCheck.jarName(NEO, "0.2.23-beta.1"), u.jarUrl());
        assertEquals("0.2.22-beta.1", newest(List.of(rel("0.2.22-beta.1", NEO, true)), "0.2.21-beta.1"),
                "the old per-combination releases still count");
        // no jar of the combination (not attached yet, or a gap): the release does not count for it
        assertNull(UpdateCheck.newest(List.of(shared), v("0.2.22-beta.1"), fabric));
        assertNull(UpdateCheck.newest(List.of(shared), v("0.2.23-beta.1"), NEO), "same version");
        // the beta rule as before (the suffix or GitHub's pre-release flag)
        assertNull(newest(List.of(shared), "0.2.22"));
        UpdateCheck.Release full = new UpdateCheck.Release("v0.3.0", page, false, false, List.of(
                new UpdateCheck.Asset(UpdateCheck.jarName(NEO, "0.3.0"), base + UpdateCheck.jarName(NEO, "0.3.0"))));
        assertEquals("0.3.0", newest(List.of(full), "0.2.22"));
        assertEquals(v("0.2.23-beta.1"), UpdateCheck.sharedVersionOf("v0.2.23-beta.1"));
        assertNull(UpdateCheck.sharedVersionOf("v0.2.23-beta.1+neoforge-1.21.1"));
        assertNull(UpdateCheck.sharedVersionOf("0.2.23"));
        assertNull(UpdateCheck.sharedVersionOf("v"));
        assertNull(UpdateCheck.sharedVersionOf("vbanana"));
    }
}
