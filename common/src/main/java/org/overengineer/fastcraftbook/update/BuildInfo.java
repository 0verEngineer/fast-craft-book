package org.overengineer.fastcraftbook.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Build constants from {@code assets/fastcraftbook/build.json}, which Gradle fills in from
 * {@code gradle.properties} ({@code common/build.gradle}, processResources): the mod version, the
 * Minecraft version the jar is built for (the {@code <mc>} of the release tags) and the CurseForge
 * project page ({@code curseforge_url}; empty while there is none, then the update message has no
 * CurseForge link). No Minecraft classes.
 */
public record BuildInfo(String version, String minecraft, String curseforge) {
    public static final String RESOURCE = "/assets/fastcraftbook/build.json";

    /** Parses the file's text; a missing value is "". */
    public static BuildInfo parse(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        return new BuildInfo(string(o, "version"), string(o, "minecraft"), string(o, "curseforge"));
    }

    /** The jar's own file. */
    public static BuildInfo load() throws IOException {
        try (InputStream in = BuildInfo.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IOException(RESOURCE + " not found");
            }
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException(RESOURCE + ": " + e, e);
        }
    }

    /** The CurseForge link, or null while none is set (or it is not https). */
    public @org.jetbrains.annotations.Nullable String curseforgeUrl() {
        return curseforge.startsWith("https://") ? curseforge : null;
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : "";
    }
}
