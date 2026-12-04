package org.overengineer.fastcraftbook.devtest.mixin;

import org.overengineer.fastcraftbook.devtest.PackWindow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pack-test driver only (tools/packtest, never part of the mod), 26.3 (SDL3 window): the game window is moved to the
 * secondary monitor right after its constructor. The GLFW variants create it hidden first; the SDL3 window is created
 * by the game itself, so this one may show on the primary monitor for a moment. Not yet run in a real pack.
 */
@Mixin(targets = "com.mojang.blaze3d.platform.Window", remap = false)
public abstract class WindowMixin {
    @Shadow(remap = false)
    private long handle;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void fcbpack$place(CallbackInfo ci) {
        PackWindow.placeAndShow(this.handle);
    }
}
