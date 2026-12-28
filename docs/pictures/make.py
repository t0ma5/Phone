"""Makes calls.png and pages.png for the README. Needs Pillow.

    python make.py <folder with the pictures of ReadmeTest> [folder to save them in]

The pages are from the real app, with made-up people and calls (the "reports" file of a build on GitHub).
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

here = Path(__file__).parent
shots = Path(sys.argv[1])
target = Path(sys.argv[2]) if len(sys.argv) > 2 else here
FONT = here.parent.parent / "app/src/main/res/font/montserrat_medium.ttf"


def screen(name):
    app = Image.open(shots / f"{name}.png").convert("RGB")
    # The places of the clock and of the line for going home
    whole = Image.new("RGB", (720, 1480 + 60 + 44), app.getpixel((2, 2)))
    whole.paste(app, (0, 60))
    return whole


SCALE = 2


def make(file, names):
    phones = [(name, screen(f"readme-{shot}")) for name, shot in names]
    page = Image.new("RGB", (1760 * SCALE, 1200 * SCALE), "#E3E4DF")
    width, frame = 452, 18
    height = round(width * phones[0][1].height / 720)
    places = [90 + 564 * at for at in range(3)]
    top = 78

    shadow = Image.new("L", page.size, 0)
    for x in places:
        ImageDraw.Draw(shadow).rounded_rectangle([v * SCALE for v in (x - frame, top + 14, x + width + frame, top + height + 2 * frame + 8)], 62 * SCALE, fill=70)
    page.paste("#000000", (0, 0), shadow.filter(ImageFilter.GaussianBlur(26 * SCALE)))

    font = ImageFont.truetype(str(FONT), 22 * SCALE)
    pen = ImageDraw.Draw(page)
    for x, (name, picture) in zip(places, phones):
        pen.rounded_rectangle([v * SCALE for v in (x - frame, top - frame, x + width + frame, top + height + frame)], 62 * SCALE, fill="#000000")
        size = (width * SCALE, height * SCALE)
        corners = Image.new("L", size, 0)
        ImageDraw.Draw(corners).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), 44 * SCALE, fill=255)
        page.paste(picture.resize(size, Image.LANCZOS), (x * SCALE, top * SCALE), corners)
        spacing = 0.12 * 22 * SCALE
        long = sum(pen.textlength(letter, font) + spacing for letter in name) - spacing
        at = (x + width / 2) * SCALE - long / 2
        for letter in name:
            pen.text((at, (top + height + frame + 26) * SCALE), letter, "#1A1A1A", font)
            at += pen.textlength(letter, font) + spacing

    page.resize((1760, 1200), Image.LANCZOS).save(target / f"{file}.png", optimize=True)


make("calls", [("INCOMING CALL", "ringing"), ("DURING A CALL", "talking"), ("ALL CALLS", "calls")])
make("pages", [("DIAL PAD", "dial"), ("ONE PERSON", "number"), ("SETTINGS, LIGHT THEME", "settings")])
