package org.overengineer.fastcraftbook.devtest.mixin;

import org.lwjgl.glfw.GLFW;
import org.overengineer.fastcraftbook.devtest.PackWindow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pack-test driver only (tools/packtest, never part of the mod): the game window is created
 * hidden and unfocused, then moved to the secondary monitor and shown without activation, so it
 * never appears on the primary monitor and never takes the foreground.
 */
@Mixin(targets = "com.mojang.blaze3d.platform.Window", remap = false)
public abstract class WindowMixin {
    // up to 1.21.11 (vanilla and NeoForge with earlyWindowControl=false): hints set in the constructor.
    // NeoForge only; Forge 1.20.1 (Mixin 0.8.5, no @Inject at INVOKE in constructors) gets WindowMixin-forge.java.
    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwDefaultWindowHints()V", shift = At.Shift.AFTER, remap = false), require = 0, remap = false)
    private void fcbpack$hintsCtor(CallbackInfo ci) {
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
