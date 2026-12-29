package org.overengineer.fastcraftbook.devtest;

import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.config.SidebarSide;
import dev.emi.emi.runtime.EmiFavorites;
import dev.emi.emi.screen.EmiScreenManager;
import net.minecraft.world.item.Items;

/** M39: EMI's favorites (left sidebar) beside the book. Only loaded with EMI. */
final class EmiFavoritesTests {
    private EmiFavoritesTests() {
    }

    static void add(Scenario s) {
        EdgeListTests.add(s, "emi",
                x -> x.run("favorites: set one in EMI", mc -> EmiFavorites.addFavorite(EmiStack.of(Items.OAK_LOG))),
                EmiFavoritesTests::problem,
                x -> x.run("favorites: remove it from EMI", mc -> EmiFavorites.removeFavorite(EmiStack.of(Items.OAK_LOG))));
    }

    private static String problem(int bookLeft) {
        if (EmiFavorites.favorites.isEmpty()) {
            return "EMI has no favorite, the check's own setup failed";
        }
        EmiScreenManager.SidebarPanel p = EmiScreenManager.getPanelFor(SidebarSide.LEFT);
        if (p == null || !p.isVisible()) {
            return "EMI's left sidebar is not visible";
        }
        Bounds b = p.getBounds();
        return b.empty() || b.left() < 0 || b.right() > bookLeft ? "EMI's left sidebar is at " + b + ", the book at " + bookLeft : "";
    }
}
