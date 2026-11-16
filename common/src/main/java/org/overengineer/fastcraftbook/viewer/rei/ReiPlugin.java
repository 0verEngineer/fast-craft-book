package org.overengineer.fastcraftbook.viewer.rei;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.ArrayList;
import java.util.List;

/**
 * REI client plugin: registers {@link ReiViewer} and keeps REI's overlay out of the book panel.
 * On Fabric it is the {@code rei_client} entrypoint; on NeoForge REI finds it through the
 * annotated subclass {@code neoforge.ReiIntegration}.
 */
public class ReiPlugin implements REIClientPlugin {
    public ReiPlugin() {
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
