package org.overengineer.fastcraftbook.devtest;

import me.shedaniel.rei.forge.REIPluginClient;

/** REI on Forge finds client plugins by this annotation (like the book's own plugin, {@code ReiIntegration}). */
@REIPluginClient
public final class ForgeReiBrokenRecipePlugin extends ReiBrokenRecipePlugin {
}
