#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 run_output.txt 的真实测试输出渲染成终端窗口截图 PNG。

用法：python tests/m2_dispatch/make_screenshot.py
输出到 ../docs/report/m2-dispatch/m2_test_screenshot.png
"""
import os
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
RUN = HERE / "run_output.txt"
OUT = ROOT / "docs" / "report" / "m2-dispatch" / "m2_test_screenshot.png"

CONS = "C:\\Windows\\Fonts\\consola.ttf"
CONS_B = "C:\\Windows\\Fonts\\consolab.ttf"
CJK = "C:\\Windows\\Fonts\\msyh.ttc"

SIZE = 19
f_ascii = ImageFont.truetype(CONS, SIZE)
f_ascii_b = ImageFont.truetype(CONS_B, SIZE)
f_cjk = ImageFont.truetype(CJK, SIZE)

BG, TITLE_BG = (30, 30, 30), (45, 45, 48)
FG, GREEN, RED = (212, 212, 212), (106, 194, 106), (220, 90, 90)
YELLOW, CYAN, DIM = (220, 200, 110), (86, 182, 194), (140, 140, 140)

with open(RUN, encoding="utf-8") as fh:
    lines = fh.read().splitlines()

disp = [("$ java -ea -cp <out> M2Verification", CYAN), ("", FG)]
for ln in lines:
    if ln.startswith("RUN_EXIT"):
        disp.append((ln, YELLOW))
    elif ln.startswith("--- STDERR"):
        disp.append((ln, DIM))
    elif ln.startswith("PASS "):
        disp.append((ln, GREEN))
    elif ln.startswith("FAIL "):
        disp.append((ln, RED))
    elif "RESULT:" in ln:
        disp.append((ln, YELLOW))
    else:
        disp.append((ln, FG))

PAD_L, PAD_R, TITLE_H, LINE_H, BOTTOM = 24, 24, 46, 27, 26
TOP = TITLE_H + 18


def width_of(text):
    return sum((f_ascii if ord(c) < 128 else f_cjk).getlength(c) for c in text)


def draw_mixed(draw, x, y, text, ascii_font, color):
    for c in text:
        font = ascii_font if ord(c) < 128 else f_cjk
        draw.text((x, y), c, font=font, fill=color)
        x += font.getlength(c)
    return x


W = max(int(max(width_of(t) for t, _ in disp)), 700) + PAD_L + PAD_R
H = TOP + LINE_H * len(disp) + BOTTOM
img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
d.rectangle([0, 0, W, TITLE_H], fill=TITLE_BG)
for i, c in enumerate([(237, 106, 94), (245, 196, 70), (98, 195, 91)]):
    cx = 22 + i * 24
    d.ellipse([cx, 16, cx + 13, 29], fill=c)
d.text((W // 2 - 95, 12), "M2Verification - Terminal", font=f_ascii_b, fill=(190, 190, 190))
d.line([0, TITLE_H, W, TITLE_H], fill=(70, 70, 72), width=2)

y = TOP
for text, color in disp:
    draw_mixed(d, PAD_L, y, text, f_ascii_b if text.startswith("$") else f_ascii, color)
    y += LINE_H

OUT.parent.mkdir(parents=True, exist_ok=True)
img.save(OUT)
print("SAVED", OUT, img.size)
