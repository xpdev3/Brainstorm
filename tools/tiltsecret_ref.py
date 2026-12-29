#!/usr/bin/env python3
"""
TiltSecret reference implementation (Python mirror of the Core Java engine).

Why this file exists
--------------------
The Java program in projects/tiltsecret/src is the deliverable, but this sandbox has no JDK.
This mirror re-implements the *identical* pipeline (same font, same word wrap, same BFS, same
inverse ray cast, same BMP layout) so that:

  1. real .bmp artifacts can be built and shipped in releases/,
  2. the optics can be verified numerically with a round-trip test,
  3. preview PNGs can be rendered without any third-party library (tiny zlib PNG writer).

Usage
-----
    python3 tools/tiltsecret_ref.py --text "STAY CURIOUS" --out releases/secret.bmp
"""

import argparse
import math
import os
import re
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_JAVA = os.path.join(ROOT, "projects/tiltsecret/src/brainstorm/tilt/GlyphFont.java")

# --------------------------------------------------------------------------------------
# 1. Bit-packed font (parsed straight out of the Java source, so previews cannot drift)
# --------------------------------------------------------------------------------------

def load_font():
    src = open(FONT_JAVA, "r", encoding="utf-8").read()
    font = {}
    pattern = re.compile(r"put\('(\\\\.|[^'])'\s*,\s*(0b[01]+(?:\s*,\s*0b[01]+){6})\s*\)")
    for m in pattern.finditer(src):
        ch = m.group(1)
        ch = {"\\\\": "\\", "\\'": "'", '\\"': '"'}.get(ch, ch)
        rows = [int(v, 2) for v in re.findall(r"0b[01]+", m.group(2))]
        font[ch] = rows
    return font


FONT = load_font()
GLYPH_W, GLYPH_H, GLYPH_GAP = 5, 7, 1


def glyph(ch):
    return FONT.get(ch.upper(), FONT["?"])


def pixel(row_byte, col):
    return (row_byte >> (GLYPH_W - 1 - col)) & 1 == 1


# --------------------------------------------------------------------------------------
# 2. Virtual canvas
# --------------------------------------------------------------------------------------

