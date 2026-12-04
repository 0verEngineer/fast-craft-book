"""Draws the Fast Craft Book icon: a green recipe book with a golden lightning bolt (pixel art).

Usage: python -I tools/icon.py            (needs Pillow)
Writes common/src/main/resources/fastcraftbook.png (512x512, in-game mod list logo) and
docs/images/icon.png (512x512, project icon) from a 32x32 drawing scaled with nearest neighbour.
"""
import os
from PIL import Image

S = 32
T = (0, 0, 0, 0)
OUT = (28, 24, 22, 255)
BG = (46, 50, 62, 255)
BG_L = (62, 68, 84, 255)
BG_D = (34, 37, 46, 255)
GRN_D = (34, 86, 42, 255)
GRN = (58, 138, 64, 255)
GRN_L = (100, 184, 94, 255)
PAGE = (238, 230, 206, 255)
PAGE_S = (196, 184, 152, 255)
GOLD_D = (186, 116, 18, 255)
GOLD = (250, 196, 40, 255)
GOLD_L = (255, 240, 150, 255)


def draw():
    im = Image.new('RGBA', (S, S), T)
    px = im.load()

    def rect(x0, y0, x1, y1, c):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                if 0 <= x < S and 0 <= y < S:
                    px[x, y] = c

    # rounded dark tile
    rect(1, 1, 30, 30, BG)
    rect(2, 2, 29, 3, BG_L)
    rect(2, 28, 29, 29, BG_D)
    for x, y in [(1, 1), (30, 1), (1, 30), (30, 30)]:
        px[x, y] = T

    # book: spine left, cover, page edges right and bottom
    x0, y0, x1, y1 = 8, 5, 26, 26
    rect(x0, y0, x1, y1, OUT)
    rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, GRN)
    rect(x0 + 1, y0 + 1, x0 + 3, y1 - 1, GRN_D)          # spine
    rect(x0 + 4, y0 + 1, x1 - 1, y0 + 2, GRN_L)          # top light
    rect(x1 - 1, y0 + 3, x1 - 1, y1 - 2, PAGE)            # page edge right
    rect(x0 + 4, y1 - 1, x1 - 1, y1 - 1, PAGE_S)          # page edge bottom

    # speed lines leaving the spine
    for i, (y, length) in enumerate([(9, 4), (14, 6), (19, 4)]):
        rect(x0 - length, y, x0 - 1, y, GOLD if i % 2 == 0 else GOLD_L)

    # lightning bolt on the cover
    bolt = [
        "....OOOO",
        "...OGGGO",
        "...OGGO.",
        "..OGGGO.",
        "..OGGO..",
        ".OGGGOOO",
        ".OGGGGGO",
        "OOOOGGO.",
        "...OGO..",
        "..OGGO..",
        "..OGO...",
        ".OGO....",
        ".OO.....",
    ]
    bx, by = 14, 9
    for j, row in enumerate(bolt):
        for i, ch in enumerate(row):
            if ch == 'O':
                px[bx + i, by + j] = GOLD_D
            elif ch == 'G':
                px[bx + i, by + j] = GOLD_L if (i + j) % 5 == 0 else GOLD
    return im


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    big = draw().resize((512, 512), Image.NEAREST)
    for rel in ('common/src/main/resources/fastcraftbook.png', 'docs/images/icon.png'):
        path = os.path.join(root, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        big.save(path, optimize=True)
        print('wrote', rel)


if __name__ == '__main__':
    main()
