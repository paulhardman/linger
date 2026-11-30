"""Draw the Play Store feature graphic (1024 x 500) and hi-res icon (512 x 512).

    python android/tools/make_feature_graphic.py

Writes android/PlayStore/feature-graphic.png and android/PlayStore/icon-512.png.
Same gradient and waveform bars as tools/make_icons.py. Needs Pillow and macOS fonts.
"""
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "PlayStore")
W, H, SS = 1024, 500, 3  # supersample, then downscale for smooth edges

BARS = [(113, 129, 213, 298), (146, 162, 177, 334), (180, 196, 134, 377), (214, 230, 170, 341),
        (248, 264, 113, 398), (281, 297, 156, 355), (315, 331, 192, 320), (349, 365, 149, 363),
        (383, 398, 206, 305)]
STOPS = [(0, (0x36, 0xc6, 0xff)), (0.5, (0x3b, 0x6c, 0xff)), (1, (0x6a, 0x4d, 0xff))]
TITLE_FONT = "/System/Library/Fonts/Supplemental/Arial Rounded Bold.ttf"
BODY_FONT = "/System/Library/Fonts/Supplemental/Arial Bold.ttf"


def color(t):
    for (t0, c0), (t1, c1) in zip(STOPS, STOPS[1:]):
        if t <= t1:
            f = (t - t0) / (t1 - t0)
            return tuple(round(a + (b - a) * f) for a, b in zip(c0, c1))


def gradient(w, h):
    """Diagonal gradient, top-left to bottom-right."""
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        for x in range(w):
            px[x, y] = color((x / w + y / h) / 2)
    return img


def draw_bars(draw, left, top, size):
    k = size / 512
    for x0, x1, y0, y1 in BARS:
        w = (x1 - x0 + 1) * k
        draw.rounded_rectangle([left + x0 * k, top + y0 * k, left + (x1 + 1) * k, top + (y1 + 1) * k],
                               radius=w / 2, fill="white")


os.makedirs(OUT, exist_ok=True)

# Feature graphic: big waveform on the left, name and tagline on the right.
img = gradient(W * SS, H * SS)
draw = ImageDraw.Draw(img)
draw_bars(draw, 10 * SS, (H * SS - 460 * SS) // 2, 460 * SS)
title = ImageFont.truetype(TITLE_FONT, 112 * SS)
body = ImageFont.truetype(BODY_FONT, 31 * SS)
x = 450 * SS
draw.text((x, 145 * SS), "Linger", font=title, fill="white")
for i, line in enumerate(["Slow down or speed up audio", "without changing the pitch."]):
    draw.text((x + 4 * SS, (285 + i * 42) * SS), line, font=body, fill=(255, 255, 255, 235))
img.resize((W, H), Image.LANCZOS).save(os.path.join(OUT, "feature-graphic.png"))
print("wrote feature-graphic.png")

# Hi-res icon: Play applies its own rounded mask, so this is a full square.
icon = gradient(512 * SS, 512 * SS)
draw_bars(ImageDraw.Draw(icon), 0, 0, 512 * SS)
icon.resize((512, 512), Image.LANCZOS).save(os.path.join(OUT, "icon-512.png"))
print("wrote icon-512.png")
