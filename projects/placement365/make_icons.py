#!/usr/bin/env python3
"""Draw the app icons with no image library — a 5x7 font, a gradient and a zlib PNG writer.

    python3 projects/placement365/make_icons.py

Writes icons/icon-192.png, icon-512.png, icon-maskable-512.png and apple-touch-icon.png.
The digits are the same bit patterns as the 5x7 font in projects/prism, so the icon and the app
share a typeface.
"""

from __future__ import annotations

import pathlib
import struct
import zlib

ROOT = pathlib.Path(__file__).resolve().parent
ICONS = ROOT / "icons"

# 5 columns x 7 rows, low 5 bits per row, bit 4 = leftmost column (same table as Glyphs.java)
DIGITS = {
    "3": (0b11111, 0b00010, 0b00100, 0b00010, 0b00001, 0b10001, 0b01110),
    "5": (0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110),
    "6": (0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110),
}

BG_TOP = (0x1A, 0x28, 0x48)      # a touch lighter than the app background
BG_BOTTOM = (0x0C, 0x12, 0x24)
INK = (0xF3, 0xF7, 0xFF)
ACCENT = (0x3B, 0x82, 0xF6)      # the blue from the app
TRACK = (0x24, 0x32, 0x53)


def blend(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


def write_png(path: pathlib.Path, pixels: list[list[tuple[int, int, int, int]]]) -> None:
    height = len(pixels)
    width = len(pixels[0])
    raw = bytearray()
    for row in pixels:
        raw.append(0)                              # filter: none
        for r, g, b, a in row:
            raw.extend((r, g, b, a))

    def chunk(kind: bytes, data: bytes) -> bytes:
        return (struct.pack(">I", len(data)) + kind + data
                + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))

    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
           + chunk(b"IEND", b""))
    path.write_bytes(png)


def draw(size: int, *, rounded: bool, bleed: bool) -> list[list[tuple[int, int, int, int]]]:
    """bleed=True keeps the artwork inside the maskable safe zone (centre 80%)."""
    radius = size * 0.225 if rounded else 0.0
    pixels: list[list[tuple[int, int, int, int]]] = []

    for y in range(size):
        row: list[tuple[int, int, int, int]] = []
        for x in range(size):
            t = (x * 0.35 + y * 0.65) / max(1, size - 1)
            colour = blend(BG_TOP, BG_BOTTOM, t)
            alpha = 255
            if rounded:
                dx = max(radius - x, 0, x - (size - 1 - radius))
                dy = max(radius - y, 0, y - (size - 1 - radius))
                if dx * dx + dy * dy > radius * radius:
                    alpha = 0
            row.append((colour[0], colour[1], colour[2], alpha))
        pixels.append(row)

    # geometry: the "365" mark and a progress bar under it
    inset = 0.10 if bleed else 0.0
    usable = size * (1 - inset * 2)
    left = size * inset
    top = size * inset

    glyph_h = usable * 0.30
    gap_ratio = 0.22
    digits = "365"
    cell_w = glyph_h * (5 / 7)
    gap = cell_w * gap_ratio
    total_w = len(digits) * cell_w + (len(digits) - 1) * gap
    ox = left + (usable - total_w) / 2
    oy = top + usable * 0.27

    px_size = cell_w / 5.0

    for index, digit in enumerate(digits):
        pattern = DIGITS[digit]
        gx = ox + index * (cell_w + gap)
        for gy, bits in enumerate(pattern):
            for col in range(5):
                if bits & (1 << (4 - col)):
                    x0 = int(round(gx + col * px_size))
                    y0 = int(round(oy + gy * (glyph_h / 7)))
                    x1 = int(round(gx + (col + 1) * px_size))
                    y1 = int(round(oy + (gy + 1) * (glyph_h / 7)))
                    for yy in range(max(0, y0), min(size, y1)):
                        for xx in range(max(0, x0), min(size, x1)):
                            pixels[yy][xx] = (INK[0], INK[1], INK[2], 255)

    bar_h = max(3, int(round(usable * 0.045)))
    bar_y = int(round(oy + glyph_h + usable * 0.13))
    bar_x0 = int(round(left + (usable - total_w) / 2))
    bar_x1 = int(round(bar_x0 + total_w))
    fill = bar_x0 + int((bar_x1 - bar_x0) * 0.6)

    radius = bar_h / 2.0
    for xx in range(bar_x0, bar_x1):
        for yy in range(bar_y, min(size, bar_y + bar_h)):
            cy = (yy + 0.5) - (bar_y + radius)
            # only the two end caps curve; the middle is a plain rectangle
            cap_x = bar_x0 + radius if xx < bar_x0 + radius else (bar_x1 - radius if xx > bar_x1 - radius else None)
            if cap_x is not None:
                cx = (xx + 0.5) - cap_x
                if cx * cx + cy * cy > radius * radius:
                    continue
            colour = ACCENT if xx < fill else TRACK
            pixels[yy][xx] = (colour[0], colour[1], colour[2], 255)

    return pixels


def main() -> None:
    ICONS.mkdir(exist_ok=True)
    jobs = [
        ("icon-192.png", 192, True, False),
        ("icon-512.png", 512, True, False),
        ("icon-maskable-512.png", 512, False, True),
        ("apple-touch-icon.png", 180, False, False),
    ]
    for name, size, rounded, bleed in jobs:
        path = ICONS / name
        write_png(path, draw(size, rounded=rounded, bleed=bleed))
        print(f"{path.relative_to(ROOT)}  {size}x{size}  {path.stat().st_size} B")


if __name__ == "__main__":
    main()
