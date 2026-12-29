#!/usr/bin/env python3
"""Renders and measures the "calibres" of the camouflage: the same illusion, four ways.

For each theme it

  * renders the wallpaper at 1080 x 2400 with the Java engine and turns it into a PNG that can be
    set on a phone straight from the gallery,
  * renders what the eye sees from the design position (via node + site/illusion.js),
  * measures two numbers: how loudly the message leaks into a flat glance, and how much of that
    contrast survives at the design eye.

The second number is the point. The projection preserves contrast, so "hides better" always means
"shows quieter" — the calibres are that trade, measured, not guessed.

    JAVA=... ECJ=... python3 tools/preview/make_calibres.py

Writes docs/wallpapers/<theme>-1080x2400.png, media/calibres.png and docs/calibres.png.
Needs Node and Pillow.
"""

import argparse
import json
import os
import shutil
import struct
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ENGINE = ROOT / "projects" / "tiltsecret" / "src" / "brainstorm" / "tilt"
ILLUSION = ROOT / "site" / "illusion.js"
DRIVER = ROOT / "tools" / "preview" / "render_js.js"
BILLBOARD = ROOT / "docs" / "illusion-billboard.png"

THEMES = ["slate", "sculpt", "dusk", "veil"]
BLURB = {
    "slate": "the 1.2.3 look — hard contour rings",
    "sculpt": "soft halo, solid ink",
    "dusk": "soft halo, ink diced into 8 px bands",
    "veil": "soft halo, ink at the background's luminance",
}
WIDTH, HEIGHT = 1080, 2400


def read_bmp(path):
    data = Path(path).read_bytes()
    width, height = struct.unpack_from("<ii", data, 18)
    stride = width * 3 + ((4 - (width * 3) % 4) % 4)
    offset = struct.unpack_from("<I", data, 10)[0]
    rgb = bytearray(width * abs(height) * 3)
    for row in range(abs(height)):
        src = offset + row * stride
        line = data[src:src + width * 3]
        dst_row = abs(height) - 1 - row if height > 0 else row
        for x in range(width):
            base = (dst_row * width + x) * 3
            rgb[base] = line[x * 3 + 2]
            rgb[base + 1] = line[x * 3 + 1]
            rgb[base + 2] = line[x * 3]
    return width, abs(height), bytes(rgb)


def decode_billboard():
    """Returns (width, height, ink mask, distance) for the exported billboard."""
    png = BILLBOARD.read_bytes()
    pos, width, height, idat = 8, 0, 0, bytearray()
    while pos < len(png):
        length = struct.unpack_from(">I", png, pos)[0]
        kind = png[pos + 4:pos + 8]
        if kind == b"IHDR":
            width, height = struct.unpack_from(">II", png, pos + 8)
        elif kind == b"IDAT":
            idat += png[pos + 8:pos + 8 + length]
        pos += 12 + length
    import zlib
    raw = zlib.decompress(bytes(idat))
    stride = width * 3
    ink = bytearray(width * height)
    dist = bytearray(width * height)
    for y in range(height):
        line = raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)]
        for x in range(width):
            ink[y * width + x] = 255 if line[x * 3] > 127 else 0
            dist[y * width + x] = line[x * 3 + 1]
    return width, height, bytes(ink), bytes(dist)


def screen_ink_mask(width, height, w_mm, h_mm, eye_dist, billboard):
    """The ink mask in screen space: which glass pixels carry a stroke."""
    bw, bh, ink, _ = billboard
    mask = bytearray(width * height)
    for row in range(height):
        py = height - 1 - row
        y_mm = (py / height) * h_mm
        t = (h_mm + eye_dist) / (y_mm + eye_dist)
        for col in range(width):
            x_mm = ((col + 0.5) / width - 0.5) * w_mm
            u = 0.5 + (x_mm * t) / w_mm
            v = (y_mm * t) / h_mm
            if 0 <= u < 1 and 0 <= v < 1:
                c = min(bw - 1, int(u * (bw - 1)))
                r = min(bh - 1, int((1 - v) * (bh - 1)))
                mask[row * width + col] = 1 if ink[r * bw + c] else 0
    return bytes(mask)


