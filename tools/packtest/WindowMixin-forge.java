package org.overengineer.fastcraftbook.devtest.mixin;

import org.lwjgl.glfw.GLFW;
import org.overengineer.fastcraftbook.devtest.PackWindow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pack-test driver only (tools/packtest, never part of the mod): the game window is created
 * hidden and unfocused, then moved to the secondary monitor and shown without activation, so it
 * never appears on the primary monitor and never takes the foreground.
 */
@Mixin(targets = "com.mojang.blaze3d.platform.Window", remap = false)
public abstract class WindowMixin {
    // Forge 1.20.1 with earlyWindowControl=false: hints set in the constructor, on its glfwWindowHint calls
    // (after glfwDefaultWindowHints, before the window is created).
    // - A redirect, not an @Inject at INVOKE: Mixin 0.8.5 allows callback injections in constructors only
    //   at RETURN and fails the whole start otherwise.
    // - Not on glfwDefaultWindowHints: Oculus redirects it, a redirect conflict skips ours.
    // - Not on glfwCreateWindow: Forge creates the window in FML (ImmediateWindowHandler.setupMinecraftWindow,
    //   redirected by Embeddium), the constructor has no such call.
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V", remap = false), require = 0, remap = false)
    private void fcbpack$hintsCtor(int hint, int value) {
        GLFW.glfwWindowHint(hint, value);
        PackWindow.hints();
    }

    // 26.x: static createGlfwWindow(...) right before glfwCreateWindow
    @Inject(method = "createGlfwWindow", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J", remap = false), require = 0, remap = false)
    private static void fcbpack$hintsStatic(CallbackInfoReturnable<Long> cir) {
        PackWindow.hints();
    }

    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void fcbpack$place(CallbackInfo ci) {
        PackWindow.placeAndShow(GLFW.glfwGetCurrentContext());
    }
}
