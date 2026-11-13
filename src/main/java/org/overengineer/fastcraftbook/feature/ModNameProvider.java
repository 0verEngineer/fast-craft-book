package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.resources.language.I18n;
import net.neoforged.fml.ModList;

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
            if (I18n.exists(key)) {
                return I18n.get(key);
            }
            return ModList.get().getModContainerById(ns).map(c -> c.getModInfo().getDisplayName()).orElse(ns);
        });
    }

    /** Language changes can change translations. */
    public static void clear() {
        CACHE.clear();
    }
}
