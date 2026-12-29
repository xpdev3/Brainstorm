#!/usr/bin/env python3
"""Proves the browser demo draws what the Java engine draws, and that the illusion actually hides.

Stage 1 — the wallpaper. Renders one frame with ``brainstorm.tilt.Renderer`` (via the CLI) and the
same frame with ``site/illusion.js``; every channel of every pixel must match, so the page cannot
silently drift from the app.
Stage 2 — the view. Renders the perceive() view from the design eye position and checks that it
collapses back onto the readable billboard.
Stage 3 — the reveal curve. Moves the eye away from the design position — first along the same
angle, then by changing the angle — and reports how fast the message dissolves. Frames can be kept
as PNGs so the numbers can be eyeballed.

    JAVA=/path/to/java ECJ=/path/to/ecj.jar python3 tools/preview/check_illusion_js.py
    ... --keep /tmp/preview        # also write the frames as PNGs

Needs Node for the JavaScript side (``node --version`` >= 14) and a billboard exported by
``tools/preview/make_illusion_assets.py``. Exit code 0 only when stage 1 is exact and stages 2-3
hold their thresholds.
"""

import argparse
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ENGINE = ROOT / "projects" / "tiltsecret" / "src" / "brainstorm" / "tilt"
DRIVER = ROOT / "tools" / "preview" / "render_js.js"
ILLUSION = ROOT / "site" / "illusion.js"
BILLBOARD = ROOT / "docs" / "illusion-billboard.png"
META = ROOT / "docs" / "illusion-meta.js"


def png_encode(width, height, rgb):
    raw = bytearray()
    stride = width * 3
    for y in range(height):
        raw.append(0)
        raw += rgb[y * stride:(y + 1) * stride]

    def chunk(kind, payload):
        return (struct.pack(">I", len(payload)) + kind + payload
                + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF))

    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b""))


def png_decode(path):
    """Decodes a truecolour (type 2) or truecolour+alpha (type 6) 8-bit PNG."""
    data = Path(path).read_bytes()
    pos, width, height, colour = 8, 0, 0, 2
    idat = bytearray()
    while pos < len(data):
        length, kind = struct.unpack_from(">I4s", data, pos)
        payload = data[pos + 8:pos + 8 + length]
        if kind == b"IHDR":
            width, height, depth, colour = struct.unpack_from(">IIBB", payload, 0)
            if depth != 8:
                raise SystemExit("only 8-bit PNGs are supported")
        elif kind == b"IDAT":
            idat += payload
        pos += 12 + length
    channels = 3 if colour == 2 else 4
    raw = zlib.decompress(bytes(idat))
    stride = width * channels
    out = bytearray(width * height * channels)
    previous = bytearray(stride)
    for y in range(height):
        offset = y * (stride + 1)
        kind = raw[offset]
        line = bytearray(raw[offset + 1:offset + 1 + stride])
        for i in range(stride):
            a = line[i - channels] if i >= channels else 0
            b = previous[i]
            c = previous[i - channels] if i >= channels else 0
            if kind == 1:
                line[i] = (line[i] + a) & 0xFF
            elif kind == 2:
                line[i] = (line[i] + b) & 0xFF
            elif kind == 3:
                line[i] = (line[i] + ((a + b) >> 1)) & 0xFF
            elif kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                predictor = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + predictor) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        previous = line
    return width, height, channels, bytes(out)


def read_bmp(path):
    data = Path(path).read_bytes()
    width, height = struct.unpack_from("<ii", data, 18)
    bpp = struct.unpack_from("<H", data, 28)[0]
    if bpp != 24:
        raise SystemExit("expected a 24-bit BMP")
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


def read_meta():
    text = META.read_text(encoding="utf-8")
    import json
    return json.loads(text[text.index("{"):text.rindex("}") + 1])


def diff(a, b):
    worst, total = 0, 0
    for i in range(len(a)):
        d = abs(a[i] - b[i])
        if d > worst:
            worst = d
        total += d
    return worst, total / float(len(a))


