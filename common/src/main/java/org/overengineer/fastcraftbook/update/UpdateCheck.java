package org.overengineer.fastcraftbook.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The update check without Minecraft: asks GitHub's release list, keeps the releases of the own
 * combination (tag {@code v<version>+<loader>-<mc>}, e.g. {@code v0.2.12-beta.1+neoforge-1.21.1}, up to 0.2.22-beta.1; M36: the
 * shared release {@code v<version>} of every combination when it has the own jar {@code fast-craft-book-<loader>-<mc>-<version>.jar}) and
 * returns the highest version above the installed one (by version, not by GitHub's order, which is by
 * creation date). Beta rule: an installed pre-release is offered newer pre-releases and full releases,
 * an installed full release only newer full releases. Drafts, malformed tags and other combinations are
 * ignored. Every failure (network, HTTP status, rate limit, bad JSON) is an {@link Outcome} with a
 * reason, never an exception. Headless tests: {@code UpdateCheckTest}.
 */
public final class UpdateCheck {
    /** Newest first by creation date, enough for several versions of all 12 combinations. */
    public static final String GITHUB_RELEASES = "https://api.github.com/repos/0verEngineer/fast-craft-book/releases?per_page=100";
    /** GitHub pages followed at most (100 releases each, about 8 versions of 12 combinations per page). */
    public static final int MAX_PAGES = 3;
    /** Release pages and downloads become chat links, so they must point into this repository. */
    public static final String TRUSTED_PREFIX = "https://github.com/0verEngineer/fast-craft-book/";
    /** Pages of GitHub's API that {@code Link: rel="next"} may lead to. */
    private static final String API_PREFIX = "https://api.github.com/";
    /** The answer of one page is read up to this size (100 releases are about a megabyte at most). */
    static final int MAX_BODY_BYTES = 8 * 1024 * 1024;
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final Pattern NEXT = Pattern.compile("<([^>]+)>\\s*;\\s*rel=\"next\"");

    private UpdateCheck() {
    }

    /** One release as GitHub lists it: tag, release page, flags and its files. */
    public record Release(String tag, String url, boolean prerelease, boolean draft, List<Asset> assets) {
        public Release(String tag, String url, boolean prerelease, boolean draft) {
            this(tag, url, prerelease, draft, List.of());
        }
    }

    /** A file of a release: name and direct download link ({@code browser_download_url}). */
    public record Asset(String name, String url) {
    }

    /**
     * A newer release of the own combination: its release page and the direct download of its jar
     * ({@code fast-craft-book-<loader>-<mc>-<version>.jar}), null if the release has no such file.
     */
    public record Update(String version, String tag, String pageUrl, @Nullable String jarUrl) {
    }

    /** What a check found: {@code update} is set for {@link Kind#FOUND} only. */
    public record Outcome(Kind kind, @Nullable Update update, String detail) {
        public static Outcome failed(String detail) {
            return new Outcome(Kind.FAILED, null, detail);
        }
    }

    public enum Kind {
        FOUND, NONE, FAILED
    }

    /**
     * An HTTP answer; {@code status} 200 is the only one that is read. {@code next}: the next page
     * (GitHub's {@code Link} header), or null.
     */
    public record Response(int status, String body, @Nullable String next) {
        public Response(int status, String body) {
            this(status, body, null);
        }
    }

    /** Where the release list comes from: GitHub, or a canned answer in the in-game test. */
    @FunctionalInterface
    public interface Source {
        Response fetch(String url) throws IOException, InterruptedException;
    }

