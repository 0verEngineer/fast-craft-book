package org.overengineer.fastcraftbook;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * en_us and de_de are complete and stay in sync: same keys, same format placeholders, and every
 * config option has a name and an explanation in the settings screen.
 */
class LangFilesTest {
    private static final Path LANG = Path.of("src/main/resources/assets/fastcraftbook/lang");
    private static final String PREFIX = "fastcraftbook.configuration.";

    private static JsonObject lang(String name) throws IOException {
        return JsonParser.parseString(Files.readString(LANG.resolve(name + ".json"), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void englishAndGermanHaveTheSameKeysAndPlaceholders() throws IOException {
        JsonObject en = lang("en_us");
        JsonObject de = lang("de_de");
        assertEquals(en.keySet(), de.keySet());
        Pattern placeholder = Pattern.compile("%(\\d+\\$)?s");
        for (String key : en.keySet()) {
            assertEquals(count(placeholder, en.get(key).getAsString()), count(placeholder, de.get(key).getAsString()),
                    "placeholders of " + key);
        }
    }

    @Test
    void everyConfigOptionHasANameAndAnExplanation() throws IOException {
        String config = Files.readString(Path.of("src/main/java/org/overengineer/fastcraftbook/FastCraftBookConfig.java"),
                StandardCharsets.UTF_8);
        // .translation("key") right before .define("name", ...) wins over the default key
        Matcher m = Pattern.compile("(?:\\.translation\\(\"([^\"]+)\"\\)\\s*)?\\.define(?:InRange|Enum|List|ListAllowEmpty)?\\(\"(\\w+)\"").matcher(config);
        List<String> keys = new ArrayList<>();
        while (m.find()) {
            keys.add(m.group(1) != null ? m.group(1) : PREFIX + m.group(2));
        }
        assertTrue(keys.size() > 30, "found the config options (" + keys.size() + ")");
        for (String lang : List.of("en_us", "de_de")) {
            JsonObject json = lang(lang);
            for (String key : keys) {
                assertTrue(json.has(key), lang + ": name of " + key);
                assertTrue(json.has(key + ".tooltip"), lang + ": explanation of " + key);
            }
        }
    }

    private static int count(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
