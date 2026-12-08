"""Draws the GUI sprites of the book's own buttons (pixel art, same frame style as vanilla's recipe book filter).

Usage: python -I tools/sprites.py         (needs Pillow)
Writes common/src/main/resources/assets/fastcraftbook/textures/gui/sprites/:
- switch_{enabled,disabled}[_highlighted].png: 26x16 frame of an on/off switch, stretched by GUI scaling
  (nine-slice, see the .png.mcmeta files) so the same sprite serves the compact 16 px button;
- switch_check.png / switch_cross.png: the on/off mark, drawn on top of the frame (the cross also marks
  recipes that do not fit the 2x2 grid); switch_chain.png: the middle state of the instant craft switch
  ("intermediates only"), two chevrons in the color of the intermediates border;
- icon_close.png, icon_fullscreen.png, icon_settings.png: header buttons and the search field's clear button;
- icon_move.png, icon_resize.png: the two small buttons in the corners of the panel (a four-way arrow: drag to move,
  a diagonal double arrow: drag to resize), dark with a light edge because they sit on the panel's gray, not on a button;
- star.png: the favorites tab; star_small.png: the favorite mark in a cell, star_small_off.png: the clickable
  star of a cell that is not a favorite (option favoriteStar).
The item icon (a hopper for "craftable only") is drawn by the code next to the mark.
These are sprites, not font glyphs (U+2714, U+2715, U+2922, U+2699): vanilla takes those from its unifont
fallback, which font mods and resource packs that replace the default font often do not have.
"""
import json
import os
from PIL import Image

OUT_DIR = os.path.join(os.path.dirname(__file__), '..', 'common', 'src', 'main', 'resources', 'assets',
                       'fastcraftbook', 'textures', 'gui', 'sprites')
W, H = 26, 16
T = (0, 0, 0, 0)

# (top/left light edge, fill, bottom/right dark edge, top-right and bottom-left corner)
FRAMES = {
    'switch_enabled': ((174, 197, 122, 255), (33, 135, 86, 255), (14, 39, 37, 255), (35, 95, 91, 255)),
    'switch_disabled': ((198, 198, 198, 255), (139, 139, 139, 255), (0, 0, 0, 255), (139, 139, 139, 255)),
    'switch_enabled_highlighted': ((175, 182, 218, 255), (136, 146, 201, 255), (68, 73, 100, 255),
                                   (136, 146, 201, 255)),
    'switch_disabled_highlighted': ((175, 182, 218, 255), (136, 146, 201, 255), (68, 73, 100, 255),
                                    (136, 146, 201, 255)),
}

CHECK = [
    '......##',
    '.....##.',
    '##..##..',
    '.####...',
    '..##....',
]
CROSS = [
    '##...##',
    '.##.##.',
    '..###..',
    '.##.##.',
    '##...##',
]
# instant craft, "intermediates only": craft on, but the last step is left to the player
CHAIN = [
    '#...#..',
    '.#...#.',
    '..#...#',
    '.#...#.',
    '#...#..',
]
# small white icons for the header buttons and the search field, shadowed like font text
CLOSE = [
    '#.....#',
    '.#...#.',
    '..#.#..',
    '...#...',
    '..#.#..',
    '.#...#.',
    '#.....#',
]
FULLSCREEN = [
    '###.###',
    '#.....#',
    '#.....#',
    '.......',
    '#.....#',
    '#.....#',
    '###.###',
]
SETTINGS = [
    '..#.#..',
    '.#####.',
    '##...##',
    '.#...#.',
    '##...##',
    '.#####.',
    '..#.#..',
]
STAR = [
    '....#....',
    '....#....',
    '...###...',
    '#########',
    '.#######.',
    '..#####..',
    '..##.##..',
    '.##...##.',
    '.#.....#.',
]
STAR_SMALL = [
    '..#..',
    '.###.',
    '#####',
    '.###.',
    '.#.#.',
]
# the panel's two corner buttons: drawn dark on the panel's light gray, with a white edge down-right
MOVE = [
    '...#...',
    '..###..',
    '.#.#.#.',
    '#######',
    '.#.#.#.',
    '..###..',
    '...#...',
]
RESIZE = [
    '####...',
    '###....',
    '#.#....',
    '...#...',
    '....#.#',
    '....###',
    '...####',
]
DARK = (64, 64, 64, 255)
LIGHT = (255, 255, 255, 255)
YELLOW = (255, 210, 50, 255)
YELLOW_D = (110, 70, 0, 255)
GREY = (190, 190, 190, 255)
GREY_D = (60, 60, 60, 255)
WHITE = (255, 255, 255, 255)
WHITE_SHADOW = (63, 63, 63, 255)
PURPLE = (208, 168, 255, 255)
PURPLE_D = (40, 16, 80, 255)
GREEN = (128, 184, 71, 255)
GREEN_D = (40, 80, 30, 255)
RED = (180, 61, 44, 255)
RED_D = (70, 20, 15, 255)


def frame(light, fill, dark, corner):
    im = Image.new('RGBA', (W, H), fill)
    px = im.load()
    for x in range(W):
        px[x, 0] = light
        px[x, H - 1] = dark
    for y in range(H):
        px[0, y] = light
        px[W - 1, y] = dark
    px[W - 1, 0] = corner
    px[0, H - 1] = corner
    return im


def mark(rows, color, shadow):
    """The mark with a one pixel shadow down-right, so it reads on green, grey and blue frames."""
    w, h = len(rows[0]) + 1, len(rows) + 1
    im = Image.new('RGBA', (w, h), T)
    px = im.load()
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c == '#':
                px[x + 1, y + 1] = shadow
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c == '#':
                px[x, y] = color
    return im


def save(im, name, mcmeta=None):
    path = os.path.join(OUT_DIR, name + '.png')
    im.save(path)
    if mcmeta is not None:
        with open(path + '.mcmeta', 'w', newline='\n') as f:
            json.dump(mcmeta, f, indent=2)
            f.write('\n')


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    nine_slice = {'gui': {'scaling': {'type': 'nine_slice', 'width': W, 'height': H, 'border': 2}}}
    for name, colors in FRAMES.items():
        save(frame(*colors), name, nine_slice)
    save(mark(CHECK, GREEN, GREEN_D), 'switch_check')
    save(mark(CROSS, RED, RED_D), 'switch_cross')
    save(mark(CHAIN, PURPLE, PURPLE_D), 'switch_chain')
    save(mark(CLOSE, WHITE, WHITE_SHADOW), 'icon_close')
    save(mark(FULLSCREEN, WHITE, WHITE_SHADOW), 'icon_fullscreen')
    save(mark(SETTINGS, WHITE, WHITE_SHADOW), 'icon_settings')
    save(mark(MOVE, DARK, LIGHT), 'icon_move')
    save(mark(RESIZE, DARK, LIGHT), 'icon_resize')
    save(mark(STAR, YELLOW, YELLOW_D), 'star')
    save(mark(STAR_SMALL, YELLOW, YELLOW_D), 'star_small')
    save(mark(STAR_SMALL, GREY, GREY_D), 'star_small_off')


if __name__ == '__main__':
    main()
