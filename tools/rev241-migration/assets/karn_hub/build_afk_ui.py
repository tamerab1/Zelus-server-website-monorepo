"""The Karn AFK Sanctuary windows (user 2026-11-21): the AFK Shop 1194 re-uses the Five Seals Token Shop art (25314
window, 25315 cards, 25320/25321 Buy buttons, build_fs_shop.py); only its three category tabs are new, narrower than the
Token Shop's two so they fit left of the purse panel (x 300).
  25324 / 25325 / 25326 an AFK shop tab (92 x 22): idle / hover / selected
  25327 the AFK shop window, 25328 its card (116 x 100): the Token Shop's design in a brighter crimson (user 2026-11-21:
        "the shop interface is so much dark")
Usage: python build_afk_ui.py"""
import os
from PIL import Image
import build_bp2 as bp

TAB, TAB_H, TAB_ON = 25324, 25325, 25326
BG, CARD = 25327, 25328
W, H = 92, 22


def tab(sid, on=False, hover=False):
    if on:
        img = bp.plate(W, H, (150, 26, 38), (70, 10, 16), bp.GOLD, bp.GOLD_LT, r=5)
    else:
        img = bp.plate(W, H, (64, 16, 22) if hover else (42, 10, 15), (18, 5, 8), bp.GOLD if hover else bp.GOLD_DK,
                       (170, 120, 50) if hover else (110, 74, 30), r=5)
    bp.save(img.resize((W, H), Image.LANCZOS), sid)


def bright_shop():
    import build_fs_shop as fs
    fs.CRIMSON_TOP, fs.CRIMSON_BOT = (104, 34, 42), (62, 18, 24)
    fs.CRIMSON, fs.CRIMSON_DK = (200, 52, 64), (120, 30, 40)
    fs.PANEL, fs.WELL = (88, 30, 38), (54, 18, 24)
    fs.BG = BG
    real_panel = fs.panel
    fs.panel = lambda c, box, fill=None: real_panel(c, box, fill=(66, 22, 28))  # the card bay / purse / footer
    try:
        fs.background()
    finally:
        fs.panel = real_panel
    real_plate = bp.plate
    bp.plate = lambda w, h, top, bot, edge, edge2, r=4, shine=True: real_plate(w, h, (148, 52, 62), (96, 30, 38), edge, edge2, r, shine)
    try:
        fs.card(116, 100, CARD, 4, 36)
    finally:
        bp.plate = real_plate


if __name__ == "__main__":
    os.chdir(bp.HERE)
    bright_shop()
    tab(TAB)
    tab(TAB_H, hover=True)
    tab(TAB_ON, on=True)
    print("afk sanctuary art written")
