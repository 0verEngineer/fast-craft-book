package org.overengineer.fastcraftbook;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The dev runtime of the in-game test is reproducible from the repository: every group a test flag
 * ({@code -Pviewer}, {@code -Pstorage}) can switch on is in {@code gradle/dev-mods.json} for every loader of the branch
 * (or listed there as a gap with a reason), every entry has an official coordinate and its hashes, and the loader
 * builds add no runtime mod past the manifest.
 */
class DevModsManifestTest {
    private static final Path ROOT = Path.of("..");
    private static final List<String> LOADERS = List.of("neoforge", "forge", "fabric");
    private static final Pattern COORDINATE = Pattern.compile("[\\w.\\-]+:[\\w.\\-${}]+:[\\w.\\-+${}]+");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{(\\w+)}");

    private static JsonObject manifest() throws IOException {
        return JsonParser.parseString(Files.readString(ROOT.resolve("gradle/dev-mods.json"), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static List<String> loaders() {
        List<String> out = new ArrayList<>();
        for (String l : LOADERS) {
            if (Files.isRegularFile(ROOT.resolve(l).resolve("build.gradle"))) {
                out.add(l);
            }
        }
        return out;
    }

    /** The group names of gradle/dev-mods.gradle ({@code def devModsGroups = [...]}). */
    private static List<String> groups() throws IOException {
        String script = Files.readString(ROOT.resolve("gradle/dev-mods.gradle"), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("def devModsGroups = \\[([^\\]]*)]").matcher(script);
        assertTrue(m.find(), "devModsGroups in gradle/dev-mods.gradle");
        List<String> out = new ArrayList<>();
        Matcher q = Pattern.compile("'([^']+)'").matcher(m.group(1));
        while (q.find()) {
            out.add(q.group(1));
        }
        return out;
    }

    private static Properties gradleProperties() throws IOException {
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(ROOT.resolve("gradle.properties"), StandardCharsets.UTF_8)) {
            p.load(in);
        }
        return p;
    }

    private static String expand(String s, Properties props) {
        Matcher m = PLACEHOLDER.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String v = props.getProperty(m.group(1));
            assertNotNull(v, s + ": gradle.properties has no " + m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(v));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    @Test
    void everyGroupOfEveryLoaderIsListedOrAGap() throws IOException {
        JsonObject manifest = manifest();
        List<String> groups = groups();
        assertTrue(groups.containsAll(List.of("base", "jei", "emi", "rei", "storage", "storage-jei", "storage-emi", "storage-rei")),
                "groups of dev-mods.gradle: " + groups);
        List<String> loaders = loaders();
        assertFalse(loaders.isEmpty());
        for (String loader : loaders) {
            assertTrue(manifest.has(loader), "gradle/dev-mods.json has a section " + loader);
            JsonObject spec = manifest.getAsJsonObject(loader);
            JsonObject listed = spec.has("groups") ? spec.getAsJsonObject("groups") : new JsonObject();
            JsonObject gaps = spec.has("gaps") ? spec.getAsJsonObject("gaps") : new JsonObject();
            for (String g : groups) {
                assertTrue(listed.has(g) ^ gaps.has(g), loader + "/" + g + " must be either in groups or in gaps");
                if (gaps.has(g)) {
                    assertFalse(gaps.get(g).getAsString().isBlank(), loader + "/" + g + ": a gap needs a reason");
                }
            }
            for (String g : listed.keySet()) {
                assertTrue(groups.contains(g), loader + ": unknown group " + g);
            }
            for (String g : gaps.keySet()) {
                assertTrue(groups.contains(g), loader + ": unknown gap " + g);
            }
        }
    }

    /**
     * A mod the branch's code does not support on this Minecraft version although other branches do
     * (its group is there for the other mods) is listed under {@code modGaps} with the reason.
     */
    @Test
    void everyModGapHasAReason() throws IOException {
        JsonObject manifest = manifest();
        for (String loader : loaders()) {
            JsonObject spec = manifest.getAsJsonObject(loader);
            if (!spec.has("modGaps")) {
                continue;
            }
            for (Map.Entry<String, JsonElement> gap : spec.getAsJsonObject("modGaps").entrySet()) {
                assertFalse(gap.getValue().getAsString().isBlank(), loader + "/modGaps/" + gap.getKey() + ": a gap needs a reason");
            }
        }
    }

    /**
     * The storage mods the book has adapters for. A loader's {@code storage} group either has each of them or lists it under
     * {@code modGaps} with the reason; a gap for a mod the group does load is stale.
     */
    @Test
    void everyKnownStorageModIsLoadedOrAModGap() throws IOException {
        Map<String, String> known = new java.util.LinkedHashMap<>();
        known.put("ae2", "appliedenergistics2");
        known.put("refinedstorage", "refinedstorage-");
        known.put("mekanism", "mekanism");
        known.put("sophisticated", "sophisticatedstorage");
        known.put("travelersbackpack", "travelersbackpack");
        JsonObject manifest = manifest();
        for (String loader : loaders()) {
            JsonObject spec = manifest.getAsJsonObject(loader);
            JsonObject gaps = spec.has("gaps") ? spec.getAsJsonObject("gaps") : new JsonObject();
            JsonObject modGaps = spec.has("modGaps") ? spec.getAsJsonObject("modGaps") : new JsonObject();
            for (String g : modGaps.keySet()) {
                assertTrue(known.containsKey(g), loader + "/modGaps/" + g + ": not a storage mod of this test (" + known.keySet() + ")");
            }
            if (gaps.has("storage")) {
                continue; // the whole group is a gap
            }
            List<String> files = new ArrayList<>();
            for (JsonElement e : spec.getAsJsonObject("groups").getAsJsonArray("storage")) {
                files.add(e.getAsJsonObject().get("file").getAsString().toLowerCase(java.util.Locale.ROOT));
            }
            for (Map.Entry<String, String> mod : known.entrySet()) {
                boolean loaded = files.stream().anyMatch(f -> f.contains(mod.getValue()));
                assertTrue(loaded ^ modGaps.has(mod.getKey()), loader + ": " + mod.getKey()
                        + (loaded ? " is loaded, its modGaps entry is stale" : " is neither in the storage group nor a modGaps entry with a reason"));
            }
        }
    }

    @Test
    void everyEntryHasAnOfficialCoordinateAndItsHashes() throws IOException {
        JsonObject manifest = manifest();
        Properties props = gradleProperties();
        Map<String, String> byCoordinate = new HashMap<>();
        int entries = 0;
        for (String loader : loaders()) {
            // per loader (one runtime): the NeoForge and Fabric files of a mod can share a name (REI, Cloth Config on 26.x)
            Map<String, String> byFile = new HashMap<>();
            JsonObject listed = manifest.getAsJsonObject(loader).getAsJsonObject("groups");
            for (Map.Entry<String, JsonElement> group : listed.entrySet()) {
                JsonArray list = group.getValue().getAsJsonArray();
                Set<String> inGroup = new LinkedHashSet<>();
                for (JsonElement el : list) {
                    JsonObject e = el.getAsJsonObject();
                    String where = loader + "/" + group.getKey() + " " + e;
                    String maven = e.get("maven").getAsString();
                    assertTrue(COORDINATE.matcher(maven).matches(), where + ": maven must be group:artifact:version");
                    String coordinate = expand(maven, props);
                    assertTrue(inGroup.add(coordinate), where + ": twice in the group");
                    String file = e.has("file") ? e.get("file").getAsString() : "";
                    assertFalse(file.isBlank(), where + ": file");
                    assertTrue(file.endsWith(".jar"), where + ": file is a jar");
                    assertTrue(e.has("size") && e.get("size").getAsLong() > 0, where + ": size");
                    String sha1 = e.has("sha1") ? e.get("sha1").getAsString() : "";
                    String sha256 = e.has("sha256") ? e.get("sha256").getAsString() : "";
                    assertTrue(sha1.matches("[0-9a-f]{40}"), where + ": sha1");
                    assertTrue(sha256.matches("[0-9a-f]{64}"), where + ": sha256");
                    // in one runtime one file name, one content; everywhere one coordinate, one content
                    String before = byFile.putIfAbsent(file, sha256);
                    assertTrue(before == null || before.equals(sha256), where + ": another entry has the file name " + file + " with other content");
                    before = byCoordinate.putIfAbsent(coordinate, sha256);
                    assertTrue(before == null || before.equals(sha256), where + ": another entry has " + coordinate + " with other content");
                    entries++;
                }
            }
        }
        assertTrue(entries > 0, "the manifest lists the dev runtime mods");
    }

    @Test
    void theLoaderBuildsAddNoRuntimeModPastTheManifest() throws IOException {
        Pattern declared = Pattern.compile("(?m)^\\s*(mod)?[lL]ocalRuntime\\b|fileTree\\(|devmods/");
        for (String loader : loaders()) {
            String build = Files.readString(ROOT.resolve(loader).resolve("build.gradle"), StandardCharsets.UTF_8);
            assertTrue(build.contains("rootProject.ext.devMods(project, '"), loader + "/build.gradle takes its dev mods from the manifest");
            Matcher m = declared.matcher(build);
            assertFalse(m.find(), loader + "/build.gradle declares a runtime mod past gradle/dev-mods.json: " + (m.find(0) ? m.group() : ""));
        }
    }
}