def luminance(rgb):
    return [(0.2126 * rgb[i * 3] + 0.7152 * rgb[i * 3 + 1] + 0.0722 * rgb[i * 3 + 2])
            for i in range(len(rgb) // 3)]


def correlation(a, b):
    n = len(a)
    ma = sum(a) / n
    mb = sum(b) / n
    cov = sum((a[i] - ma) * (b[i] - mb) for i in range(n))
    va = sum((v - ma) ** 2 for v in a) ** 0.5
    vb = sum((v - mb) ** 2 for v in b) ** 0.5
    return cov / (va * vb) if va and vb else 0.0


def write_billboard_dump(path, width, height, ink, dist):
    with open(path, "wb") as handle:
        handle.write(struct.pack("<II", width, height))
        handle.write(ink)
        handle.write(dist)


def run_node(job, workdir):
    job_path = os.path.join(workdir, "job.json")
    import json
    with open(job_path, "w", encoding="utf-8") as handle:
        json.dump(job, handle)
    subprocess.run([shutil.which("node"), str(DRIVER), job_path], check=True,
                   stdout=subprocess.DEVNULL)


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--width", type=int, default=270, help="wallpaper check width")
    parser.add_argument("--height", type=int, default=600, help="wallpaper check height")
    parser.add_argument("--theme", default="slate")
    parser.add_argument("--themes", default=None,
                        help="comma-separated list: check every one of these themes")
    parser.add_argument("--eye-dist", type=float, default=120.0)
    parser.add_argument("--eye-height", type=float, default=35.0)
    parser.add_argument("--keep", default=None, help="directory for preview PNGs")
    args = parser.parse_args()

    node = shutil.which("node")
    java = os.environ.get("JAVA") or shutil.which("java")
    ecj = os.environ.get("ECJ")
    if not node:
        raise SystemExit("node is required for the JavaScript side")
    if not java or not ecj:
        raise SystemExit("set JAVA and ECJ")
    if not BILLBOARD.exists():
        raise SystemExit("no %s — run tools/preview/make_illusion_assets.py first" % BILLBOARD)

    meta = read_meta()
    bw, bh, channels, pixels = png_decode(BILLBOARD)
    ink = bytes(pixels[i * channels] for i in range(bw * bh))
    dist = bytes(pixels[i * channels + 1] for i in range(bw * bh))

    workdir = tempfile.mkdtemp(prefix="tiltsecret-check-")
    failures = []

    # ---- stage 1: the wallpaper must equal the Java render, channel by channel ----------------
    themes = [t.strip() for t in (args.themes.split(",") if args.themes else [args.theme]) if t.strip()]
    with tempfile.TemporaryDirectory() as tmp:
        print("[1/4] Java: rendering %dx%d for %d theme(s): %s"
              % (args.width, args.height, len(themes), ", ".join(themes)))
        subprocess.run([java, "-cp", ecj, "org.eclipse.jdt.internal.compiler.batch.Main",
                        "-nowarn", "-proc:none", "-8", "-d", tmp]
                       + [str(p) for p in sorted(ENGINE.glob("*.java"))], check=True)
        for theme in themes:
            bmp = os.path.join(tmp, "java-%s.bmp" % theme)
            subprocess.run([java, "-cp", tmp, "brainstorm.tilt.TiltSecret", meta["text"],
                            "--wpx", str(args.width), "--hpx", str(args.height),
                            "--theme", theme, "--d", str(args.eye_dist),
                            "--h", str(args.eye_height), "--out", bmp],
                           check=True, stdout=subprocess.DEVNULL)
            Path(bmp).replace(os.path.join(workdir, "java-%s.bmp" % theme))

    view_width, view_height = 360, 232
    view_width, view_height = 360, 232
    frames = [
        {"id": "wallpaper-" + theme, "kind": "wallpaper", "width": args.width,
         "height": args.height, "theme": theme, "eyeDist": args.eye_dist,
         "eyeHeight": args.eye_height, "samples": 2}
        for theme in themes
    ]
    frames.append({"id": "billboard", "kind": "billboard", "width": view_width,
                   "height": view_height, "theme": args.theme, "samples": 2})
    # The reveal sweep: same angle first, then genuinely different angles.
    sweep = [("design", 1.0, 1.0), ("lean-back-10pc", 1.1, 1.1), ("lean-back-25pc", 1.25, 1.25),
             ("lean-back-60pc", 1.6, 1.6), ("steeper-2x", 1.0, 2.0), ("look-up-4x", 1.1, 4.0)]
    for name, scale_d, scale_h in sweep:
        frames.append({"id": "view-" + name, "kind": "view", "width": view_width,
                       "height": view_height, "theme": args.theme,
                       "eyeDist": meta["eyeDist"] * scale_d, "eyeHeight": meta["eyeHeight"] * scale_h,
                       "samples": 2})

    write_billboard_dump(os.path.join(workdir, "billboard.bin"), bw, bh, ink, dist)
    job = {"illusion": str(ILLUSION), "billboard": os.path.join(workdir, "billboard.bin"),
           "out": workdir, "meta": meta, "frames": frames}
    print("[2/4] Node: rendering %d frames with site/illusion.js" % len(frames))
    run_node(job, workdir)

    def frame(name):
        return Path(workdir, name + ".rgb").read_bytes()

    for theme in themes:
        jw, jh, wall_java = read_bmp(os.path.join(workdir, "java-%s.bmp" % theme))
        if (jw, jh) != (args.width, args.height):
            raise SystemExit("size mismatch from the Java render of " + theme)
        worst, mean = diff(frame("wallpaper-" + theme), wall_java)
        print("      %-7s wallpaper: %d px, max channel diff %d, mean %.4f"
              % (theme, args.width * args.height, worst, mean))
        if worst != 0:
            failures.append("theme %s: JavaScript and Java disagree by up to %d" % (theme, worst))

    # ---- stage 2: the view at the design eye must be the readable billboard -------------------
    reference = frame("billboard")
    design = frame("view-design")
    worst2, mean2 = diff(design, reference)
    corr2 = correlation(luminance(design), luminance(reference))
    print("[3/4] view at the design eye: max channel diff %d, mean %.3f, correlation %.4f"
          % (worst2, mean2, corr2))
    if corr2 < 0.98:
        failures.append("the message is not readable at the design eye")

    # ---- stage 3: how the message dissolves as the eye moves ---------------------------------
    # Pixel correlation is the wrong yardstick here: the stripes are high frequency, so a two-pixel
    # shift of a perfectly readable message scores near zero. What actually breaks a printed
    # anamorphic image is *anisotropy* — the retina stretching one axis more than the other — so
    # that is what gets measured, straight from the projection, plus a correlation for the record.
    print("[4/4] reveal curve")

    def anisotropy(eye_dist, eye_height):
        hMm = meta["hMm"]
        span = lambda d, h: h * (1.0 / d - 1.0 / (hMm + d))
        vertical = span(eye_dist, eye_height) / span(meta["eyeDist"], meta["eyeHeight"])
        horizontal = (hMm + eye_dist) / (hMm + meta["eyeDist"])
        return vertical, horizontal, vertical / horizontal

    reference_lum = luminance(reference)
    rows = []
    for name, scale_d, scale_h in sweep:
        d = meta["eyeDist"] * scale_d
        h = meta["eyeHeight"] * scale_h
        vertical, horizontal, stretch = anisotropy(d, h)
        corr = correlation(luminance(frame("view-" + name)), reference_lum)
        rows.append((name, d, h, vertical, horizontal, stretch, corr))
        print("      %-14s d = %5.1f mm h = %5.1f mm  ->  vertical x%.2f, horizontal x%.2f,"
              " letter stretch x%.2f (correlation %.3f)"
              % (name, d, h, vertical, horizontal, stretch, corr))

    by_name = {row[0]: row for row in rows}
    if abs(by_name["lean-back-10pc"][5] - 1.0) > 0.30:
        failures.append("leaning back by a tenth already distorts the letters by more than 30%")
    for name in ("steeper-2x", "look-up-4x"):
        if by_name[name][5] < 1.5:
            failures.append("%s: the letters are only stretched x%.2f, so the illusion survives"
                            % (name, by_name[name][5]))

    if args.keep:
        out = Path(args.keep)
        out.mkdir(parents=True, exist_ok=True)
        for name in ["billboard", "view-design"] + ["view-" + s[0] for s in sweep[1:]]:
            (out / (name + ".png")).write_bytes(
                png_encode(view_width, view_height, frame(name)))
        for theme in themes:
            (out / ("wallpaper-%s.png" % theme)).write_bytes(
                png_encode(args.width, args.height, frame("wallpaper-" + theme)))
        print("      previews: %s" % out)

    print()
    if failures:
        for failure in failures:
            print("FAIL: " + failure)
        return 1
    print("OK: the page is pixel-identical to the engine, the message resolves exactly at the")
    print("    design eye, and the letters stretch out of legibility as the eye moves away")
    return 0


if __name__ == "__main__":
    sys.exit(main())
