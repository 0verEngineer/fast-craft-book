package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import org.overengineer.fastcraftbook.FastCraftBookConfig;

/** Page flip animation and sound (plan 7.6). */
public final class PageAnimation {
    private long start;
    private int direction;

    public void flip(int direction, boolean viaWheel) {
        this.direction = direction;
        this.start = System.nanoTime();
        if (viaWheel && FastCraftBookConfig.bool(FastCraftBookConfig.SCROLL_PAGE_SOUND)) {
            playSound();
        }
    }

    /** Horizontal offset in pixels for the current frame (0 when idle or disabled). */
    public int offset(int width) {
        if (direction == 0 || !FastCraftBookConfig.bool(FastCraftBookConfig.PAGE_ANIMATION_ENABLED)) {
            return 0;
        }
        double duration = FastCraftBookConfig.doubleValue(FastCraftBookConfig.PAGE_ANIMATION_DURATION);
        double t = (System.nanoTime() - start) / 1e9 / Math.max(0.001, duration);
        if (t >= 1) {
            direction = 0;
            return 0;
        }
        double eased = 1 - Math.pow(1 - t, 3);
        return (int) Math.round(direction * (1 - eased) * width * 0.5);
    }

    public static void playSound() {
        String id = FastCraftBookConfig.string(FastCraftBookConfig.PAGE_FLIP_SOUND);
        ResourceLocation loc = ResourceLocation.tryParse(id);
        if (loc == null) {
            loc = ResourceLocation.parse(FastCraftBookConfig.DEFAULT_PAGE_FLIP_SOUND);
        }
        float volume = (float) FastCraftBookConfig.doubleValue(FastCraftBookConfig.PAGE_FLIP_VOLUME);
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(loc), 1.0f, volume));
    }
}
