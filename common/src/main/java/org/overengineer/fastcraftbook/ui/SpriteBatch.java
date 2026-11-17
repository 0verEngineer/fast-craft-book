package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Draws many GUI images of one texture as one draw call. Vanilla's {@code blit} issues a draw
 * call per image, and a nine-sliced background tiles its middle in small pieces with a draw call
 * each. Images of another texture than the first one are drawn right away.
 */
final class SpriteBatch {
    private float[] quads = new float[64 * 8];
    private int size;
    private @Nullable ResourceLocation texture;
    private final boolean always;

    SpriteBatch() {
        this(false);
    }

    /** @param always batch also while batching is switched off for comparison (Sprite.blit's own instance) */
    SpriteBatch(boolean always) {
        this.always = always;
    }

    void add(GuiGraphics g, Sprite s, int x, int y, int w, int h) {
        if (!accepts(s)) {
            Sprite.blit(g, s, x, y, w, h);
            return;
        }
        texture = s.texture();
        quad(x, y, x + w, y + h, s.u() / (float) s.texW(), (s.u() + s.w()) / (float) s.texW(),
                s.v() / (float) s.texH(), (s.v() + s.h()) / (float) s.texH());
    }

    private boolean accepts(Sprite s) {
        return (always || ItemBatch.enabled) && s.texture() != null && (texture == null || texture.equals(s.texture()));
    }

    /** A nine-sliced sprite (stretched if it has no border), laid out like vanilla. */
    void addNineSlice(GuiGraphics g, Sprite s, int x, int y, int w, int h) {
        if (!s.nineSliced()) {
            add(g, s, x, y, w, h);
            return;
        }
        if (!accepts(s)) {
            Sprite.blit(g, s, x, y, w, h);
            return;
        }
        texture = s.texture();
        int sw = s.w();
        int sh = s.h();
        int l = Math.min(s.borderX(), w / 2);
        int r = l;
        int t = Math.min(s.borderY(), h / 2);
        int b = t;
        int mw = w - l - r;
        int mh = h - t - b;
        int smw = sw - 2 * s.borderX();
        int smh = sh - 2 * s.borderY();
        int rx = sw - r; // right border in the source
        int by = sh - b;
        tile(s, x, y, l, t, 0, 0, l, t);
        tile(s, x + w - r, y, r, t, rx, 0, r, t);
        tile(s, x, y + h - b, l, b, 0, by, l, b);
        tile(s, x + w - r, y + h - b, r, b, rx, by, r, b);
        tile(s, x + l, y, mw, t, s.borderX(), 0, smw, t);
        tile(s, x + l, y + h - b, mw, b, s.borderX(), by, smw, b);
        tile(s, x, y + t, l, mh, 0, s.borderY(), l, smh);
        tile(s, x + w - r, y + t, r, mh, rx, s.borderY(), r, smh);
        tile(s, x + l, y + t, mw, mh, s.borderX(), s.borderY(), smw, smh);
    }

    /** Fills a w x h area with copies of the sprite's (u, v, tw, th) pixel rectangle, cut at the end. */
    private void tile(Sprite s, int x, int y, int w, int h, int u, int v, int tw, int th) {
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) {
            return;
        }
        float tu = s.texW();
        float tv = s.texH();
        for (int i = 0; i < w; i += tw) {
            int qw = Math.min(tw, w - i);
            for (int k = 0; k < h; k += th) {
                int qh = Math.min(th, h - k);
                quad(x + i, y + k, x + i + qw, y + k + qh,
                        (s.u() + u) / tu, (s.u() + u + qw) / tu, (s.v() + v) / tv, (s.v() + v + qh) / tv);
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
        if (size == 0 || texture == null) {
            size = 0;
            return;
        }
        g.flush();
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int i = 0; i < size; i++) {
            int o = i * 8;
            float x1 = quads[o], y1 = quads[o + 1], x2 = quads[o + 2], y2 = quads[o + 3];
            float u0 = quads[o + 4], u1 = quads[o + 5], v0 = quads[o + 6], v1 = quads[o + 7];
            b.vertex(m, x1, y1, 0).uv(u0, v0).endVertex();
            b.vertex(m, x1, y2, 0).uv(u0, v1).endVertex();
            b.vertex(m, x2, y2, 0).uv(u1, v1).endVertex();
            b.vertex(m, x2, y1, 0).uv(u1, v0).endVertex();
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.disableBlend();
        size = 0;
        texture = null;
    }
}
