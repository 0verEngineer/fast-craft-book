package org.overengineer.fastcraftbook.neoforge;

import org.overengineer.fastcraftbook.viewer.rei.ReiViewer;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.forge.REIPluginClient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.ArrayList;
import java.util.List;

/** REI entry point: registers {@link ReiViewer} and keeps REI's overlay out of the book panel. */
@REIPluginClient
public final class ReiIntegration implements REIClientPlugin {
    public ReiIntegration() {
        Viewers.register(ReiViewer.INSTANCE);
    }

    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        zones.register(Screen.class, screen -> {
            List<Rectangle> out = new ArrayList<>();
            for (Rect2i r : BookController.exclusionAreas()) {
                out.add(new Rectangle(r.getX(), r.getY(), r.getWidth(), r.getHeight()));
            }
            return out;
        });
    }
}
