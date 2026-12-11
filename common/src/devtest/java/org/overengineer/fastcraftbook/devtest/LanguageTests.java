package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;

/**
 * Search names are localized: switching the language reloads the resources, and the index must be built
 * (or taken from the cache) with the names of the new language, not the old ones. Vanilla sets
 * {@code options.languageCode} at once and swaps {@code Language} only when the reload ends.
 */
final class LanguageTests {
    private LanguageTests() {
    }

    static void add(Scenario s) {
        switchTo(s, "de_de", "stock");
        switchTo(s, "en_us", "stick");
    }

    /** Switches like the language screen does and checks the name of the stick recipe's result. */
    private static void switchTo(Scenario s, String code, String stickName) {
        boolean[] sawOverlay = {false};
        int[] settle = {0};
        s.run("language " + code + ": switch", mc -> {
            mc.getLanguageManager().setSelected(code);
            mc.options.languageCode = code;
            mc.reloadResourcePacks();
        });
        s.step("language " + code + ": reload done", 20 * 180, mc -> {
            sawOverlay[0] |= mc.gui.overlay() != null;
            return sawOverlay[0] && mc.gui.overlay() == null;
        });
        // the rebuild after the reload (viewer restart, or the book's own language check) needs a moment
        s.step("language " + code + ": index settled", 20 * 120, mc -> BookRuntime.index() != null && ++settle[0] >= 20 * 8);
        s.run("language " + code + ": names", mc -> {
            RecipeIndex idx = BookRuntime.index();
            String name = null;
            int stick = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(Items.STICK);
            for (int r = 0; r < idx.recipeCount && name == null; r++) {
                if (idx.recipeResultItem[r] == stick && idx.recipeResultKey[r] == 0) { // not the named sticks of ComponentTests
                    name = idx.recipeSearchName[r];
                }
            }
            s.log("language " + code + ": stick is '" + name + "', last build " + BookRuntime.lastBuild);
            s.check(stickName.equals(name), "after switching to " + code + " the index has the names of that language ('"
                    + name + "', expected '" + stickName + "')");
        });
    }
}