def billboard_mask(width, height, billboard):
    """The ink mask in the frame's own space — what the eye resolves at the design position."""
    bw, bh, ink, _ = billboard
    mask = bytearray(width * height)
    for row in range(height):
        v = 1.0 - (row + 0.5) / height
        r = min(bh - 1, max(0, int((1 - v) * (bh - 1))))
        for col in range(width):
            u = (col + 0.5) / width
            c = min(bw - 1, max(0, int(u * (bw - 1))))
            mask[row * width + col] = 1 if ink[r * bw + c] else 0
    return bytes(mask)


def contrast(rgb, mask, width, height):
    """|mean luminance of the strokes - mean luminance of everything else| as a fraction of 255."""
    total_ink = total_bg = 0.0
    count_ink = count_bg = 0
    for i in range(width * height):
        lum = 0.2126 * rgb[i * 3] + 0.7152 * rgb[i * 3 + 1] + 0.0722 * rgb[i * 3 + 2]
        if mask[i]:
            total_ink += lum
            count_ink += 1
        else:
            total_bg += lum
            count_bg += 1
    if not count_ink or not count_bg:
        return 0.0
    return abs(total_ink / count_ink - total_bg / count_bg) / 255.0


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--text", default="STAY CURIOUS")
    parser.add_argument("--themes", default=",".join(THEMES))
    parser.add_argument("--scale", type=int, default=2, help="compose the sheet at this fraction")
    args = parser.parse_args()
    themes = [t.strip() for t in args.themes.split(",") if t.strip()]

    try:
        from PIL import Image, ImageDraw
    except ImportError:
        raise SystemExit("Pillow is required: pip install pillow")
    node = shutil.which("node")
    java = os.environ.get("JAVA") or shutil.which("java")
    ecj = os.environ.get("ECJ")
    if not node or not java or not ecj:
        raise SystemExit("set JAVA and ECJ, and install node")

    billboard = decode_billboard()
    meta = json.loads((ROOT / "docs" / "illusion-meta.js").read_text().split("=", 1)[1].strip().rstrip(";"))
    work = tempfile.mkdtemp(prefix="tiltsecret-calibres-")

    print("[1/4] compiling the engine")
    classes = os.path.join(work, "classes")
    os.makedirs(classes)
    subprocess.run([java, "-cp", ecj, "org.eclipse.jdt.internal.compiler.batch.Main",
                    "-nowarn", "-proc:none", "-8", "-d", classes]
                   + [str(p) for p in sorted(ENGINE.glob("*.java"))], check=True)

    print("[2/4] rendering %d wallpapers at %dx%d" % (len(themes), WIDTH, HEIGHT))
    walls = {}
    for theme in themes:
        bmp = os.path.join(work, theme + ".bmp")
        started = os.times().user
        subprocess.run([java, "-cp", classes, "brainstorm.tilt.TiltSecret", args.text,
                        "--wpx", str(WIDTH), "--hpx", str(HEIGHT), "--theme", theme,
                        "--out", bmp], check=True, stdout=subprocess.DEVNULL)
        width, height, rgb = read_bmp(bmp)
        walls[theme] = (width, height, rgb)
        print("      %-7s %d x %d, %.2f s of CPU" % (theme, width, height, os.times().user - started))

    print("[3/4] rendering the reveal from the design eye")
    frames = [{"id": theme, "kind": "view", "width": 1080, "height": 696, "theme": theme,
               "eyeDist": meta["eyeDist"], "eyeHeight": meta["eyeHeight"], "samples": 2}
              for theme in themes]
    dump = os.path.join(work, "billboard.bin")
    bw, bh, ink, dist = billboard
    with open(dump, "wb") as handle:
        handle.write(struct.pack("<II", bw, bh))
        handle.write(ink)
        handle.write(dist)
    job = {"illusion": str(ILLUSION), "billboard": dump, "out": work, "meta": meta, "frames": frames}
    job_path = os.path.join(work, "job.json")
    with open(job_path, "w", encoding="utf-8") as handle:
        json.dump(job, handle)
    subprocess.run([node, str(DRIVER), job_path], check=True, stdout=subprocess.DEVNULL)

    print("[4/4] measuring and composing")
    mask = screen_ink_mask(WIDTH, HEIGHT, meta["wMm"], meta["hMm"], meta["eyeDist"], billboard)
    results = []
    for theme in themes:
        width, height, rgb = walls[theme]
        glance = contrast(rgb, mask, width, height)
        reveal_rgb = Path(work, theme + ".rgb").read_bytes()
        reveal_mask = billboard_mask(1080, 696, billboard)
        reveal = contrast(reveal_rgb, reveal_mask, 1080, 696)
        results.append({"theme": theme, "glance": glance, "reveal": reveal})
        print("      %-7s glance %5.1f%%   reveal %5.1f%%   %s"
              % (theme, glance * 100, reveal * 100, BLURB.get(theme, "")))

    wallpapers = ROOT / "docs" / "wallpapers"
    wallpapers.mkdir(parents=True, exist_ok=True)
    for theme in themes:
        width, height, rgb = walls[theme]
        Image.frombytes("RGB", (width, height), rgb).save(
            wallpapers / ("%s-%dx%d.png" % (theme, width, height)), optimize=True)

    # the comparison sheet: one row per calibre — the glass, the eye, the measurement
    wall_w = 118
    wall_h = int(wall_w * HEIGHT / WIDTH)
    reveal_w = 348
    reveal_h = int(reveal_w * 696 / 1080)
    pad, gap = 20, 22
    text_w = 210
    row_h = max(wall_h, reveal_h) + gap
    sheet_w = pad + wall_w + gap + reveal_w + gap + text_w + pad
    sheet_h = 96 + row_h * len(results) + 46
    sheet = Image.new("RGB", (sheet_w, sheet_h), (8, 10, 14))
    draw = ImageDraw.Draw(sheet)
    draw.text((pad, 26), "the same trick at four calibres", fill=(232, 237, 244))
    draw.text((pad, 46), "one dial: how loudly the message shows, at a glance and at the eye",
              fill=(138, 148, 166))
    draw.text((pad, 74), "on the glass", fill=(138, 148, 166))
    draw.text((pad + wall_w + gap, 74), "from the design eye", fill=(138, 148, 166))
    draw.text((pad + wall_w + gap + reveal_w + gap, 74), "measured", fill=(138, 148, 166))
    for index, row in enumerate(results):
        theme = row["theme"]
        top = 96 + index * row_h
        wall = Image.frombytes("RGB", (WIDTH, HEIGHT), walls[theme][2]).resize(
            (wall_w, wall_h), Image.LANCZOS)
        sheet.paste(wall, (pad, top))
        reveal = Image.frombytes("RGB", (1080, 696), Path(work, theme + ".rgb").read_bytes()).resize(
            (reveal_w, reveal_h), Image.LANCZOS)
        sheet.paste(reveal, (pad + wall_w + gap, top + (wall_h - reveal_h) // 2))
        text_x = pad + wall_w + gap + reveal_w + gap
        draw.text((text_x, top + 6), theme, fill=(255, 255, 255))
        draw.text((text_x, top + 28), BLURB.get(theme, ""), fill=(138, 148, 166))
        draw.text((text_x, top + 62), "glance  %5.1f%%" % (row["glance"] * 100), fill=(188, 208, 255))
        draw.text((text_x, top + 84), "reveal  %5.1f%%" % (row["reveal"] * 100), fill=(188, 208, 255))
    draw.text((pad, sheet_h - 32),
              "the projection preserves contrast — every row shows the same number twice, which is why",
              fill=(110, 119, 136))
    draw.text((pad, sheet_h - 18),
              "\"hides better\" and \"shows quieter\" are the same dial, not two features",
              fill=(110, 119, 136))
    if args.scale != 1:
        sheet = sheet.resize((sheet.width // args.scale, sheet.height // args.scale), Image.LANCZOS)
    (ROOT / "media").mkdir(exist_ok=True)
    sheet.save(ROOT / "media" / "calibres.png", optimize=True)
    shutil.copyfile(ROOT / "media" / "calibres.png", ROOT / "docs" / "calibres.png")
    print("      sheet %s (%d x %d)" % (ROOT / "media" / "calibres.png", sheet.width, sheet.height))

    (ROOT / "docs" / "calibres.json").write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
    print("      wallpapers in %s" % wallpapers)
    quietest = min(results, key=lambda r: r["glance"])
    loudest = max(results, key=lambda r: r["reveal"])
    print("\n  quietest at a glance : %s (%.1f%%)" % (quietest["theme"], quietest["glance"] * 100))
    print("  loudest at the eye   : %s (%.1f%%)" % (loudest["theme"], loudest["reveal"] * 100))
    return 0


if __name__ == "__main__":
    sys.exit(main())
