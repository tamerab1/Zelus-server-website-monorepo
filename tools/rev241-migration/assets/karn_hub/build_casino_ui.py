"""The Karn Casino house-game sprites (user 2026-11-29, Roat Pkz's Mines / Dice windows as the reference): drawn at 3x and
scaled down, <= 254 colours, on/off alpha (build_bp2.save), for cache stage 42.
  25340 gem (34 x 30)          a cut diamond, the safe tile
  25341 bomb (32 x 32)         a black round bomb with a lit fuse, a mine shown after the round
  25342 boom (36 x 34)         an orange / red burst, the mine that was hit
  25343 / 25344 green button (172 x 34): idle / hover   (Start / Cash out, Roll Dice!)
  25345 dice art (110 x 64)    two white dice, the Dice window's header
  25346 slider handle (14 x 26)
Usage: python build_casino_ui.py"""
import math
import os
from PIL import Image, ImageDraw, ImageFilter
import build_bp2 as bp

S = 3
GEM, BOMB, BOOM, GREEN, GREEN_H, DICE, HANDLE = 25340, 25341, 25342, 25343, 25344, 25345, 25346


def s(v):
    return int(round(v * S))


def gem():
    w, h = 34, 30
    img = Image.new("RGBA", (s(w), s(h)), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    top, mid, bot = s(3), s(11), s(28)
    l, r, cx = s(2), s(32), s(17)
    tl, tr = s(10), s(24)
    # facets: crown (light), girdle band, pavilion (darker)
    d.polygon([(l, mid), (tl, top), (tr, top), (r, mid)], fill=(150, 235, 255))
    d.polygon([(tl, top), (cx, mid), (tr, top)], fill=(205, 250, 255))
    d.polygon([(l, mid), (tl, top), (cx, mid)], fill=(120, 215, 250))
    d.polygon([(r, mid), (tr, top), (cx, mid)], fill=(95, 200, 245))
    d.polygon([(l, mid), (cx, bot), (cx, mid)], fill=(70, 180, 235))
    d.polygon([(r, mid), (cx, bot), (cx, mid)], fill=(40, 140, 210))
    d.line([(l, mid), (tl, top), (tr, top), (r, mid), (cx, bot), (l, mid)], fill=(20, 80, 140), width=s(1))
    d.line([(l, mid), (r, mid)], fill=(230, 255, 255), width=max(1, s(0.6)))
    d.ellipse((s(11), s(5), s(15), s(8)), fill=(255, 255, 255))
    return bp.save(img, GEM, (w, h))


def bomb():
    w, h = 32, 32
    img = Image.new("RGBA", (s(w), s(h)), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # body
    d.ellipse((s(3), s(8), s(27), s(31)), fill=(28, 28, 34), outline=(8, 8, 10), width=s(1))
    d.ellipse((s(7), s(12), s(14), s(18)), fill=(95, 95, 110))
    d.ellipse((s(8), s(13), s(11), s(15)), fill=(170, 170, 185))
    # cap + fuse
    d.rectangle((s(17), s(6), s(23), s(11)), fill=(70, 70, 80), outline=(10, 10, 12), width=s(1))
    d.line([(s(20), s(6)), (s(22), s(3)), (s(25), s(2))], fill=(150, 110, 60), width=s(1.4))
    # spark
    cx, cy = s(27), s(2.5)
    for a in range(0, 360, 45):
        rad = math.radians(a)
        d.line([(cx, cy), (cx + math.cos(rad) * s(4), cy + math.sin(rad) * s(4))], fill=(255, 200, 40), width=s(0.8))
    d.ellipse((cx - s(1.5), cy - s(1.5), cx + s(1.5), cy + s(1.5)), fill=(255, 255, 200))
    return bp.save(img, BOMB, (w, h))


def boom():
    w, h = 36, 34
    img = Image.new("RGBA", (s(w), s(h)), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = s(18), s(17)

    def star(rad_out, rad_in, n, col, rot=0.0):
        pts = []
        for i in range(n * 2):
            rr = rad_out if i % 2 == 0 else rad_in
            a = rot + math.pi * i / n
            pts.append((cx + math.cos(a) * rr, cy + math.sin(a) * rr))
        d.polygon(pts, fill=col)

    star(s(17), s(9), 11, (200, 30, 20))
    star(s(13), s(7), 11, (255, 110, 20), 0.2)
    star(s(9), s(4.5), 9, (255, 200, 40), 0.5)
    d.ellipse((cx - s(3), cy - s(3), cx + s(3), cy + s(3)), fill=(255, 250, 210))
    return bp.save(img, BOOM, (w, h))


def green(hover):
    w, h = 172, 34
    top, bot = ((70, 165, 70), (30, 105, 34)) if hover else ((52, 140, 52), (22, 88, 26))
    img = bp.plate(w, h, top, bot, (18, 60, 18), (120, 210, 110), r=4)
    return bp.save(img, GREEN_H if hover else GREEN, (w, h))


def die(d, x, y, size, pips, tilt):
    """a white die seen slightly from above: top face, front face, pips on the front"""
    t = size * 0.28
    front = [(x, y + t), (x + size, y + t + tilt), (x + size, y + t + size + tilt), (x, y + t + size)]
    topf = [(x, y + t), (x + t, y), (x + size + t, y + tilt), (x + size, y + t + tilt)]
    side = [(x + size, y + t + tilt), (x + size + t, y + tilt), (x + size + t, y + size + tilt), (x + size, y + t + size + tilt)]
    d.polygon(topf, fill=(250, 250, 250), outline=(120, 120, 130))
    d.polygon(side, fill=(200, 200, 210), outline=(120, 120, 130))
    d.polygon(front, fill=(235, 235, 240), outline=(110, 110, 120))
    spots = {1: [(.5, .5)], 2: [(.25, .25), (.75, .75)], 3: [(.25, .25), (.5, .5), (.75, .75)],
             4: [(.25, .25), (.75, .25), (.25, .75), (.75, .75)], 5: [(.25, .25), (.75, .25), (.5, .5), (.25, .75), (.75, .75)],
             6: [(.25, .22), (.75, .22), (.25, .5), (.75, .5), (.25, .78), (.75, .78)]}[pips]
    r = size * 0.09
    for fx, fy in spots:
        px = x + fx * size
        py = y + t + fy * size + tilt * fx
        d.ellipse((px - r, py - r, px + r, py + r), fill=(20, 20, 24))


def dice_art():
    w, h = 110, 64
    img = Image.new("RGBA", (s(w), s(h)), (0, 0, 0, 0))
    shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).ellipse((s(8), s(54), s(102), s(63)), fill=(0, 0, 0, 150))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(s(2))))
    d = ImageDraw.Draw(img)
    die(d, s(6), s(12), s(38), 5, s(4))
    die(d, s(56), s(6), s(38), 3, s(-3))
    return bp.save(img, DICE, (w, h))


def handle():
    w, h = 14, 26
    img = bp.plate(w, h, (110, 100, 88), (60, 54, 46), (24, 20, 16), (170, 160, 140), r=3)
    d = ImageDraw.Draw(img)
    for i in range(3):
        x = s(4 + i * 3)
        d.line([(x, s(8)), (x, s(18))], fill=(30, 26, 22), width=s(1))
    return bp.save(img, HANDLE, (w, h))


if __name__ == "__main__":
    os.chdir(bp.HERE)
    gem()
    bomb()
    boom()
    green(False)
    green(True)
    dice_art()
    handle()
    print("casino sprites written: 25340-25346")
