package org.overengineer.fastcraftbook.viewer.emi;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.renderer.Rect2i;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.viewer.Viewers;

/**
 * EMI entry point: registers {@link EmiViewer} and keeps EMI's sidebars out of the book panel.
 * Called on every EMI reload (on EMI's reload thread); registering twice is a no-op.
 */
@EmiEntrypoint
public final class EmiIntegration implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        Viewers.register(EmiViewer.INSTANCE);
        registry.addGenericExclusionArea((screen, out) -> {
            for (Rect2i r : BookController.exclusionAreas()) {
                out.accept(new Bounds(r.getX(), r.getY(), r.getWidth(), r.getHeight()));
            }
        });
    }
}