    /**
     * GitHub's API: one GET per page with short timeouts and a generic User-Agent (GitHub requires one;
     * no personal data, only the mod and its version). Blocks; call it off the render thread.
     */
    public static Source github(String installedVersion) {
        HttpClient client = HttpClient.newBuilder() // one per check, shared by its pages
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        return url -> {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("User-Agent", "FastCraftBook-UpdateCheck/" + installedVersion)
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .GET()
                    .build();
            HttpResponse<InputStream> r = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = r.body()) {
                byte[] body = in.readNBytes(MAX_BODY_BYTES + 1);
                if (body.length > MAX_BODY_BYTES) {
                    throw new IOException("answer larger than " + MAX_BODY_BYTES + " bytes");
                }
                return new Response(r.statusCode(), new String(body, StandardCharsets.UTF_8),
                        nextPage(r.headers().firstValue("Link").orElse(null)));
            }
        };
    }

    /** True for a link into this repository on github.com (GitHub encodes the {@code +} of a tag as {@code %2B}). */
    public static boolean trusted(@Nullable String url) {
        return url != null && url.startsWith(TRUSTED_PREFIX);
    }

    /** The {@code rel="next"} link of GitHub's {@code Link} header (a page of api.github.com only), or null. */
    public static @Nullable String nextPage(@Nullable String linkHeader) {
        if (linkHeader == null) {
            return null;
        }
        Matcher m = NEXT.matcher(linkHeader);
        return m.find() && m.group(1).startsWith(API_PREFIX) ? m.group(1) : null;
    }

    /**
     * Runs the whole check: fetch (up to {@link #MAX_PAGES} pages, starting at {@code url}), parse,
     * filter. {@code combination} is {@code <loader>-<mc>}, as in the tags. Never throws.
     */
    public static Outcome run(Source source, String url, String installedVersion, String combination) {
        SemVer installed = SemVer.parse(installedVersion);
        if (installed == null) {
            return Outcome.failed("installed version '" + installedVersion + "' is not a version");
        }
        List<Release> releases = new ArrayList<>();
        String next = url;
        for (int page = 0; page < MAX_PAGES && next != null; page++) {
            Response response;
            try {
                response = source.fetch(next);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Outcome.failed("interrupted");
            } catch (IOException | RuntimeException e) {
                return Outcome.failed("request failed: " + e);
            }
            if (response.status() == 403 || response.status() == 429) {
                return Outcome.failed("HTTP " + response.status() + " (rate limit or access denied)");
            }
            if (response.status() != 200) {
                return Outcome.failed("HTTP " + response.status());
            }
            try {
                releases.addAll(parse(response.body()));
            } catch (RuntimeException e) {
                return Outcome.failed("bad response: " + e);
            }
            next = response.next();
        }
        Update u = newest(releases, installed, combination);
        if (u == null) {
            return new Outcome(Kind.NONE, null, "no newer release for " + combination + " (installed " + installed
                    + ", " + releases.size() + " releases read)");
        }
        return new Outcome(Kind.FOUND, u, u.version() + " for " + combination + " (installed " + installed + ", "
                + releases.size() + " releases read): " + u.pageUrl()
                + (u.jarUrl() == null ? ", no jar file" : ", jar " + u.jarUrl()));
    }

    /**
     * The releases of GitHub's JSON array; entries without a tag or page link are left out.
     *
     * @throws RuntimeException if the text is not a JSON array (Gson's exceptions)
     */
    public static List<Release> parse(String json) {
        JsonElement root = JsonParser.parseString(json);
        if (root == null || !root.isJsonArray()) {
            throw new IllegalStateException("not a JSON array");
        }
        JsonArray array = root.getAsJsonArray();
        List<Release> out = new ArrayList<>(array.size());
        for (JsonElement e : array) {
            if (!e.isJsonObject()) {
                continue;
            }
            JsonObject o = e.getAsJsonObject();
            String tag = string(o, "tag_name");
            String url = string(o, "html_url");
            if (tag == null || url == null) {
                continue;
            }
            List<Asset> assets = new ArrayList<>();
            JsonElement files = o.get("assets");
            if (files != null && files.isJsonArray()) {
                for (JsonElement f : files.getAsJsonArray()) {
                    if (f.isJsonObject()) {
                        String name = string(f.getAsJsonObject(), "name");
                        String link = string(f.getAsJsonObject(), "browser_download_url");
                        if (name != null && link != null) {
                            assets.add(new Asset(name, link));
                        }
                    }
                }
            }
            out.add(new Release(tag, url, bool(o, "prerelease"), bool(o, "draft"), List.copyOf(assets)));
        }
        return out;
    }

    /**
     * The highest version of {@code combination} above {@code installed} that the beta rule allows, or
     * null. The order of {@code releases} does not matter.
     */
    public static @Nullable Update newest(List<Release> releases, SemVer installed, String combination) {
        SemVer best = null;
        Release bestRelease = null;
        for (Release r : releases) {
            if (r.draft() || !trusted(r.url())) {
                continue;
            }
            SemVer v = versionOf(r.tag(), combination);
            if (v == null) {
                // M36: one release per version (tag v<version>) with the jars of every combination; it counts for the
                // combinations whose jar it already has (the release runs attach them one by one)
                v = sharedVersionOf(r.tag());
                if (v == null || jarUrl(r, combination, v.toString()) == null) {
                    continue;
                }
            }
            if (v.compareTo(installed) <= 0) {
                continue;
            }
            boolean beta = v.isPreRelease() || r.prerelease();
            if (beta && !installed.isPreRelease()) {
                continue; // a full release install is offered full releases only
            }
            if (best == null || v.compareTo(best) > 0) {
                best = v;
                bestRelease = r;
            }
        }
        return best == null ? null : new Update(best.toString(), bestRelease.tag(), bestRelease.url(),
                jarUrl(bestRelease, combination, best.toString()));
    }

    /** The file name of a version's jar, as the release workflow names it. */
    public static String jarName(String combination, String version) {
        return "fast-craft-book-" + combination + "-" + version + ".jar";
    }

    /** The direct download of the release's jar of this combination and version, or null (never another jar). */
    static @Nullable String jarUrl(Release r, String combination, String version) {
        String name = jarName(combination, version);
        for (Asset a : r.assets()) {
            if (a.name().equals(name) && trusted(a.url())) {
                return a.url();
            }
        }
        return null;
    }

    /**
     * The version of a tag {@code v<version>+<combination>}, or null for another combination or a
     * malformed tag. The combination must match exactly ({@code +neoforge-1.21.1} is not
     * {@code +neoforge-1.21.11}).
     */
    public static @Nullable SemVer versionOf(String tag, String combination) {
        String suffix = "+" + combination.toLowerCase(Locale.ROOT);
        String t = tag.trim();
        if (!t.startsWith("v") || !t.toLowerCase(Locale.ROOT).endsWith(suffix) || t.length() <= suffix.length() + 1) {
            return null;
        }
        String version = t.substring(1, t.length() - suffix.length());
        if (version.contains("+")) {
            return null;
        }
        return SemVer.parse(version);
    }

    /**
     * M36: the version of the shared release tag {@code v<version>} (one GitHub release per version, every combination's jar
     * attached), or null for a tag with a combination or a malformed tag.
     */
    public static @Nullable SemVer sharedVersionOf(String tag) {
        String t = tag.trim();
        if (!t.startsWith("v") || t.length() < 2 || t.contains("+")) {
            return null;
        }
        return SemVer.parse(t.substring(1));
    }

    private static @Nullable String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    private static boolean bool(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }
}
