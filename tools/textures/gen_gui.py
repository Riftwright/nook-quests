"""The quest book's textures: the steel its panels are cut from, and its small signs.

- textures/gui/steel.png: 64x64, tiles. Dark blue-gray steel with a faint brushed grain running across - the steel of
  Nookworks' machine screens, drawn here anew (this mod stands alone and shares no file with it). Low in contrast on
  purpose: text and icons sit on it.
- textures/gui/icons.png: 112x16, seven cells of 16x16, each sign in its cell's top left corner:
  0 a tick in a green disc (9x9: a quest done), 1 a mark in a brass disc (9x9: a reward waiting), 2 a padlock (9x9: not
  open yet), 3 an empty box and 4 a ticked one (10x10: a task), 5 a book (16x16: the inventory button), 6 a cross (9x9:
  close).
- textures/gui/glow.png: 64x64, a soft round light, tinted where it is drawn: the settings screen's bulbs.

Original pixel art. Run from the repo root:  python tools/textures/gen_gui.py
"""
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/nookquests/textures/gui"

STEEL = (59, 64, 72)


def steel():
    """Brushed steel: each row of the grain a shade off its neighbors in long runs, the odd scratch lighter, and
    broad faint lumps of light and shade under it all."""
    rng = random.Random(41)
    # lumps: a coarse grid of small offsets, smoothed, wrapping at the edges so the tile joins itself
    coarse = [[rng.choice((-2, -1, -1, 0, 0, 0, 1, 1, 2)) for _ in range(8)] for _ in range(8)]

    def lump(x, y):
        fx, fy = x / 8.0, y / 8.0
        x0, y0 = int(fx) % 8, int(fy) % 8
        x1, y1 = (x0 + 1) % 8, (y0 + 1) % 8
        tx, ty = fx - int(fx), fy - int(fy)
        top = coarse[y0][x0] * (1 - tx) + coarse[y0][x1] * tx
        bottom = coarse[y1][x0] * (1 - tx) + coarse[y1][x1] * tx
        return top * (1 - ty) + bottom * ty

    img = Image.new("RGBA", (64, 64), STEEL + (255,))
    for y in range(64):
        x = 0
        while x < 64:
            run = rng.randint(6, 22)
            shade = rng.choice((-3, -2, -1, 0, 0, 0, 1, 2))
            for i in range(run):
                px = (x + i) % 64
                offset = shade + round(lump(px, y))
                img.putpixel((px, y), tuple(max(0, min(255, v + offset)) for v in STEEL) + (255,))
            x += run
    for _ in range(9):  # scratches, a few pixels long, all running with the grain
        y = rng.randrange(64)
        x = rng.randrange(64)
        for i in range(rng.randint(3, 7)):
            img.putpixel(((x + i) % 64, y), tuple(min(255, v + 7) for v in STEEL) + (255,))
    return img


PALETTE = {
    ".": (0, 0, 0, 0),
    "#": (16, 17, 20, 255),      # outline
    "g": (74, 158, 62, 255),     # green
    "G": (48, 112, 44, 255),     # green, shaded
    "w": (240, 244, 236, 255),   # white
    "y": (226, 194, 122, 255),   # brass, lit
    "Y": (176, 138, 62, 255),    # brass
    "k": (30, 26, 16, 255),      # the mark on brass
    "s": (138, 146, 158, 255),   # steel, light
    "S": (92, 99, 110, 255),     # steel
    "d": (27, 29, 33, 255),      # a box's shaded edge
    "l": (90, 97, 107, 255),     # a box's lit edge
    "K": (21, 23, 27, 255),      # a box's well
    "b": (86, 52, 30, 255),      # book cover, shaded
    "B": (124, 78, 44, 255),     # book cover
    "p": (226, 218, 196, 255),   # pages
    "P": (176, 166, 142, 255),   # pages, shaded
    "x": (230, 224, 206, 255),   # the cross
}

TICK = [
    "..#####..",
    ".#ggggg#.",
    "#ggggggw#",
    "#gggggww#",
    "#wgggwwG#",
    "#wwgwwGG#",
    "#GwwwGGG#",
    ".#GwGGG#.",
    "..#####..",
]
WAITING = [
    "..#####..",
    ".#yyyyy#.",
    "#yyykyyY#",
    "#yyykyyY#",
    "#yyykyYY#",
    "#yyyyyYY#",
    "#yYYkYYY#",
    ".#YYYYY#.",
    "..#####..",
]
LOCK = [
    "...###...",
    "..#sss#..",
    ".#s###s#.",
    ".#s#.#s#.",
    "#########",
    "#sssssSS#",
    "#ss#sSSS#",
    "#sS#SSSS#",
    "#########",
]
BOX = [
    "dddddddddd",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dKKKKKKKKl",
    "dlllllllll",
]
BOX_TICKED = [
    "dddddddddd",
    "dKKKKKKKKl",
    "dKKKKKKggl",
    "dKKKKKggKl",
    "dgKKKggKKl",
    "dggKggKKKl",
    "dKgggKKKKl",
    "dKKgKKKKKl",
    "dKKKKKKKKl",
    "dlllllllll",
]
BOOK = [
    "................",
    "..############..",
    ".#BBBBBBBBBBBb#.",
    ".#BBBBBBBBBBBb#.",
    ".#BByyyyyyBBBb#.",
    ".#BByBBBByBBBb#.",
    ".#BByByyByBBBb#.",
    ".#BByBBBByBBBb#.",
    ".#BByyyyyyBBBb#.",
    ".#BBBBBBBBBBBb#.",
    ".#BBBBBBBBBBBb#.",
    ".#bbbbbbbbbbbb#.",
    ".#pppppppppppP#.",
    ".#PPPPPPPPPPPP#.",
    "..############..",
    "................",
]
CROSS = [  # outlined, as the tick is: on a dark node or a light page alike it reads
    ".##...##.",
    "#xx#.#xx#",
    "#xxx#xxx#",
    ".#xxxxx#.",
    "..#xxx#..",
    ".#xxxxx#.",
    "#xxx#xxx#",
    "#xx#.#xx#",
    ".##...##.",
]
CELLS = [TICK, WAITING, LOCK, BOX, BOX_TICKED, BOOK, CROSS]


def icons():
    img = Image.new("RGBA", (16 * len(CELLS), 16), (0, 0, 0, 0))
    for cell, rows in enumerate(CELLS):
        for y, row in enumerate(rows):
            for x, key in enumerate(row):
                img.putpixel((cell * 16 + x, y), PALETTE[key])
    return img


def glow():
    """textures/gui/glow.png: a soft round light, white, 64x64 (tinted where it is drawn): the settings screen's bulbs."""
    size = 64
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for y in range(size):
        for x in range(size):
            r = (((x + 0.5) / size * 2 - 1) ** 2 + ((y + 0.5) / size * 2 - 1) ** 2) ** 0.5
            if r < 1:
                img.putpixel((x, y), (255, 255, 255, round(255 * (1 - r) ** 2.2)))
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    steel().save(OUT / "steel.png")
    icons().save(OUT / "icons.png")
    glow().save(OUT / "glow.png")
    print("wrote the quest book's steel and its signs")


if __name__ == "__main__":
    main()
