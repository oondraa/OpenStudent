"""The OpenŠtudent icon, concept K1 "Celý název" from the design (OpenŠtudent.html – logo a UI): "Open" over
"Študent" in the green accent, like OpenSIS's "Open / SIS". Default look: ink tile.

    python scripts/icons.py

Writes public/icon.svg + site/favicon.svg and the PNGs (rendered with headless Chrome, since the letters are text in
the system font, as in the design: SF on Apple devices, Segoe UI on Windows). src/web/appIcon.ts draws the same SVG
for the other looks.
"""
from __future__ import annotations

import os
import subprocess
import tempfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
CHROME = os.environ.get("CHROME", r"C:\Program Files\Google\Chrome\Application\chrome.exe")
ACCENT = "#00A36C"
FONT = "-apple-system, 'SF Pro Display', 'Segoe UI', Roboto, Helvetica, Arial, sans-serif"


def icon_svg(bg="#101012", open_="#F5F5F5", student=ACCENT, *, round_=True, inset=1.0, ring=None) -> str:
    """The design's 180 px tile, bottom-left: "Open" 42 px regular over "Študent" 32 px extra bold in the accent."""
    t = 90 * (1 - inset)
    rx = ' rx="40"' if round_ else ""
    edge = f'<rect x="0.75" y="0.75" width="178.5" height="178.5" rx="39.3" fill="none" stroke="{ring}" stroke-width="1.5"/>' if ring else ""
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 180 180">'
        f'<rect width="180" height="180"{rx} fill="{bg}"/>{edge}'
        f'<g transform="translate({t:.2f} {t:.2f}) scale({inset})" font-family="{FONT}">'
        f'<text x="26" y="106.6" font-size="42" font-weight="400" letter-spacing="-1" fill="{open_}">Open</text>'
        f'<text x="26" y="143.1" font-size="32" font-weight="800" letter-spacing="-0.8" fill="{student}">Študent</text>'
        f"</g></svg>"
    )


def rasterize(svg: str, size: int, out: Path):
    with tempfile.TemporaryDirectory() as d:
        src = Path(d) / "icon.svg"
        src.write_text(svg, encoding="utf-8")
        page = Path(d) / "page.html"
        page.write_text(f'<!doctype html><html><body style="margin:0;background:transparent"><img src="icon.svg" width="{size}" height="{size}" style="display:block"></body></html>', encoding="utf-8")
        shot = Path(d) / "shot.png"
        subprocess.run([CHROME, "--headless=new", f"--user-data-dir={d}/p", "--hide-scrollbars", "--allow-file-access-from-files",
                        "--default-background-color=00000000", "--window-size=600,600", "--force-device-scale-factor=1",
                        "--virtual-time-budget=2000", f"--screenshot={shot}", page.as_uri()], check=True, capture_output=True)
        Image.open(shot).crop((0, 0, size, size)).save(out, optimize=True)


def main():
    icon = icon_svg()
    for f in ("public/icon.svg", "site/favicon.svg"):
        (ROOT / f).write_text(icon, encoding="utf-8", newline="\n")
    full = icon_svg(round_=False)  # iOS and Android round the corners themselves
    rasterize(icon, 32, ROOT / "public/favicon-32.png")
    rasterize(icon, 192, ROOT / "public/icon-192.png")
    rasterize(icon, 512, ROOT / "public/icon-512.png")
    rasterize(full, 180, ROOT / "public/apple-touch-icon.png")
    rasterize(full, 180, ROOT / "site/og-icon.png")
    rasterize(icon_svg(round_=False, inset=0.78), 512, ROOT / "public/icon-maskable-512.png")
    print("icons written")


if __name__ == "__main__":
    main()