class Canvas:
    def __init__(self, width, height):
        self.width, self.height = width, height
        self.ink = [[False] * width for _ in range(height)]

    def set(self, r, c):
        if 0 <= r < self.height and 0 <= c < self.width:
            self.ink[r][c] = True

    def set_block(self, row, col, scale):
        for dy in range(scale):
            for dx in range(scale):
                self.set(row + dy, col + dx)

    @staticmethod
    def advance(scale):
        return (GLYPH_W + GLYPH_GAP) * scale

    def stamp_line(self, line, x, y, scale):
        cursor = x
        for ch in line:
            rows = glyph(ch)
            for gy in range(GLYPH_H):
                for gx in range(GLYPH_W):
                    if pixel(rows[gy], gx):
                        self.set_block(y + gy * scale, cursor + gx * scale, scale)
            cursor += self.advance(scale)

    @staticmethod
    def wrap(text, max_columns):
        lines, line = [], ""
        for word in text.split():
            while len(word) > max_columns:
                if line:
                    lines.append(line)
                    line = ""
                lines.append(word[:max_columns])
                word = word[max_columns:]
            if not line:
                line = word
            elif len(line) + 1 + len(word) <= max_columns:
                line += " " + word
            else:
                lines.append(line)
                line = word
        if line:
            lines.append(line)
        return lines or [""]

    def draw_message(self, text, scale, margin):
        usable = self.width - 2 * margin
        cols = max(1, usable // self.advance(scale))
        lines = self.wrap(text, cols)
        line_h = (GLYPH_H + 3) * scale
        block_h = len(lines) * line_h - 3 * scale
        y = max(0, (self.height - block_h) // 2)
        for i, line in enumerate(lines):
            line_w = max(0, len(line) * self.advance(scale) - GLYPH_GAP * scale)
            self.stamp_line(line, max(0, (self.width - line_w) // 2), y + i * line_h, scale)
        return len(lines)

    @staticmethod
    def fit_scale(text, width, margin, fill=0.72, scale_max=24):
        """Picks the largest glyph scale whose widest wrapped line still fits the canvas."""
        usable = max(1, int((width - 2 * margin) * fill))
        longest = max([len(w) for w in text.split()] or [1])
        best = 1
        for s in range(scale_max, 0, -1):
            cols = (width - 2 * margin) // Canvas.advance(s)
            if cols < 1:
                continue
            lines = Canvas.wrap(text, cols)
            if max(len(l) for l in lines) <= cols and longest * Canvas.advance(s) <= usable:
                best = s
                break
        return best

    def outline_circle(self, cx, cy, radius, thickness):
        for r in range(cy - radius - thickness, cy + radius + thickness + 1):
            for c in range(cx - radius - thickness, cx + radius + thickness + 1):
                d = math.hypot(r - cy, c - cx)
                if radius - thickness <= d <= radius + thickness:
                    self.set(r, c)

    def line(self, r0, c0, r1, c1, thickness):
        steps = max(abs(r1 - r0), abs(c1 - c0)) or 1
        for s in range(steps + 1):
            t = s / steps
            r = round(r0 + (r1 - r0) * t)
            c = round(c0 + (c1 - c0) * t)
            for dr in range(-(thickness // 2), thickness // 2 + 1):
                for dc in range(-(thickness // 2), thickness // 2 + 1):
                    self.set(r + dr, c + dc)

    def ink_count(self):
        return sum(row.count(True) for row in self.ink)


# --------------------------------------------------------------------------------------
# 3. Multi-source BFS distance field
# --------------------------------------------------------------------------------------

def distance_field(canvas):
    from collections import deque
    h, w = canvas.height, canvas.width
    dist = [[-1] * w for _ in range(h)]
    q = deque()
    for r in range(h):
        for c in range(w):
            if canvas.ink[r][c]:
                dist[r][c] = 0
                q.append((r, c))
    if not q:
        for r in range(h):
            for c in range(w):
                dist[r][c] = min(r, h - 1 - r, c, w - 1 - c)
        return dist
    while q:
        r, c = q.popleft()
        nxt = dist[r][c] + 1
        for nr, nc in ((r - 1, c), (r + 1, c), (r, c - 1), (r, c + 1)):
            if 0 <= nr < h and 0 <= nc < w and dist[nr][nc] == -1:
                dist[nr][nc] = nxt
                q.append((nr, nc))
    return dist


# --------------------------------------------------------------------------------------
# 4. Themes
# --------------------------------------------------------------------------------------

THEMES = {
    "slate":  dict(ink=0xEAEFF5, band=0x243247, a=0x10141A, b=0x1E2633, stripe=6, radius=120, bandw=4),
    "ember":  dict(ink=0xFFE9D0, band=0x3A2418, a=0x140D0A, b=0x241812, stripe=6, radius=120, bandw=4),
    "matrix": dict(ink=0xCFFFD6, band=0x123B1E, a=0x06120A, b=0x0C2414, stripe=6, radius=140, bandw=3),
    "mono":   dict(ink=0xFFFFFF, band=0x2A2A2A, a=0x000000, b=0x1A1A1A, stripe=5, radius=110, bandw=4),
    "paper":  dict(ink=0x141414, band=0xD8D2C4, a=0xF2EFE6, b=0xE4DFD2, stripe=7, radius=130, bandw=5),
}


def theme_sample(theme, is_ink, dist, sx, sy, outside):
    if not outside and is_ink:
        return theme["ink"]
    if not outside and 0 < dist <= theme["radius"] and (dist // theme["bandw"]) % 2 == 1:
        return theme["band"]
    return theme["a"] if ((sx + sy // 3) // theme["stripe"]) % 2 == 0 else theme["b"]


# --------------------------------------------------------------------------------------
# 5. Projector (identical formulas to Projector.java)
# --------------------------------------------------------------------------------------

class Projector:
    def __init__(self, w_px, h_px, w_mm, h_mm, eye_d, eye_h):
        self.w_px, self.h_px = w_px, h_px
        self.w_mm, self.h_mm = w_mm, h_mm
        self.d, self.h = eye_d, eye_h

    def virtual_height_mm(self):
        return self.h * self.h_mm / self.d

    def ideal_aspect(self):
        return self.virtual_height_mm() / self.w_mm

    def ideal_canvas_height(self, canvas_width):
        return max(16, round(canvas_width * self.ideal_aspect()))

    def to_source(self, sample_x, sample_y):
        x_mm = (sample_x / self.w_px - 0.5) * self.w_mm
        y_mm = (sample_y / self.h_px) * self.h_mm
        t = (self.h_mm + self.d) / (y_mm + self.d)
        return 0.5 + (x_mm * t) / self.w_mm, (y_mm * t) / self.h_mm

    def source_to_screen(self, sx, sy):
        """Inverse of to_source: where a billboard coordinate lands on the wallpaper."""
        y = sy * self.h_mm * self.d / ((self.h_mm + self.d) - sy * self.h_mm)
        t = (self.h_mm + self.d) / (y + self.d)
        x = (sx - 0.5) * self.w_mm / t
        return (x / self.w_mm + 0.5) * self.w_px, (y / self.h_mm) * self.h_px

    def billboard_to_glass(self, u_mm, z_mm):
        lam = self.h / (self.h - z_mm)
        return lam * u_mm, -self.d + lam * (self.h_mm + self.d)

    def grazing_angle_deg(self):
        return math.degrees(math.atan(self.h / self.d))


def render_wallpaper(canvas, dist, projector, theme, samples=2):
    rows = []
    step = 1.0 / samples
    total = samples * samples
    src_w, src_h = canvas.width, canvas.height
    for py in range(projector.h_px):
        row = []
        for px in range(projector.w_px):
            rs = gs = bs = 0
            for sub_y in range(samples):
                for sub_x in range(samples):
                    sx_screen = px + (sub_x + 0.5) * step
                    sy_screen = py + (sub_y + 0.5) * step
                    sx, sy = projector.to_source(sx_screen, sy_screen)
                    outside = not (0.0 <= sx < 1.0 and 0.0 <= sy < 1.0)
                    if outside:
                        rgb = theme_sample(theme, False, 0, px, py, True)
                    else:
                        c = min(src_w - 1, max(0, int(sx * (src_w - 1))))
                        r = min(src_h - 1, max(0, int((1.0 - sy) * (src_h - 1))))
                        rgb = theme_sample(theme, canvas.ink[r][c], dist[r][c], px, py, False)
                    rs += (rgb >> 16) & 0xFF
                    gs += (rgb >> 8) & 0xFF
                    bs += rgb & 0xFF
            row.append(((rs // total) << 16) | ((gs // total) << 8) | (bs // total))
        rows.append(row)
    return rows


# --------------------------------------------------------------------------------------
# 6. 24-bit BMP writer (same byte layout as BmpWriter.java)
# --------------------------------------------------------------------------------------

def write_bmp(path, rows):
    h = len(rows)
    w = len(rows[0])
    row_bytes = w * 3
    stride = row_bytes + ((4 - row_bytes % 4) % 4)
    pixel_size = stride * h
    with open(path, "wb") as f:
        f.write(b"BM")
        f.write(struct.pack("<IHHI", 54 + pixel_size, 0, 0, 54))
        f.write(struct.pack("<IiiHHIIiiII", 40, w, h, 1, 24, 0, pixel_size, 2835, 2835, 0, 0))
        pad = b"\x00" * (stride - row_bytes)
        for row in rows:                      # row 0 = file first = bottom of the phone
            buf = bytearray(row_bytes)
            for i, px in enumerate(row):
                buf[i * 3] = px & 0xFF
                buf[i * 3 + 1] = (px >> 8) & 0xFF
                buf[i * 3 + 2] = (px >> 16) & 0xFF
            f.write(bytes(buf))
            f.write(pad)
    return 54 + pixel_size


def read_bmp(path):
    with open(path, "rb") as f:
        data = f.read()
    assert data[:2] == b"BM", "not a BMP"
    file_size = struct.unpack_from("<I", data, 2)[0]
    offset = struct.unpack_from("<I", data, 10)[0]
    w, h = struct.unpack_from("<ii", data, 18)
    bpp = struct.unpack_from("<H", data, 28)[0]
    stride = w * 3 + ((4 - (w * 3) % 4) % 4)
    rows = []
    for y in range(h):
        base = offset + y * stride
        row = []
        for x in range(w):
            b, g, r = data[base + x * 3], data[base + x * 3 + 1], data[base + x * 3 + 2]
            row.append((r << 16) | (g << 8) | b)
        rows.append(row)
    return dict(width=w, height=h, bpp=bpp, file_size=file_size, offset=offset, rows=rows,
                bytes=len(data))


# --------------------------------------------------------------------------------------
# 7. PNG writer (no third-party libraries)
# --------------------------------------------------------------------------------------

def write_png(path, rows):
    h = len(rows)
    w = len(rows[0])
    raw = bytearray()
    for row in rows:
        raw.append(0)
        for px in row:
            raw += bytes(((px >> 16) & 0xFF, (px >> 8) & 0xFF, px & 0xFF))

    def chunk(tag, payload):
        return (struct.pack(">I", len(payload)) + tag + payload
                + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF))

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


def scale_rows(rows, out_w, out_h):
    h, w = len(rows), len(rows[0])
    out = []
    for y in range(out_h):
        sy = min(h - 1, int(y * h / out_h))
        src = rows[sy]
        row = []
        for x in range(out_w):
            row.append(src[min(w - 1, int(x * w / out_w))])
        out.append(row)
    return out


# --------------------------------------------------------------------------------------
# 8. "What your eye sees" render: sample the wallpaper along rays from the eye
# --------------------------------------------------------------------------------------

def render_tilt_view(rows, projector, out_w=760, mm_span=None):
    """Reproduce the grazing view by mapping billboard points back onto the wallpaper."""
    w_mm = projector.w_mm if mm_span is None else mm_span
    v_h = projector.virtual_height_mm()
    out_h = max(1, int(round(out_w * v_h / w_mm)))
    h_px, w_px = len(rows), len(rows[0])
    out = []
    for v in range(out_h):
        z = -v_h * (v + 0.5) / out_h          # 0 at the far edge .. -Vh at the port side
        row = []
        for u in range(out_w):
            x_mm = ((u + 0.5) / out_w - 0.5) * w_mm
            gx, gy = projector.billboard_to_glass(x_mm, z)
            px = int((gx / projector.w_mm + 0.5) * w_px)
            py = int((gy / projector.h_mm) * h_px)
            if 0 <= px < w_px and 0 <= py < h_px:
                row.append(rows[py][px])
            else:
                row.append(0x05070A)
        out.append(row)
    return out


# --------------------------------------------------------------------------------------
# 9. Calibration target
# --------------------------------------------------------------------------------------

def paint_calibration(canvas):
    cx, cy = canvas.width // 2, canvas.height // 2
    r = int(min(canvas.width, canvas.height) * 0.42)
    ring = max(2, r // 40)
    canvas.outline_circle(cx, cy, r, ring)
    canvas.outline_circle(cx, cy, r // 2, max(1, ring // 2))
    canvas.outline_circle(cx, cy, r // 4, max(1, ring // 2))
    canvas.line(cy, 0, cy, canvas.width - 1, max(1, ring // 2))
    canvas.line(0, cx, canvas.height - 1, cx, max(1, ring // 2))
    step = canvas.width // 10
    for i in range(1, 10):
        canvas.line(cy - i * step, cx, cy - i * step, cx + canvas.width // 3, ring)


# --------------------------------------------------------------------------------------
# 10. Round-trip verification
# --------------------------------------------------------------------------------------

def is_interior(ink, r, c):
    """True when a pixel and all four neighbours are ink, i.e. not on a stroke edge."""
    h, w = len(ink), len(ink[0])
    if not (0 < r < h - 1 and 0 < c < w - 1):
        return False
    return ink[r][c] and ink[r - 1][c] and ink[r + 1][c] and ink[r][c - 1] and ink[r][c + 1]


def verify_roundtrip(canvas, dist, projector, theme, rows, limit=4000):
    """Check that ink pixels of the canvas really do light up on the wallpaper."""
    hits = total = 0
    ink = theme["ink"]
    far = theme["band"]
    for r in range(0, canvas.height, 3):
        for c in range(0, canvas.width, 3):
            if not is_interior(canvas.ink, r, c):
                continue
            sx = (c + 0.5) / canvas.width
            sy = 1.0 - (r + 0.5) / canvas.height
            px, py = projector.source_to_screen(sx, sy)
            px, py = int(px), int(py)
            if not (0 <= px < projector.w_px and 0 <= py < projector.h_px):
                continue
            total += 1
            rgb = rows[py][px]
            # accept the ink colour or a neighbouring colour whose blend is mostly ink
            if rgb == ink or (abs(((rgb >> 16) & 0xFF) - ((ink >> 16) & 0xFF)) < 70
                              and abs((rgb & 0xFF) - (ink & 0xFF)) < 70):
                hits += 1
            elif rgb == far:
                hits += 0
            if total >= limit:
                return hits, total
    return hits, total


# --------------------------------------------------------------------------------------
# CLI
# --------------------------------------------------------------------------------------

def main():
    ap = argparse.ArgumentParser(description="TiltSecret reference renderer")
    ap.add_argument("--text", default="STAY CURIOUS")
    ap.add_argument("--wpx", type=int, default=1080)
    ap.add_argument("--hpx", type=int, default=2400)
    ap.add_argument("--wmm", type=float, default=70.0)
    ap.add_argument("--hmm", type=float, default=155.0)
    ap.add_argument("--d", type=float, default=120.0)
    ap.add_argument("--h", type=float, default=35.0)
    ap.add_argument("--cw", type=int, default=900)
    ap.add_argument("--ch", type=int, default=0)
    ap.add_argument("--scale", type=int, default=0)
    ap.add_argument("--fill", type=float, default=0.72, help="target width fraction of the message")
    ap.add_argument("--samples", type=int, default=2)
    ap.add_argument("--theme", default="slate")
    ap.add_argument("--calibrate", action="store_true")
    ap.add_argument("--out", default="tiltsecret.bmp")
    ap.add_argument("--png", default=None, help="flat wallpaper preview")
    ap.add_argument("--tilt-png", default=None, help="simulated grazing view")
    args = ap.parse_args()

    proj = Projector(args.wpx, args.hpx, args.wmm, args.hmm, args.d, args.h)
    ch = args.ch or proj.ideal_canvas_height(args.cw)
    canvas = Canvas(args.cw, ch)
    if args.calibrate:
        paint_calibration(canvas)
        label = "(calibration target)"
    else:
        margin = args.cw // 12
        scale = args.scale or Canvas.fit_scale(args.text, args.cw, margin, args.fill)
        canvas.draw_message(args.text, scale, margin)
        print(f"[layout] glyph scale {scale} (advance {Canvas.advance(scale)} px), margin {margin} px")
        label = args.text
    dist = distance_field(canvas)
    theme = THEMES.get(args.theme, THEMES["slate"])

    print(f"[font]   {len(FONT)} glyphs parsed from GlyphFont.java")
    print(f"[canvas] {canvas.width} x {canvas.height} px, {canvas.ink_count()} ink, "
          f"max BFS {max(max(r) for r in dist)}")
    print(f"[optics] tilt {proj.grazing_angle_deg():.1f} deg at the port, billboard "
          f"{proj.virtual_height_mm():.1f} mm tall, ideal aspect {proj.ideal_aspect():.3f}")

    rows = render_wallpaper(canvas, dist, proj, theme, args.samples)
    size = write_bmp(args.out, rows)
    print(f"[bmp]    {args.out} ({size} bytes) = {args.wpx}x{args.hpx} 24-bit")

    back = read_bmp(args.out)
    assert back["width"] == args.wpx and back["height"] == args.hpx and back["bpp"] == 24
    assert back["file_size"] == size and back["bytes"] == size
    print(f"[verify] header OK: {back['width']}x{back['height']}, {back['bpp']}bpp, "
          f"{back['bytes']} bytes on disk")

    hits, total = verify_roundtrip(canvas, dist, proj, theme, back["rows"])
    pct = 100.0 * hits / max(1, total)
    print(f"[verify] round-trip: {hits}/{total} ink samples land on ink ({pct:.2f}%)")
    assert pct > 90.0, "projection round-trip failed"

    if args.png:
        write_png(args.png, scale_rows(rows[::-1], 300, 667))
        print(f"[png]    {args.png}")
    if args.tilt_png:
        tilt = render_tilt_view(back["rows"], proj)
        write_png(args.tilt_png, tilt)
        print(f"[png]    {args.tilt_png} ({len(tilt[0])}x{len(tilt)} simulated grazing view)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
