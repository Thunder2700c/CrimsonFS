#!/usr/bin/env python3
"""
Generate Android launcher icons (legacy, round, adaptive foreground/background,
monochrome themed icon, and Android 12+ splash icon) from design/crimsonfs_logo.png.

Intended to run locally (if Pillow is installed) or inside GitHub Actions CI.
Usage:
    python3 tools/generate_icons.py \
        --input design/crimsonfs_logo.png \
        --res android-app/app/src/main/res \
        --bg "#0B0B0F"
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

DENSITIES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}

ADAPTIVE_CANVAS = {
    "mipmap-mdpi": 108,
    "mipmap-hdpi": 162,
    "mipmap-xhdpi": 216,
    "mipmap-xxhdpi": 324,
    "mipmap-xxxhdpi": 432,
}


def parse_hex_rgb(value: str) -> tuple[int, int, int, int]:
    h = value.strip().lstrip("#")
    if len(h) != 6:
        raise ValueError(f"Expected #RRGGBB color, got: {value}")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def center_fit(img, canvas_size: int, fill_ratio: float, bg_rgba: tuple[int, int, int, int]):
    from PIL import Image

    canvas = Image.new("RGBA", (canvas_size, canvas_size), bg_rgba)
    target = max(1, int(round(canvas_size * fill_ratio)))
    scaled = img.copy()
    scaled.thumbnail((target, target), Image.Resampling.LANCZOS)
    x = (canvas_size - scaled.width) // 2
    y = (canvas_size - scaled.height) // 2
    canvas.alpha_composite(scaled, (x, y))
    return canvas


def make_round(img):
    from PIL import Image, ImageDraw

    mask = Image.new("L", img.size, 0)
    draw = ImageDraw.Draw(mask)
    draw.ellipse((0, 0, img.width - 1, img.height - 1), fill=255)
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def make_monochrome(img, threshold: int = 40):
    """Create a clean single-color alpha mask suitable for Android 13-16 themed icons."""
    from PIL import Image

    rgba = img.convert("RGBA")
    pixels = rgba.get_flattened_data() if hasattr(rgba, "get_flattened_data") else rgba.getdata()
    out_pixels = []
    for r, g, b, a in pixels:
        luma = int(0.299 * r + 0.587 * g + 0.114 * b)
        if a > threshold and luma > 20:
            out_pixels.append((255, 255, 255, a))
        else:
            out_pixels.append((255, 255, 255, 0))
    mono = Image.new("RGBA", rgba.size, (0, 0, 0, 0))
    mono.putdata(out_pixels)
    return mono


def write_adaptive_xml(res_dir: Path, bg_hex: str) -> None:
    anydpi = res_dir / "mipmap-anydpi-v26"
    anydpi.mkdir(parents=True, exist_ok=True)
    values = res_dir / "values"
    values.mkdir(parents=True, exist_ok=True)

    (values / "ic_launcher_background.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n'
        f'<resources>\n'
        f'    <color name="ic_launcher_background">{bg_hex.upper()}</color>\n'
        f'</resources>\n',
        encoding="utf-8",
    )

    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@color/ic_launcher_background" />\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />\n'
        '</adaptive-icon>\n'
    )
    (anydpi / "ic_launcher.xml").write_text(xml, encoding="utf-8")
    (anydpi / "ic_launcher_round.xml").write_text(xml, encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate CrimsonFS Android icon assets.")
    parser.add_argument("--input", type=Path, default=Path("design/crimsonfs_logo.png"))
    parser.add_argument("--res", type=Path, default=Path("android-app/app/src/main/res"))
    parser.add_argument("--bg", type=str, default="#0B0B0F")
    args = parser.parse_args()

    try:
        from PIL import Image
    except ImportError:
        print(
            "Pillow is required to rasterize icons (install in CI via `pip install pillow`).",
            file=sys.stderr,
        )
        return 2

    if not args.input.is_file():
        print(f"Master logo not found: {args.input}", file=sys.stderr)
        return 1

    bg_rgba = parse_hex_rgb(args.bg)
    transparent = (0, 0, 0, 0)
    src = Image.open(args.input).convert("RGBA")
    mono_src = make_monochrome(src)

    for folder, size in DENSITIES.items():
        out_dir = args.res / folder
        out_dir.mkdir(parents=True, exist_ok=True)
        legacy = center_fit(src, size, 0.78, bg_rgba)
        legacy.save(out_dir / "ic_launcher.png", "PNG")
        make_round(legacy).save(out_dir / "ic_launcher_round.png", "PNG")

    for folder, size in ADAPTIVE_CANVAS.items():
        out_dir = args.res / folder
        out_dir.mkdir(parents=True, exist_ok=True)
        # Keep artwork inside the 66% Android adaptive safe zone.
        center_fit(src, size, 0.62, transparent).save(
            out_dir / "ic_launcher_foreground.png", "PNG"
        )
        center_fit(mono_src, size, 0.58, transparent).save(
            out_dir / "ic_launcher_monochrome.png", "PNG"
        )

    drawable_dir = args.res / "drawable-nodpi"
    drawable_dir.mkdir(parents=True, exist_ok=True)
    # Android 12+ Splash Screen icon (288x288 canvas with 192px inner safe zone).
    center_fit(src, 288, 0.62, transparent).save(
        drawable_dir / "ic_splash_logo.png", "PNG"
    )

    write_adaptive_xml(args.res, args.bg)
    print(f"Generated Android icon set from {args.input} into {args.res}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
