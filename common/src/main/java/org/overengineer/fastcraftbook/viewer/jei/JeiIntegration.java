package org.overengineer.fastcraftbook.viewer.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookClient;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.Collection;

/** JEI entry point: registers {@link JeiViewer} and reports when JEI's runtime comes and goes. */
@JeiPlugin
public final class JeiIntegration implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(FastCraftBookClient.MOD_ID, "main");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    /** Keeps JEI's overlays (ingredient list, bookmarks) out of the book panel. */
    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGlobalGuiHandler(new IGlobalGuiHandler() {
            @Override
            public Collection<Rect2i> getGuiExtraAreas() {
                return BookController.exclusionAreas();
            }
        });
    }

    public JeiIntegration() {
        Viewers.register(JeiViewer.INSTANCE);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiViewer.INSTANCE.setRuntime(jeiRuntime);
        BookRuntime.onViewerAvailable(JeiViewer.INSTANCE);
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiViewer.INSTANCE.setRuntime(null);
        BookRuntime.onViewerUnavailable(JeiViewer.INSTANCE);
    }
}
