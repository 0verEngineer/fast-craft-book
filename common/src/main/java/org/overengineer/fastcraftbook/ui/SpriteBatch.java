package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Draws many GUI sprites as one draw call. Vanilla's {@code blitSprite} issues a draw call per
 * sprite, and a nine-sliced sprite such as the recipe book background tiles its middle in 24 px
 * pieces with a draw call each: several hundred per frame for the fullscreen book (about 4 ms).
 * Stretched and nine-sliced sprites are batched; tiled ones, and sprites in another atlas than
 * the first one, are drawn the vanilla way right away.
 */
final class SpriteBatch {
    private float[] quads = new float[64 * 8];
    private int size;
    private @Nullable ResourceLocation atlas;

    void add(GuiGraphics g, ResourceLocation id, int x, int y, int w, int h) {
        var sprites = Minecraft.getInstance().getGuiSprites();
        TextureAtlasSprite sprite = sprites.getSprite(id);
        if (!ItemBatch.enabled || !(sprites.getSpriteScaling(sprite) instanceof GuiSpriteScaling.Stretch)
                || (atlas != null && !atlas.equals(sprite.atlasLocation()))) {
            g.blitSprite(id, x, y, w, h);
            return;
        }
        atlas = sprite.atlasLocation();
        quad(x, y, x + w, y + h, sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1());
    }

    /** A nine-sliced sprite (falls back to {@link #add} for other scalings), laid out like vanilla. */
    void addNineSlice(GuiGraphics g, ResourceLocation id, int x, int y, int w, int h) {
        var sprites = Minecraft.getInstance().getGuiSprites();
        TextureAtlasSprite sprite = sprites.getSprite(id);
        if (!ItemBatch.enabled || !(sprites.getSpriteScaling(sprite) instanceof GuiSpriteScaling.NineSlice ns)
                || (atlas != null && !atlas.equals(sprite.atlasLocation()))) {
            add(g, id, x, y, w, h);
            return;
        }
        atlas = sprite.atlasLocation();
        int sw = ns.width();
        int sh = ns.height();
        int l = Math.min(ns.border().left(), w / 2);
        int r = Math.min(ns.border().right(), w / 2);
        int t = Math.min(ns.border().top(), h / 2);
        int b = Math.min(ns.border().bottom(), h / 2);
        int mw = w - l - r;
        int mh = h - t - b;
        int smw = sw - l - r;
        int smh = sh - t - b;
        // corners at their size, edges and middle tiled (as GuiGraphics.blitNineSlicedSprite)
        tile(sprite, sw, sh, x, y, l, t, 0, 0, l, t);
        tile(sprite, sw, sh, x + w - r, y, r, t, sw - r, 0, r, t);
        tile(sprite, sw, sh, x, y + h - b, l, b, 0, sh - b, l, b);
        tile(sprite, sw, sh, x + w - r, y + h - b, r, b, sw - r, sh - b, r, b);
        tile(sprite, sw, sh, x + l, y, mw, t, l, 0, smw, t);
        tile(sprite, sw, sh, x + l, y + h - b, mw, b, l, sh - b, smw, b);
        tile(sprite, sw, sh, x, y + t, l, mh, 0, t, l, smh);
        tile(sprite, sw, sh, x + w - r, y + t, r, mh, sw - r, t, r, smh);
        tile(sprite, sw, sh, x + l, y + t, mw, mh, l, t, smw, smh);
    }

    /** Fills a w x h area with copies of the sprite's (u, v, tw, th) pixel rectangle, cut at the end. */
    private void tile(TextureAtlasSprite sprite, int sw, int sh, int x, int y, int w, int h, int u, int v, int tw, int th) {
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) {
            return;
        }
        for (int i = 0; i < w; i += tw) {
            int qw = Math.min(tw, w - i);
            for (int k = 0; k < h; k += th) {
                int qh = Math.min(th, h - k);
                quad(x + i, y + k, x + i + qw, y + k + qh,
                        sprite.getU((float) u / sw), sprite.getU((float) (u + qw) / sw),
                        sprite.getV((float) v / sh), sprite.getV((float) (v + qh) / sh));
            }
        }
    }

    private void quad(float x1, float y1, float x2, float y2, float u0, float u1, float v0, float v1) {
        if ((size + 1) * 8 > quads.length) {
            quads = java.util.Arrays.copyOf(quads, quads.length * 2);
        }
        int o = size * 8;
        quads[o] = x1;
        quads[o + 1] = y1;
        quads[o + 2] = x2;
        quads[o + 3] = y2;
        quads[o + 4] = u0;
        quads[o + 5] = u1;
        quads[o + 6] = v0;
        quads[o + 7] = v1;
        size++;
    }

    /** Draws everything added since the last call and forgets it. */
    void draw(GuiGraphics g) {
        if (size == 0 || atlas == null) {
            size = 0;
            return;
        }
        g.flush();
        RenderSystem.setShaderTexture(0, atlas);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int i = 0; i < size; i++) {
            int o = i * 8;
            float x1 = quads[o], y1 = quads[o + 1], x2 = quads[o + 2], y2 = quads[o + 3];
            float u0 = quads[o + 4], u1 = quads[o + 5], v0 = quads[o + 6], v1 = quads[o + 7];
            b.addVertex(m, x1, y1, 0).setUv(u0, v0);
            b.addVertex(m, x1, y2, 0).setUv(u0, v1);
            b.addVertex(m, x2, y2, 0).setUv(u1, v1);
            b.addVertex(m, x2, y1, 0).setUv(u1, v0);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        size = 0;
        atlas = null;
    }
}
