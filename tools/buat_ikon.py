#!/usr/bin/env python3
"""Ikon SatuLayar HP: tile kuning huruf SL hitam, senada ikon desktop."""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
YELLOW = (255, 212, 0, 255)
BLACK = (16, 20, 24, 255)


def tile(size, rounded=True):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if rounded:
        d.rounded_rectangle([0, 0, size - 1, size - 1], radius=int(size * 0.22), fill=YELLOW)
    else:
        d.rectangle([0, 0, size, size], fill=YELLOW)
    font = ImageFont.truetype(FONT, int(size * 0.46))
    d.text((size / 2, size / 2), "SL", font=font, fill=BLACK, anchor="mm")
    return img


def foreground(size):
    # Lapisan depan ikon adaptif: latar kuning dari XML, SL di zona aman tengah.
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    font = ImageFont.truetype(FONT, int(size * 0.34))
    d.text((size / 2, size / 2), "SL", font=font, fill=BLACK, anchor="mm")
    return img


DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, size in DENSITIES.items():
    folder = os.path.join(ROOT, f"mipmap-{name}")
    os.makedirs(folder, exist_ok=True)
    tile(size).save(os.path.join(folder, "ic_launcher.png"))
    tile(size).save(os.path.join(folder, "ic_launcher_round.png"))
    foreground(size * 2).save(os.path.join(folder, "ic_launcher_foreground.png"))
    print(name, size)
print("ikon selesai")
