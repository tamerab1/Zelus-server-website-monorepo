"""The AFK Partyhat's texture (user 2026-11-28: "an Afk Partyhat, with unique colors and texture").

A seamless 128 x 128 night sky for the "dreaming while AFK" theme: midnight indigo with two flowing aurora ribbons
(violet -> magenta and teal), soft nebula glow and gold four-point sparkle stars. Every term is periodic in 128 so the
texture tiles (the partyhat textures scroll: texture record 01 01 02). Writes png/25333.png and textures.txt
("texture sprite avgHsl") for PatchAfkPartyhat. Deterministic: run it again for the same bytes.
"""
import colorsys
import math
import os
import random

from PIL import Image

N = 128
TAU = 2 * math.pi
here = os.path.dirname(os.path.abspath(__file__))


def mix(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def band(v, centre, width):
    d = (v - centre + 0.5) % 1.0 - 0.5
    return math.exp(-(d / width) ** 2)


MIDNIGHT = (14, 10, 38)
INDIGO = (40, 22, 92)
VIOLET = (142, 60, 226)
MAGENTA = (236, 72, 190)
TEAL = (52, 226, 204)
GOLD = (255, 214, 96)

img = Image.new("RGB", (N, N))
px = img.load()
for y in range(N):
    for x in range(N):
        u, v = x / N, y / N
        # base: midnight -> indigo nebula, periodic
        neb = 0.5 + 0.25 * math.sin(TAU * (u + 2 * v)) + 0.25 * math.cos(TAU * (2 * u - v))
        c = mix(MIDNIGHT, INDIGO, neb)
        # ribbon 1 (violet -> magenta) flows diagonally with a wave
        w1 = v + 0.08 * math.sin(TAU * 2 * u) + u
        r1 = band(w1, 0.25, 0.09)
        c = mix(c, mix(VIOLET, MAGENTA, 0.5 + 0.5 * math.sin(TAU * u)), r1 * 0.9)
        # ribbon 2 (teal), the other diagonal phase
        w2 = v - 0.06 * math.sin(TAU * 3 * u + 1.0) + u
        r2 = band(w2, 0.72, 0.06)
        c = mix(c, TEAL, r2 * 0.85)
        px[x, y] = tuple(int(max(0, min(255, round(k)))) for k in c)

# gold sparkle stars (wrapped so the edges tile)
rng = random.Random(1128)
for _ in range(14):
    sx, sy, size = rng.randrange(N), rng.randrange(N), rng.choice((1, 2, 2, 3))
    for d in range(-size - 1, size + 2):
        for dx, dy in ((d, 0), (0, d)):
            fall = 1 - abs(d) / (size + 2)
            x, y = (sx + dx) % N, (sy + dy) % N
            px[x, y] = tuple(int(round(px[x, y][i] + (GOLD[i] - px[x, y][i]) * fall)) for i in range(3))
    px[sx, sy] = (255, 246, 214)

# cache sprites are palette images: at most 255 colours, and 0 (pure black) is transparent
img = img.quantize(colors=255, method=Image.Quantize.MEDIANCUT).convert("RGB")
px = img.load()
for y in range(N):
    for x in range(N):
        if px[x, y] == (0, 0, 0):
            px[x, y] = (1, 1, 1)

os.makedirs(os.path.join(here, "png"), exist_ok=True)
img.save(os.path.join(here, "png", "25333.png"))
img.resize((512, 512), Image.NEAREST).save(os.path.join(here, "afk_partyhat_tex_4x.png"))

# average colour as the client's 16-bit HSL (6 hue / 3 sat / 7 light bits)
r = sum(img.getpixel((x, y))[0] for x in range(N) for y in range(N)) / N / N
g = sum(img.getpixel((x, y))[1] for x in range(N) for y in range(N)) / N / N
b = sum(img.getpixel((x, y))[2] for x in range(N) for y in range(N)) / N / N
h, l, s = colorsys.rgb_to_hls(r / 255, g / 255, b / 255)
hsl = (int(h * 64) & 63) << 10 | (min(7, int(s * 8)) << 7) | min(127, int(l * 128))
with open(os.path.join(here, "textures.txt"), "w") as f:
    f.write("278 25333 %d\n" % hsl)
print("texture 278 sprite 25333 avg rgb %.0f,%.0f,%.0f hsl %d" % (r, g, b, hsl))
