package org.overengineer.fastcraftbook.forge;

import me.shedaniel.rei.forge.REIPluginClient;
import org.overengineer.fastcraftbook.viewer.rei.ReiPlugin;

/** REI on Forge finds client plugins by this annotation; the plugin itself is common. */
@REIPluginClient
public final class ReiIntegration extends ReiPlugin {
}
