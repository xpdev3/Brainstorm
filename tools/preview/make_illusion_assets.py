#!/usr/bin/env python3
"""Exports the hidden billboard the browser demo samples, as a PNG.

The demo (``site/illusion.js``) re-implements Projector's inverse ray cast, so it needs the two
arrays the ray cast reads: the ink mask and the BFS distance field. ``BillboardExport.java`` writes
them as a PPM (R = ink, G = distance); this script runs it and converts the result to a PNG small
enough to sit next to the landing page.

    JAVA=/path/to/java ECJ=/path/to/ecj.jar python3 tools/preview/make_illusion_assets.py

Writes ``docs/illusion-billboard.png`` (and ``docs/illusion-meta.js`` with the optics constants the
page needs). No third-party dependency: the PNG is encoded here with ``zlib`` + ``struct``.
"""

import argparse
import json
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
EXPORTER = ROOT / "tools" / "preview" / "BillboardExport.java"

DEFAULTS = {
    "text": "STAY CURIOUS",
    "wmm": 70.0,
    "hmm": 155.0,
    "eye_dist": 120.0,
    "eye_height": 35.0,
    "canvas_width": 900,
}


def png_encode(width, height, rgb):
    """Minimal truecolour PNG encoder (filter 0, no interlace)."""
    raw = bytearray()
    stride = width * 3
    for y in range(height):
        raw.append(0)                                   # filter type: none
        raw += rgb[y * stride:(y + 1) * stride]

    def chunk(kind, payload):
        return (struct.pack(">I", len(payload)) + kind + payload
                + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF))

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b""))


def read_ppm(path):
    data = Path(path).read_bytes()
    if not data.startswith(b"P6"):
        raise SystemExit("%s is not a binary PPM" % path)
    fields, pos = [], 2
    while len(fields) < 3:
        while pos < len(data) and data[pos:pos + 1].isspace():
            pos += 1
        if data[pos:pos + 1] == b"#":
            while pos < len(data) and data[pos:pos + 1] != b"\n":
                pos += 1
            continue
        start = pos
        while pos < len(data) and not data[pos:pos + 1].isspace():
            pos += 1
        fields.append(int(data[start:pos]))
    pos += 1                                            # single whitespace after maxval
    width, height, maxval = fields
    if maxval != 255:
        raise SystemExit("expected maxval 255, got %d" % maxval)
    rgb = data[pos:pos + width * height * 3]
    if len(rgb) != width * height * 3:
        raise SystemExit("PPM is truncated")
    return width, height, rgb


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--text", default=DEFAULTS["text"])
    parser.add_argument("--wmm", type=float, default=DEFAULTS["wmm"])
    parser.add_argument("--hmm", type=float, default=DEFAULTS["hmm"])
    parser.add_argument("--eye-dist", type=float, default=DEFAULTS["eye_dist"])
    parser.add_argument("--eye-height", type=float, default=DEFAULTS["eye_height"])
    parser.add_argument("--canvas-width", type=int, default=DEFAULTS["canvas_width"])
    parser.add_argument("--out", default=str(ROOT / "docs" / "illusion-billboard.png"))
    args = parser.parse_args()

    java = os.environ.get("JAVA") or shutil.which("java")
    ecj = os.environ.get("ECJ")
    if not java:
        raise SystemExit("no java found; set JAVA=/path/to/java")
    if not ecj or not Path(ecj).exists():
        raise SystemExit("no compiler jar found; set ECJ=/path/to/ecj.jar (or the JDT core jar)")

    with tempfile.TemporaryDirectory() as tmp:
        print("[1/3] compiling the engine and the billboard exporter")
        subprocess.run([java, "-cp", ecj, "org.eclipse.jdt.internal.compiler.batch.Main",
                        "-nowarn", "-proc:none", "-8", "-d", tmp]
                       + [str(p) for p in sorted(ENGINE.glob("*.java"))] + [str(EXPORTER)],
                       check=True)
        ppm = os.path.join(tmp, "billboard.ppm")
        print("[2/3] exporting the hidden billboard")
        subprocess.run([java, "-cp", tmp, "BillboardExport", args.text, str(args.wmm),
                        str(args.hmm), str(args.eye_dist), str(args.eye_height),
                        str(args.canvas_width), ppm], check=True)
        width, height, rgb = read_ppm(ppm)

    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(png_encode(width, height, rgb))
    print("[3/3] wrote %s (%d x %d, %d bytes)" % (out, width, height, out.stat().st_size))

    meta = Path(out).with_name("illusion-meta.js")
    payload = {
        "width": width, "height": height, "wMm": args.wmm, "hMm": args.hmm,
        "eyeDist": args.eye_dist, "eyeHeight": args.eye_height,
        "glassW": 1080, "glassH": 2400, "text": args.text,
    }
    meta.write_text(
        "/* generated by tools/preview/make_illusion_assets.py — do not edit */\n"
        "window.TiltIllusionMeta = " + json.dumps(payload, sort_keys=True) + ";\n",
        encoding="utf-8")
    print("       meta %s" % meta)


if __name__ == "__main__":
    sys.exit(main())
