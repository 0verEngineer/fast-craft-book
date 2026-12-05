package org.overengineer.fastcraftbook;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Changes to the config file's keys that have to happen before the spec reads the file (it would drop a key it does
 * not know). Text based, no Minecraft or loader classes, tested headless.
 *
 * <p>M32: instant craft was a boolean ({@code instantCraft.enabled}) and became three states
 * ({@code instantCraft.mode}: OFF, INTERMEDIATES, INSTANT); true becomes INSTANT, false OFF.
 */
public final class ConfigMigration {
    private static final Pattern LEGACY_ENABLED = Pattern.compile("^([ \\t]*)enabled[ \\t]*=[ \\t]*(true|false)[ \\t]*(#.*)?$");
    private static final Pattern MODE_LINE = Pattern.compile("^[ \\t]*mode[ \\t]*=");

    private ConfigMigration() {
    }

    /**
     * Returns the file's text with {@code mode} added to the {@code [instantCraft]} section when the section has the
     * old key and no mode yet, else null. The old key stays (the spec drops it when it writes the file).
     */
    public static @Nullable String migrateInstantCraft(String toml) {
        String[] lines = toml.split("\\R", -1);
        int header = -1;
        int end = lines.length;
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.startsWith("[")) {
                if (header >= 0) {
                    end = i;
                    break;
                }
                if (t.equals("[instantCraft]")) {
                    header = i;
                }
            }
        }
        if (header < 0) {
            return null;
        }
        int legacy = -1;
        boolean value = false;
        for (int i = header + 1; i < end; i++) {
            if (MODE_LINE.matcher(lines[i]).find()) {
                return null;
            }
            Matcher m = LEGACY_ENABLED.matcher(lines[i]);
            if (m.matches()) {
                legacy = i;
                value = m.group(2).equals("true");
            }
        }
        if (legacy < 0) {
            return null;
        }
        String indent = LEGACY_ENABLED.matcher(lines[legacy]).replaceFirst("$1");
        String nl = toml.contains("\r\n") ? "\r\n" : "\n";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            sb.append(lines[i]);
            if (i == legacy) {
                sb.append(nl).append(indent).append("mode = \"").append(value ? "INSTANT" : "OFF").append('"');
            }
            if (i < lines.length - 1) {
                sb.append(nl);
            }
        }
        return sb.toString();
    }

    /** Applies the migrations to the mod's config file, if there is one; before the spec is registered. */
    public static void migrateFile(Path configDir) {
        Path file = configDir.resolve("fastcraftbook-client.toml");
        try {
            if (Files.isRegularFile(file)) {
                String migrated = migrateInstantCraft(Files.readString(file, StandardCharsets.UTF_8));
                if (migrated != null) {
                    Files.writeString(file, migrated, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException | RuntimeException e) {
            // the switch just starts as OFF
        }
    }
}
