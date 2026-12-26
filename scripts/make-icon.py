"""Generates the Android launcher icon from icon_source/logo.jpg.

The logo has a full-bleed dark background, so it is split into:
  - background: a solid color sampled from the logo's corners;
  - foreground: the logo, scaled down so the controller fits inside the adaptive icon's safe zone,
    with edges faded out so it blends into the background;
  - monochrome: a white silhouette of the parts that differ from the background (Android 13+ themed icons).

Usage (needs Pillow):  python -P scripts/make-icon.py [--preview out.png]
"""
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "icon_source" / "logo.jpg"
RES = ROOT / "app" / "src" / "main" / "res"
DENSITIES = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
WORK = 1024  # working canvas size (108 dp)
LOGO_SCALE = 0.74  # logo side relative to the canvas
LOGO_SHIFT_Y = 0.02  # moves the logo down a little: the controller sits below the logo's center


def background_color(logo: Image.Image) -> tuple:
    w, h = logo.size
    pts = [(4, 4), (w - 5, 4), (4, h - 5), (w - 5, h - 5)]
    px = [logo.getpixel(p) for p in pts]
    return tuple(sum(c[i] for c in px) // len(px) for i in range(3))


def foreground(logo: Image.Image) -> Image.Image:
    side = int(WORK * LOGO_SCALE)
    scaled = logo.resize((side, side), Image.LANCZOS).convert("RGBA")
    # Radial fade: opaque in the middle, transparent at the edges of the logo.
    fade = Image.new("L", (side, side), 0)
    inset = int(side * 0.04)
    ImageDraw.Draw(fade).rounded_rectangle((inset, inset, side - inset, side - inset), radius=side // 5, fill=255)
    fade = fade.filter(ImageFilter.GaussianBlur(side * 0.03))
    scaled.putalpha(fade)
    canvas = Image.new("RGBA", (WORK, WORK), (0, 0, 0, 0))
    offset = ((WORK - side) // 2, (WORK - side) // 2 + int(WORK * LOGO_SHIFT_Y))
    canvas.alpha_composite(scaled, offset)
    return canvas


def monochrome(logo: Image.Image, bg: tuple) -> Image.Image:
    side = int(WORK * LOGO_SCALE)
    scaled = logo.resize((side, side), Image.LANCZOS)
    # Themed icons only use the alpha channel: brightness becomes opacity, so the gold coin is solid,
    # the dark "RT" letters stay see-through and the controller body is half visible.
    base = sum(bg) / 3
    mask = scaled.convert("L").point(lambda v: max(0, min(255, int((v - base - 6) * 2.6))))
    out = Image.new("RGBA", (WORK, WORK), (0, 0, 0, 0))
    white = Image.new("RGBA", scaled.size, (255, 255, 255, 255))
    offset = ((WORK - side) // 2, (WORK - side) // 2 + int(WORK * LOGO_SHIFT_Y))
    out.paste(white, offset, mask)
    return out


def save_densities(img: Image.Image, name: str) -> None:
    for density, px in DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        img.resize((px, px), Image.LANCZOS).save(folder / f"{name}.png", optimize=True)


def preview(fg: Image.Image, mono: Image.Image, bg: tuple, out: Path) -> None:
    """Shows the icon as launchers crop it: circle, squircle, rounded square, plus the themed version."""
    size = 256
    full = Image.new("RGBA", (WORK, WORK), bg + (255,))
    full.alpha_composite(fg)
    # Launchers show the central 72/108 of the layers.
    crop = int(WORK * 18 / 108)
    visible = full.crop((crop, crop, WORK - crop, WORK - crop)).resize((size, size), Image.LANCZOS)
    themed = Image.new("RGBA", (WORK, WORK), (40, 52, 70, 255))
    tint = Image.new("RGBA", (WORK, WORK), (190, 215, 255, 255))
    themed.paste(tint, (0, 0), mono)
    themed = themed.crop((crop, crop, WORK - crop, WORK - crop)).resize((size, size), Image.LANCZOS)

    def masked(img, shape):
        m = Image.new("L", (size, size), 0)
        d = ImageDraw.Draw(m)
        if shape == "circle":
            d.ellipse((0, 0, size - 1, size - 1), fill=255)
        elif shape == "squircle":
            d.rounded_rectangle((0, 0, size - 1, size - 1), radius=size // 3, fill=255)
        else:
            d.rounded_rectangle((0, 0, size - 1, size - 1), radius=size // 8, fill=255)
        o = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        o.paste(img, (0, 0), m)
        return o

    tiles = [masked(visible, "circle"), masked(visible, "squircle"), masked(visible, "square"), masked(themed, "circle")]
    sheet = Image.new("RGBA", (len(tiles) * (size + 32) + 32, size + 64), (235, 235, 240, 255))
    for i, t in enumerate(tiles):
        sheet.alpha_composite(t, (32 + i * (size + 32), 32))
    sheet.save(out)


def main() -> None:
    logo = Image.open(SOURCE).convert("RGB")
    bg = background_color(logo)
    fg = foreground(logo)
    mono = monochrome(logo, bg)
    if "--preview" in sys.argv:
        preview(fg, mono, bg, Path(sys.argv[sys.argv.index("--preview") + 1]))
        print("background color: #%02X%02X%02X" % bg)
        return
    save_densities(fg, "ic_launcher_foreground")
    save_densities(mono, "ic_launcher_monochrome")
    print("#%02X%02X%02X" % bg)


if __name__ == "__main__":
    main()
