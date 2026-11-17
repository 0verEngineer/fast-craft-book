package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * A GUI image as a region of a texture. Minecraft 1.20.1 has no GUI sprite atlas (added in
 * 1.20.2): vanilla's recipe book, buttons and widgets are regions of {@code recipe_book.png},
 * {@code recipe_button.png} and {@code widgets.png}, and the book's own images are single textures.
 *
 * @param borderX nine-slice border left and right (0 = stretched)
 * @param borderY nine-slice border top and bottom
 * @param texture null: drawn with fills (the text field frame)
 */
public record Sprite(@Nullable ResourceLocation texture, int u, int v, int w, int h, int texW, int texH,
                     int borderX, int borderY) {
    private static final ResourceLocation RECIPE_BOOK = new ResourceLocation("textures/gui/recipe_book.png");
    private static final ResourceLocation RECIPE_BUTTON = new ResourceLocation("textures/gui/recipe_button.png");
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");

    static Sprite book(int u, int v, int w, int h) {
        return new Sprite(RECIPE_BOOK, u, v, w, h, 256, 256, 0, 0);
    }

    /** One of the book's own images (textures/gui/sprites/name.png, drawn whole). */
    static Sprite own(String name, int w, int h) {
        return new Sprite(new ResourceLocation(org.overengineer.fastcraftbook.FastCraftBookClient.MOD_ID,
                "textures/gui/sprites/" + name + ".png"), 0, 0, w, h, w, h, 0, 0);
    }

    static final Sprite BG = new Sprite(RECIPE_BOOK, 82, 208, 32, 32, 256, 256, 4, 4);
    static final Sprite BOOK_BUTTON = new Sprite(RECIPE_BUTTON, 0, 0, 20, 18, 256, 256, 0, 0);
    static final Sprite BOOK_BUTTON_HL = new Sprite(RECIPE_BUTTON, 0, 19, 20, 18, 256, 256, 0, 0);
    static final Sprite SLOT_OK = book(29, 206, 25, 25);
    static final Sprite SLOT_NO = book(54, 206, 25, 25);
    static final Sprite SLOT_MANY_OK = book(29, 231, 25, 25);
    static final Sprite SLOT_MANY_NO = book(54, 231, 25, 25);
    static final Sprite PAGE_FWD = book(1, 208, 12, 17);
    static final Sprite PAGE_FWD_HL = book(1, 226, 12, 17);
    static final Sprite PAGE_BACK = book(14, 208, 12, 17);
    static final Sprite PAGE_BACK_HL = book(14, 226, 12, 17);
    static final Sprite SWITCH_OFF = book(152, 41, 26, 16);
    static final Sprite SWITCH_OFF_HL = book(152, 59, 26, 16);
    static final Sprite SWITCH_ON = book(180, 41, 26, 16);
    static final Sprite SWITCH_ON_HL = book(180, 59, 26, 16);
    static final Sprite BUTTON = new Sprite(WIDGETS, 0, 66, 200, 20, 256, 256, 20, 4);
    static final Sprite BUTTON_HL = new Sprite(WIDGETS, 0, 86, 200, 20, 256, 256, 20, 4);
    static final Sprite TEXT_FIELD = new Sprite(null, 0xFFA0A0A0, 0, 0, 0, 0, 0, 0, 0);
    static final Sprite TEXT_FIELD_HL = new Sprite(null, 0xFFFFFFFF, 0, 0, 0, 0, 0, 0, 0);

    static final Sprite OWN_SWITCH_ON = withBorder(own("switch_enabled", 26, 16), 2);
    static final Sprite OWN_SWITCH_ON_HL = withBorder(own("switch_enabled_highlighted", 26, 16), 2);
    static final Sprite OWN_SWITCH_OFF = withBorder(own("switch_disabled", 26, 16), 2);
    static final Sprite OWN_SWITCH_OFF_HL = withBorder(own("switch_disabled_highlighted", 26, 16), 2);
    static final Sprite SWITCH_CHECK = own("switch_check", 9, 6);
    static final Sprite SWITCH_CROSS = own("switch_cross", 8, 6);
    static final Sprite ICON_CLOSE = own("icon_close", 8, 8);
    static final Sprite ICON_FULLSCREEN = own("icon_fullscreen", 8, 8);
    static final Sprite ICON_SETTINGS = own("icon_settings", 8, 8);
    static final Sprite STAR = own("star", 10, 10);
    static final Sprite STAR_SMALL = own("star_small", 6, 6);
    static final Sprite STAR_SMALL_OFF = own("star_small_off", 6, 6);

    private static final SpriteBatch IMMEDIATE = new SpriteBatch(true);

    private static Sprite withBorder(Sprite s, int border) {
        return new Sprite(s.texture, s.u, s.v, s.w, s.h, s.texW, s.texH, border, border);
    }

    boolean nineSliced() {
        return borderX > 0 || borderY > 0;
    }

    /** Draws the sprite right away, stretched or nine-sliced to w x h (like 1.20.2's blitSprite). */
    static void blit(GuiGraphics g, Sprite s, int x, int y, int w, int h) {
        if (s.texture == null) {
            // a bordered EditBox of 1.20.1: light frame (white when focused), black inside
            g.fill(x, y, x + w, y + h, s.u);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF000000);
            return;
        }
        if (s.nineSliced()) {
            IMMEDIATE.addNineSlice(g, s, x, y, w, h); // any texture size, unlike blitNineSliced (256x256)
            IMMEDIATE.draw(g);
            return;
        }
        RenderSystem.enableBlend();
        g.blit(s.texture, x, y, w, h, s.u, s.v, s.w, s.h, s.texW, s.texH);
        RenderSystem.disableBlend();
    }
}
