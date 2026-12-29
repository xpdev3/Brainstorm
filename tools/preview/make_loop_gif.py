#!/usr/bin/env python3
"""Renders the twelve-second eye drift as an animated GIF.

The page animates the illusion with JavaScript; this GIF is the same loop rendered by the same
projection, so it moves even where scripts do not run (a file viewer, a README, a browser with
scripting off). It is also the honest answer to "does it really move?" — every frame comes from
``site/illusion.js`` through ``render_js.js``.

    python3 tools/preview/make_loop_gif.py            # -> media/illusion-loop.gif
    python3 tools/preview/make_loop_gif.py --frames 30 --width 360

Needs Node and Pillow (``pip install pillow``).
"""

import argparse
import json
import math
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
META = ROOT / "docs" / "illusion-meta.js"
BILLBOARD = ROOT / "docs" / "illusion-billboard.png"


def read_meta():
    text = META.read_text(encoding="utf-8")
    return json.loads(text[text.index("{"):text.rindex("}") + 1])


def dump_billboard(path):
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
    raw = zlib.decompress(bytes(idat))
    stride = width * 3
    ink = bytearray(width * height)
    dist = bytearray(width * height)
    for y in range(height):
        line = raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)]
        for x in range(width):
            ink[y * width + x] = line[x * 3]
            dist[y * width + x] = line[x * 3 + 1]
    with open(path, "wb") as handle:
        handle.write(struct.pack("<II", width, height))
        handle.write(bytes(ink))
        handle.write(bytes(dist))


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--frames", type=int, default=30)
    parser.add_argument("--width", type=int, default=360)
    parser.add_argument("--height", type=int, default=232)
    parser.add_argument("--seconds", type=float, default=12.0)
    parser.add_argument("--theme", default="slate")
    parser.add_argument("--out", default=str(ROOT / "media" / "illusion-loop.gif"))
    args = parser.parse_args()

    try:
        from PIL import Image
    except ImportError:
        raise SystemExit("Pillow is required: pip install pillow")
    node = shutil.which("node")
    if not node:
        raise SystemExit("node is required")

    meta = read_meta()
    work = tempfile.mkdtemp(prefix="tiltsecret-loop-")
    dump_billboard(os.path.join(work, "billboard.bin"))

    # The same drift the page runs: ease out to twice the eye height and back.
    frames = []
    for index in range(args.frames):
        phase = index / float(args.frames)
        swing = 0.5 - 0.5 * math.cos(phase * math.pi * 2)
        frames.append({
            "id": "f%03d" % index, "kind": "view", "width": args.width, "height": args.height,
            "theme": args.theme,
            "eyeDist": meta["eyeDist"] * (1.0 - 0.15 * swing),
            "eyeHeight": meta["eyeHeight"] * (1.0 + 4.4 * swing),
            "samples": 2,
        })

    job = {"illusion": str(ROOT / "site" / "illusion.js"),
           "billboard": os.path.join(work, "billboard.bin"), "out": work,
           "meta": meta, "frames": frames}
    job_path = os.path.join(work, "job.json")
    with open(job_path, "w", encoding="utf-8") as handle:
        json.dump(job, handle)
    subprocess.run([node, str(ROOT / "tools" / "preview" / "render_js.js"), job_path],
                   check=True, stdout=subprocess.DEVNULL)

    images = []
    for frame in frames:
        data = Path(work, frame["id"] + ".rgb").read_bytes()
        images.append(Image.frombytes("RGB", (args.width, args.height), data))

    palette = images[0].quantize(colors=96, method=Image.MEDIANCUT)
    quantized = [image.quantize(palette=palette, dither=Image.NONE) for image in images]
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    quantized[0].save(out, save_all=True, append_images=quantized[1:],
                      duration=int(1000 * args.seconds / args.frames), loop=0, optimize=True)

    diffs = []
    for index in range(1, len(images)):
        a, b = images[index - 1].tobytes(), images[index].tobytes()
        diffs.append(sum(abs(x - y) for x, y in zip(a, b)) / float(len(a)))
    print("frames      : %d at %d x %d" % (args.frames, args.width, args.height))
    print("frame change: mean %.2f, min %.2f, max %.2f (0 would mean a still image)"
          % (sum(diffs) / len(diffs), min(diffs), max(diffs)))
    print("written     : %s (%.0f KB)" % (out, out.stat().st_size / 1024.0))
    if max(diffs) < 1.0:
        print("FAIL: the loop is effectively still")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
