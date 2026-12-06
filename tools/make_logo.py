"""The project's logo: the quest book, a tick on its brass plate, on a plain bright ground.

Drawn here pixel by pixel (32x32), then enlarged without smoothing: docs/listing/icon.png (512x512, for the project
page) and src/main/resources/nookquests.png (128x128, the mods list). One subject on a plain bright ground, so it
still reads at the size of a search result. Original pixel art; nothing is taken from the game or anywhere else.

Run from the repo root:  python tools/make_logo.py
"""
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]

GROUND = (126, 200, 216, 255)        # a clear light blue
OUTLINE = (30, 22, 18, 255)
COVER = (132, 84, 48, 255)
COVER_LIT = (160, 106, 62, 255)
COVER_DARK = (98, 60, 34, 255)
SPINE = (86, 52, 30, 255)
SPINE_DARK = (66, 40, 24, 255)
BRASS = (198, 158, 74, 255)
BRASS_LIT = (238, 208, 130, 255)
BRASS_DARK = (140, 104, 44, 255)
PAGE = (236, 228, 204, 255)
PAGE_SHADE = (190, 180, 154, 255)
PLATE = (58, 36, 24, 255)
TICK = (112, 196, 88, 255)
TICK_LIT = (176, 234, 140, 255)
TICK_DARK = (62, 128, 52, 255)
SHADOW = (98, 168, 186, 255)


def rect(img, x0, y0, x1, y1, color):
    """Both corners inside."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            img.putpixel((x, y), color)


def draw():
    img = Image.new("RGBA", (32, 32), GROUND)
    rect(img, 7, 29, 27, 29, SHADOW)                 # the book's shadow on the ground
    rect(img, 9, 30, 25, 30, SHADOW)

    # the pages: under the cover and at its right, as a thick book shows them
    rect(img, 6, 5, 27, 28, OUTLINE)
    rect(img, 7, 25, 26, 27, PAGE)
    rect(img, 7, 26, 26, 26, PAGE_SHADE)
    rect(img, 25, 6, 26, 27, PAGE)
    rect(img, 26, 6, 26, 27, PAGE_SHADE)

    # the cover
    rect(img, 4, 3, 24, 25, OUTLINE)
    rect(img, 5, 4, 23, 24, COVER)
    rect(img, 5, 4, 23, 4, COVER_LIT)                # light along the top
    rect(img, 9, 5, 9, 24, COVER_LIT)                # and beside the spine's groove
    rect(img, 5, 24, 23, 24, COVER_DARK)
    rect(img, 23, 5, 23, 24, COVER_DARK)

    # the spine, with its two brass bands
    rect(img, 5, 4, 7, 24, SPINE)
    rect(img, 8, 4, 8, 24, SPINE_DARK)
    for y in (7, 20):
        rect(img, 5, y, 7, y, BRASS_LIT)
        rect(img, 5, y + 1, 7, y + 1, BRASS_DARK)

    # brass corner pieces
    for x, y, dx, dy in ((23, 4, -1, 1), (23, 24, -1, -1)):
        for i in range(3):
            for j in range(3 - i):
                img.putpixel((x + dx * i, y + dy * j), BRASS if i + j else BRASS_LIT)

    # the brass plate, and the tick on it
    rect(img, 11, 8, 21, 19, BRASS_DARK)
    rect(img, 11, 8, 20, 18, BRASS_LIT)
    rect(img, 12, 9, 20, 18, BRASS)
    rect(img, 12, 9, 20, 18, BRASS)
    rect(img, 13, 10, 19, 17, PLATE)
    # two pixels thick: a short stroke down from the left to its foot, a long one up to the right
    stroke = [(13, 13), (14, 14), (15, 15), (16, 14), (17, 13), (18, 12), (19, 11)]
    for x, y in stroke:
        img.putpixel((x, y), TICK_LIT if x >= 16 else TICK)
        img.putpixel((x, y + 1), TICK_DARK if x == 15 else TICK)
    return img


def main():
    art = draw()
    listing = ROOT / "docs/listing"
    listing.mkdir(parents=True, exist_ok=True)
    art.resize((512, 512), Image.NEAREST).save(listing / "icon.png")
    art.resize((128, 128), Image.NEAREST).save(ROOT / "src/main/resources/nookquests.png")
    print("wrote docs/listing/icon.png (512x512) and src/main/resources/nookquests.png (128x128)")


if __name__ == "__main__":
    main()
