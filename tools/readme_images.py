#!/usr/bin/env python3
"""Builds the README's pictures from the reference screenshots in app/src/test/screenshots,
which show a fictional sample edition:

    docs/icon.png          the launcher icon as a rounded square
    docs/hero.png          four phones on a dark ground
    docs/screenshots/*.png the screenshot table

    python3 tools/readme_images.py

Needs fontTools and Pillow, and rsvg-convert for the icon. Re-record the screenshots first
(./gradlew recordRoborazziDebug) if the UI has changed.
"""
import subprocess
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

from make_icon import INK, PAPER, letter_path, rules

ROOT = Path(__file__).resolve().parent.parent
SHOTS = ROOT / "app/src/test/screenshots"
DOCS = ROOT / "docs"

HERO = ["03_page3", "05_turning", "15_reader_night", "04_end"]
TABLE = ["01_front", "09_fold_middle", "04_end", "14_reader", "07_night", "12_page_feeds"]


def icon() -> None:
    letter, top, bottom = letter_path()
    ink, paper = "#" + INK[3:], "#" + PAPER[3:]
    # A launcher shows the middle 72 of the icon's 108 units.
    svg = (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72">'
        f'<rect x="18" y="18" width="72" height="72" rx="16" fill="{paper}"/>'
        f'<path fill="{ink}" d="{letter}"/><path fill="{ink}" d="{rules(top, bottom)}"/></svg>'
    )
    with tempfile.NamedTemporaryFile("w", suffix=".svg") as f:
        f.write(svg)
        f.flush()
        subprocess.run(["rsvg-convert", "-w", "512", "-h", "512", f.name, "-o", str(DOCS / "icon.png")], check=True)


def rounded(size: tuple[int, int], radius: int) -> Image.Image:
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius, fill=255)
    return mask


def hero() -> None:
    w, h = 2460, 1360
    ground = Image.new("RGB", (w, h), (16, 14, 12))
    # A warm glow from the top, the colour of the paper under a lamp.
    glow = Image.new("L", (w, h), 0)
    ImageDraw.Draw(glow).ellipse((w // 2 - 1100, -700, w // 2 + 1100, 520), fill=120)
    glow = glow.filter(ImageFilter.GaussianBlur(220))
    ground.paste(Image.new("RGB", (w, h), (122, 96, 58)), (0, 0), glow)

    screen_w = 532
    bezel = 10
    margin, gap = 82, 30
    phone_w = screen_w + 2 * bezel
    for i, name in enumerate(HERO):
        shot = Image.open(SHOTS / f"{name}.png").convert("RGB")
        screen_h = round(shot.height * screen_w / shot.width)
        shot = shot.resize((screen_w, screen_h), Image.LANCZOS)
        phone_h = screen_h + 2 * bezel
        x = margin + i * (phone_w + gap)
        y = 104 if i % 2 == 0 else 150

        shadow = Image.new("L", (w, h), 0)
        ImageDraw.Draw(shadow).rounded_rectangle((x + 6, y + 24, x + phone_w + 6, y + phone_h + 24), 58, fill=150)
        ground.paste((0, 0, 0), (0, 0), shadow.filter(ImageFilter.GaussianBlur(28)))

        body = Image.new("RGB", (phone_w, phone_h), (26, 25, 23))
        ImageDraw.Draw(body).rounded_rectangle((0, 0, phone_w - 1, phone_h - 1), 58, outline=(70, 66, 60), width=3)
        body.paste(shot, (bezel, bezel), rounded(shot.size, 48))
        ground.paste(body, (x, y), rounded(body.size, 58))
    ground.save(DOCS / "hero.png", optimize=True)


def screenshots() -> None:
    out = DOCS / "screenshots"
    out.mkdir(exist_ok=True)
    for name in TABLE:
        shot = Image.open(SHOTS / f"{name}.png").convert("RGB")
        shot.resize((540, round(shot.height * 540 / shot.width)), Image.LANCZOS).save(out / f"{name}.png", optimize=True)


if __name__ == "__main__":
    DOCS.mkdir(exist_ok=True)
    icon()
    hero()
    screenshots()
