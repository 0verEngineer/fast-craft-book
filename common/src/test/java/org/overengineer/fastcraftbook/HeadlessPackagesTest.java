package org.overengineer.fastcraftbook;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * CLAUDE.md: {@code index/}, {@code state/}, {@code update/} and {@code query/} (except {@code StationResolver}) import no
 * Minecraft or loader classes, so the headless tests can load them. The test fails the build when one slips in.
 */
class HeadlessPackagesTest {
    private static final Pattern FORBIDDEN = Pattern.compile(
            "^import (static )?(net\\.minecraft|com\\.mojang|net\\.neoforged|net\\.fabricmc|net\\.minecraftforge)",
            Pattern.MULTILINE);
    private static final Set<String> EXCEPTIONS = Set.of("query/StationResolver.java");

    @Test
    void headlessPackagesImportNoMinecraftOrLoaderClasses() throws IOException {
        Path root = Path.of("src/main/java/org/overengineer/fastcraftbook");
        List<String> offenders = new ArrayList<>();
        int checked = 0;
        for (String pkg : List.of("index", "state", "update", "query")) {
            try (var files = Files.walk(root.resolve(pkg))) {
                for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String rel = root.relativize(f).toString().replace('\\', '/');
                    if (EXCEPTIONS.contains(rel)) {
                        continue;
                    }
                    checked++;
                    if (FORBIDDEN.matcher(Files.readString(f, StandardCharsets.UTF_8)).find()) {
                        offenders.add(rel);
                    }
                }
            }
        }
        assertEquals(List.of(), offenders, "these headless classes import Minecraft or loader classes");
        assertFalse(checked < 10, "the test found the sources (" + checked + " files)");
    }

}
