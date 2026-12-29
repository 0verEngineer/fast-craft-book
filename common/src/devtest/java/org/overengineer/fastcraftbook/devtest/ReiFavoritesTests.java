package org.overengineer.fastcraftbook.devtest;

import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.client.favorites.FavoriteEntry;
import me.shedaniel.rei.api.client.overlay.OverlayListWidget;
import me.shedaniel.rei.api.client.overlay.ScreenOverlay;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.world.item.Items;

/** M39: REI's favorites beside the book. Only loaded with REI. */
final class ReiFavoritesTests {
    private ReiFavoritesTests() {
    }

    private static FavoriteEntry entry;

    static void add(Scenario s) {
        EdgeListTests.add(s, "rei",
                x -> x.run("favorites: set one in REI", mc -> {
                    entry = FavoriteEntry.fromEntryStack(EntryStacks.of(Items.OAK_LOG));
                    ConfigObject.getInstance().getFavoriteEntries().add(entry);
                    REIRuntime.getInstance().getOverlay().ifPresent(ScreenOverlay::queueReloadOverlay);
                }),
                ReiFavoritesTests::problem,
                x -> x.run("favorites: remove it from REI", mc -> {
                    ConfigObject.getInstance().getFavoriteEntries().remove(entry);
                    REIRuntime.getInstance().getOverlay().ifPresent(ScreenOverlay::queueReloadOverlay);
                }));
    }

    private static String problem(int bookLeft) {
        if (ConfigObject.getInstance().getFavoriteEntries().isEmpty()) {
            return "REI has no favorite, the check's own setup failed";
        }
        OverlayListWidget list = REIRuntime.getInstance().getOverlay().flatMap(ScreenOverlay::getFavoritesList).orElse(null);
        if (list == null) {
            return "REI has no favorites list on this screen";
        }
        return list.getEntries().findAny().isEmpty() ? "REI's favorites list shows no entry" : "";
    }
}
