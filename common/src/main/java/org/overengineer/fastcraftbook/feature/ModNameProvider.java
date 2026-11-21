package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.resources.language.I18n;
import org.overengineer.fastcraftbook.platform.Platform;

import java.util.HashMap;
import java.util.Map;

/**
 * Mod names for tooltips (plan 7.1 showModName). Translatable by resource pack with brbe's key
 * format {@code jade.modName.<namespace>}; otherwise the mod's display name, otherwise the id.
 */
public final class ModNameProvider {
    private static final Map<String, String> CACHE = new HashMap<>();

    private ModNameProvider() {
    }

    public static String name(String namespace) {
        return CACHE.computeIfAbsent(namespace, ns -> {
            String key = "jade.modName." + ns;
            if (net.minecraft.locale.Language.getInstance().has(key)) {
                return I18n.get(key);
            }
            String name = Platform.get().modName(ns);
            return name == null ? ns : name;
        });
    }

    /** Language changes can change translations. */
    public static void clear() {
        CACHE.clear();
    }
}
