package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.platform.Lighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Draws many item icons with two buffer flushes instead of one per item. Vanilla's
 * {@code GuiGraphics.renderItem} flushes the whole buffer source and switches the lighting for
 * every single item; with a page full of icons that cost several milliseconds per frame (the
 * book dropped the frame rate by about a quarter at a crafting table). JEI batches its item list
 * the same way.
 * <p>
 * Items are added in order and drawn by {@link #draw}: first all items lit like blocks, then all
 * flat-lit ones. Items with their own renderer (chests, shields, banners ...) go through the
 * vanilla path right away; the depth buffer keeps the result the same as drawing one by one.
 */
final class ItemBatch {
    private static final int FULL_BRIGHT = 15728880;

    private ItemStack[] stacks = new ItemStack[64];
    private BakedModel[] models = new BakedModel[64];
    private int[] xs = new int[64];
    private int[] ys = new int[64];
    private int size;
    static boolean enabled = true; // off only to compare in the in-game test

    void add(GuiGraphics g, ItemStack stack, int x, int y) {
        if (stack.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0);
        if (model.isCustomRenderer() || !enabled) {
            g.renderItem(stack, x, y);
            return;
        }
        if (size == stacks.length) {
            int n = size * 2;
            stacks = java.util.Arrays.copyOf(stacks, n);
            models = java.util.Arrays.copyOf(models, n);
            xs = java.util.Arrays.copyOf(xs, n);
            ys = java.util.Arrays.copyOf(ys, n);
        }
        stacks[size] = stack;
        models[size] = model;
        xs[size] = x;
        ys[size] = y;
        size++;
    }

    /** Draws everything added since the last call and forgets it. */
    void draw(GuiGraphics g) {
        if (size == 0) {
            return;
        }
        g.flush(); // whatever was drawn before stays below, as with vanilla's per-item flush
        drawPass(g, true);
        g.flush();
        Lighting.setupForFlatItems();
        drawPass(g, false);
        g.flush();
        Lighting.setupFor3DItems();
        java.util.Arrays.fill(stacks, 0, size, null);
        java.util.Arrays.fill(models, 0, size, null);
        size = 0;
    }

    private void drawPass(GuiGraphics g, boolean blockLight) {
        var renderer = Minecraft.getInstance().getItemRenderer();
        var pose = g.pose();
        for (int i = 0; i < size; i++) {
            BakedModel model = models[i];
            if (model.usesBlockLight() != blockLight) {
                continue;
            }
            pose.pushPose();
            try {
                pose.translate(xs[i] + 8, ys[i] + 8, 150);
                pose.scale(16.0F, -16.0F, 16.0F);
                renderer.render(stacks[i], ItemDisplayContext.GUI, false, pose, g.bufferSource(), FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, model);
            } catch (RuntimeException e) {
                // a broken item model: leave its icon out rather than break the whole page
            } finally {
                pose.popPose();
            }
        }
    }
}
