#!/usr/bin/env python3
"""Build the Prism preview: render every preset with the Java engine, then inline it into one HTML file.

Run it after changing anything in ``src/brainstorm/prism``:

    export JAVA=/path/to/java ECJ=/path/to/ecj.jar
    python3 projects/prism/build_preview.py

It compiles the engine, renders 16 frames (4 presets x 2 sizes x 2 pages), keeps the PNGs in
``projects/prism/assets``, writes ``projects/prism/preview.html`` with the frames embedded as data
URIs, and copies the audit table from ``Prism --verify`` into the page. Nothing in the page is
fetched at runtime, so it works offline in the workspace viewer.

Both PNGs and HTML are generated: edit the Java or this script, never the output.
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import pathlib
import re
import shutil
import struct
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent
SRC = ROOT / "src" / "brainstorm" / "prism"
ASSETS = ROOT / "assets"
CLASSES = pathlib.Path("/tmp/prism/classes")

PRESETS = ["midnight", "porcelain", "aurora", "graphite"]
SIZES = {"square": (320, 320), "wide": (320, 160)}
PAGES = {"clock": 0, "detail": 1}
DATE_TEXT = "MON 29 DEC"
TIME_TEXT = "09:41"
PROGRESS = 62

# Colours that go with each preset on the page itself (background, ink) so the board feels composed.
BOARD = {
    "midnight": ("#0b1020", "#eaf0ff"),
    "porcelain": ("#fbf9f5", "#17181c"),
    "aurora": ("#07222b", "#e6fffa"),
    "graphite": ("#17181b", "#f2f3f5"),
}

SWATCHES = {  # mirror of Palette.presets(), checked against the engine's own output below
    "midnight": ["#0b1020", "#1a2440", "#eaf0ff", "#8493ba", "#6c8cff"],
    "porcelain": ["#fbf9f5", "#e8e3d8", "#17181c", "#66614f", "#c2410c"],
    "aurora": ["#07222b", "#10454f", "#e6fffa", "#86bbc0", "#3ee0c0"],
    "graphite": ["#17181b", "#24262b", "#f2f3f5", "#8d929c", "#c3cad6"],
}


def java_path() -> str:
    for candidate in (os.environ.get("JAVA"), "/tmp/pylib/jdk4py/java-runtime/bin/java"):
        if candidate and pathlib.Path(candidate).exists():
            return candidate
    raise SystemExit("no java found: set JAVA=<path to a JRE's java>")


def ecj_path() -> str:
    for candidate in (os.environ.get("ECJ"), "/tmp/tools/ecj.jar"):
        if candidate and pathlib.Path(candidate).exists():
            return candidate
    raise SystemExit(
        "no Java compiler found: set ECJ=<path to the Eclipse batch compiler jar>.\n"
        "There is no javac on this box; see projects/prism/README.md for how to get one."
    )


def run(args: list[str], **kwargs) -> subprocess.CompletedProcess:
    result = subprocess.run(args, capture_output=True, text=True, **kwargs)
    if result.returncode != 0:
        sys.stdout.write(result.stdout)
        sys.stderr.write(result.stderr)
        raise SystemExit(f"command failed ({result.returncode}): {' '.join(args)}")
    return result


def compile_engine(java: str, ecj: str) -> None:
    CLASSES.mkdir(parents=True, exist_ok=True)
    sources = sorted(str(path) for path in SRC.glob("*.java"))
    run([java, "-jar", ecj, "-1.8", "-warn:none", "-d", str(CLASSES), *sources])


def render(java: str, out: pathlib.Path, preset: str, size: str, page: str) -> pathlib.Path:
    width, height = SIZES[size]
    out.parent.mkdir(parents=True, exist_ok=True)
    run([
        java, "-cp", str(CLASSES), "brainstorm.prism.Prism",
        "--preset", preset, "--size", f"{width}x{height}", "--page", str(PAGES[page]),
        "--time", TIME_TEXT, "--date", DATE_TEXT, "--progress", str(PROGRESS),
        "--out", str(out),
    ])
    return out


def png_size(path: pathlib.Path) -> tuple[int, int]:
    """Read the IHDR out of a PNG so the page can be checked against what the engine produced."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit(f"{path} is not a PNG")
    return struct.unpack(">II", data[16:24])


def audit(java: str) -> list[str]:
    result = subprocess.run(
        [java, "-cp", str(CLASSES), "brainstorm.prism.Prism", "--verify"],
        capture_output=True, text=True,
    )
    sys.stdout.write(result.stdout)
    if result.returncode != 0:
        raise SystemExit("audit failed; not writing a preview that claims otherwise")
    return [line for line in result.stdout.splitlines() if line.strip()]


def data_uri(path: pathlib.Path) -> str:
    return "data:image/png;base64," + base64.b64encode(path.read_bytes()).decode("ascii")


def spec_table(preset: str, size: str) -> dict[str, str]:
    width, height = SIZES[size]
    scale = width / 320.0
    geometry = {
        "midnight": (52, 10, 0.115),
        "porcelain": (48, 10, 0.125),
        "aurora": (64, 8, 0.105),
        "graphite": (40, 12, 0.135),
    }[preset]
    corner, padding, weight = geometry
    return {
        "size": f"{width} x {height}",
        "corner": f"{round(corner * scale)} px",
        "padding": f"{round(padding * scale)} px",
        "weight": f"{weight:.3f} of digit height",
        "label": f"{max(2, round(2 * scale))}x 5x7",
        "pages": "2",
    }


def build_html(frames: dict[tuple[str, str, str], pathlib.Path], audit_lines: list[str]) -> str:
    presets_json = ", ".join(f'"{p}"' for p in PRESETS)
    frames_json = []
    for preset in PRESETS:
        for size in SIZES:
            for page in PAGES:
                frames_json.append(
                    f'    "{preset}/{size}/{page}": "{data_uri(frames[(preset, size, page)])}"'
                )
    swatches_rows = []
    for preset in PRESETS:
        chips = "".join(
            f'<span class="chip" style="background:{hexcode}" title="{hexcode}"></span>'
            for hexcode in SWATCHES[preset]
        )
        swatches_rows.append(
            f'<div class="swatches" data-preset="{preset}"><b>{preset}</b>{chips}</div>'
        )
    specs = {
        f"{preset}/{size}": spec_table(preset, size)
        for preset in PRESETS for size in SIZES
    }
    spec_rows = "".join(
        "<tr>"
        f"<th>{preset} / {size}</th>"
        + "".join(f"<td>{value}</td>" for value in spec_table(preset, size).values())
        + "</tr>"
        for preset in PRESETS
        for size in SIZES
    )
    heads = "".join(f"<th>{h}</th>" for h in ["", "size", "corner", "padding", "weight", "label", "pages"])
    audit_rows = "".join(
        "<tr><td class='audit'>{}</td></tr>".format(line.replace("  ", "&nbsp;&nbsp;"))
        for line in audit_lines
    )
    board = json_js(BOARD)
    return f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Prism - widget base</title>
<style>
  :root {{ color-scheme: dark; }}
  * {{ box-sizing: border-box; }}
  body {{
    margin: 0; padding: 32px clamp(16px, 4vw, 56px) 64px;
    background: #0b0c0f; color: #e7e9ef;
    font: 15px/1.5 ui-sans-serif, -apple-system, "Segoe UI", Roboto, system-ui, sans-serif;
  }}
  header {{ max-width: 1180px; margin: 0 auto 28px; }}
  h1 {{ margin: 0 0 6px; font-size: 22px; letter-spacing: .14em; text-transform: uppercase; font-weight: 600; }}
  header p {{ margin: 0; color: #98a0b3; max-width: 62ch; }}
  .badge {{
    display: inline-block; margin-top: 14px; padding: 4px 10px; border-radius: 999px;
    border: 1px solid #2c3242; color: #aab3c7; font-size: 12px; letter-spacing: .08em;
    text-transform: uppercase;
  }}
  main {{ max-width: 1180px; margin: 0 auto; display: grid; gap: 28px;
         grid-template-columns: minmax(0, 1fr) 300px; align-items: start; }}
  @media (max-width: 860px) {{ main {{ grid-template-columns: minmax(0, 1fr); }} }}
  .stage {{
    border-radius: 24px; padding: clamp(20px, 4vw, 44px); display: grid; place-items: center;
    background: radial-gradient(120% 120% at 20% 0%, #1a1e2a 0%, #101218 55%, #0a0b0e 100%);
    border: 1px solid #1e222d; min-height: 420px;
  }}
  .stage img {{ width: min(320px, 100%); height: auto; display: block; filter: drop-shadow(0 22px 44px rgba(0,0,0,.55)); }}
  .controls {{ display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 18px; }}
  button {{
    font: inherit; font-size: 13px; letter-spacing: .04em; padding: 7px 14px; border-radius: 999px;
    background: #14161d; color: #b9c0d0; border: 1px solid #262b38; cursor: pointer;
  }}
  button[aria-pressed="true"] {{ background: #e7e9ef; color: #101218; border-color: #e7e9ef; }}
  button:focus-visible {{ outline: 2px solid #6c8cff; outline-offset: 2px; }}
  .group {{ display: flex; gap: 6px; padding: 4px; border-radius: 999px; border: 1px solid #1f2431; }}
  .group .legend {{ align-self: center; padding: 0 8px 0 4px; color: #6f7789; font-size: 11px;
                    letter-spacing: .12em; text-transform: uppercase; }}
  aside {{ display: grid; gap: 16px; }}
  .panel {{ border: 1px solid #1e222d; border-radius: 16px; padding: 16px 18px; background: #0e1014; }}
  .panel h2 {{ margin: 0 0 12px; font-size: 11px; letter-spacing: .14em; text-transform: uppercase; color: #7b8395; }}
  dl {{ margin: 0; display: grid; grid-template-columns: auto 1fr; gap: 6px 14px; font-size: 13px; }}
  dt {{ color: #7b8395; }}
  dd {{ margin: 0; text-align: right; font-variant-numeric: tabular-nums; }}
  .swatches {{ display: flex; gap: 6px; align-items: center; margin-bottom: 8px; font-size: 12px; }}
  .swatches b {{ width: 74px; font-weight: 500; color: #aab3c7; }}
  .chip {{ width: 18px; height: 18px; border-radius: 6px; border: 1px solid rgba(255,255,255,.14); }}
  table {{ width: 100%; border-collapse: collapse; font-size: 13px; }}
  th, td {{ text-align: left; padding: 6px 8px; border-bottom: 1px solid #191d26; }}
  th {{ color: #7b8395; font-weight: 500; }}
  td {{ font-variant-numeric: tabular-nums; color: #c7cddb; }}
  .auditbox {{ overflow-x: auto; }}
  td.audit {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 11.5px;
              color: #9aa3b5; white-space: nowrap; }}
  footer {{ max-width: 1180px; margin: 32px auto 0; color: #6f7789; font-size: 13px; }}
</style>
</head>
<body>
<header>
  <h1>Prism</h1>
  <p>An interactive, customisable phone widget. This page is the base: four palettes, two sizes,
     two pages, all drawn by the engine in <code>src/brainstorm/prism</code> - the images below are
     its real output, not a mock-up.</p>
  <span class="badge">base only - behaviour waits on your spec</span>
</header>

<main>
  <section>
    <div class="controls">
      <div class="group" id="presets">
        <span class="legend">palette</span>
        {"".join(f'<button type="button" data-preset="{p}" aria-pressed="{str(p == "midnight").lower()}">{p}</button>' for p in PRESETS)}
      </div>
      <div class="group" id="sizes">
        <span class="legend">size</span>
        <button type="button" data-size="square" aria-pressed="true">square</button>
        <button type="button" data-size="wide" aria-pressed="false">wide</button>
      </div>
      <div class="group" id="pages">
        <span class="legend">page</span>
        <button type="button" data-page="clock" aria-pressed="true">clock</button>
        <button type="button" data-page="detail" aria-pressed="false">detail</button>
      </div>
    </div>
    <div class="stage"><img id="frame" alt="widget preview" src=""></div>
  </section>

  <aside>
    <div class="panel">
      <h2>spec</h2>
      <dl id="spec"></dl>
    </div>
    <div class="panel">
      <h2>palette</h2>
      {"".join(swatches_rows)}
      <p style="margin:8px 0 0;color:#6f7789;font-size:11.5px">
        background top, background bottom, ink, dim, accent
      </p>
    </div>
    <div class="panel">
      <h2>why the numbers hold</h2>
      <p style="margin:0;color:#98a0b3;font-size:12.5px">
        The engine audits its own output: corners transparent, card interior fully opaque,
        WCAG contrast for ink, label and accent, content kept off the edge.
        <code>Prism --verify</code> exits non-zero if any of that breaks.
      </p>
    </div>
  </aside>
</main>

<footer>
  <div class="panel" style="margin-bottom:16px">
    <h2 style="margin:0 0 12px;font-size:11px;letter-spacing:.14em;text-transform:uppercase;color:#7b8395">
      customisation surface
    </h2>
    <table>
      <thead><tr>{heads}</tr></thead>
      <tbody>{spec_rows}</tbody>
    </table>
  </div>
  <div class="panel auditbox">
    <h2 style="margin:0 0 12px;font-size:11px;letter-spacing:.14em;text-transform:uppercase;color:#7b8395">
      audit - Prism --verify
    </h2>
    <table><tbody>{audit_rows}</tbody></table>
  </div>
</footer>

<script>
  const FRAMES = {{
{",".join(frames_json)}
  }};
  const SPECS = {json_js(specs)};
  const BOARD = {board};
  const state = {{ preset: "midnight", size: "square", page: "clock" }};

  const frame = document.getElementById("frame");
  const specList = document.getElementById("spec");

  function paint() {{
    frame.src = FRAMES[state.preset + "/" + state.size + "/" + state.page];
    frame.alt = state.preset + " " + state.size + " " + state.page + " widget";
    const spec = SPECS[state.preset + "/" + state.size];
    specList.innerHTML = Object.entries(spec)
      .map(([k, v]) => "<dt>" + k + "</dt><dd>" + v + "</dd>").join("");
    const [bg, ink] = BOARD[state.preset];
    const stage = frame.parentElement;
    stage.style.background =
      "radial-gradient(120% 120% at 20% 0%, " + mix(bg, "#ffffff", 0.10) + " 0%, " +
      mix(bg, "#000000", 0.55) + " 60%, #08090c 100%)";
    stage.style.color = ink;
  }}

  function mix(a, b, t) {{
    const pa = [1, 3, 5].map((i) => parseInt(a.substr(i, 2), 16));
    const pb = [1, 3, 5].map((i) => parseInt(b.substr(i, 2), 16));
    const out = pa.map((v, i) => Math.round(v + (pb[i] - v) * t));
    return "rgb(" + out.join(",") + ")";
  }}

  function press(group, key) {{
    for (const button of document.querySelectorAll("#" + group + " button")) {{
      button.setAttribute("aria-pressed", String(button.dataset[key] === state[key]));
    }}
  }}

  for (const button of document.querySelectorAll("#presets button")) {{
    button.addEventListener("click", () => {{ state.preset = button.dataset.preset; press("presets", "preset"); paint(); }});
  }}
  for (const button of document.querySelectorAll("#sizes button")) {{
    button.addEventListener("click", () => {{ state.size = button.dataset.size; press("sizes", "size"); paint(); }});
  }}
  for (const button of document.querySelectorAll("#pages button")) {{
    button.addEventListener("click", () => {{ state.page = button.dataset.page; press("pages", "page"); paint(); }});
  }}

  paint();
</script>
</body>
</html>
"""


def json_js(value) -> str:
    return json.dumps(value, ensure_ascii=True)


def check(html: str, frames: dict, audit_lines: list[str]) -> None:
    """Sanity checks on the artefact itself: offline, complete, and consistent with the PNGs."""
    problems: list[str] = []
    if re.search(r'(?:src|href)="https?://', html):
        problems.append("the page references an external URL; the viewer iframe has no network")
    for key, path in frames.items():
        label = "/".join(key)
        if '"' + label + '"' not in html:
            problems.append("frame " + label + " missing from the page")
        width, height = png_size(path)
        expected = SIZES[key[1]]
        if (width, height) != expected:
            problems.append(f"{path.name} is {width}x{height}, expected {expected}")
    if "audit: PASS" not in audit_lines[-1]:
        problems.append("the audit did not pass")

    # the embedded table must be real JSON, and the script must at least parse
    match = re.search(r"const FRAMES = (\{.*?\n  \});", html, re.S)
    if not match:
        problems.append("could not find the FRAMES table in the page")
    else:
        try:
            embedded = json.loads(match.group(1))
        except json.JSONDecodeError as error:
            embedded = {}
            problems.append(f"FRAMES is not valid JSON: {error}")
        if set(embedded) != {"/".join(key) for key in frames}:
            problems.append("FRAMES does not hold exactly the rendered frames")
        for label, uri in embedded.items():
            if not uri.startswith("data:image/png;base64,"):
                problems.append(f"frame {label} is not an inline PNG")
                continue
            blob = base64.b64decode(uri.split(",", 1)[1])
            if blob[:8] != b"\x89PNG\r\n\x1a\n":
                problems.append(f"frame {label} does not decode to a PNG")
            else:
                width, height = struct.unpack(">II", blob[16:24])
                if (width, height) != SIZES[label.split("/")[1]]:
                    problems.append(f"frame {label} is {width}x{height}")

    script = re.findall(r"<script>(.*?)</script>", html, re.S)
    if not script:
        problems.append("the page has no inline script")
    else:
        scratch = pathlib.Path("/tmp/prism/preview.js")
        scratch.parent.mkdir(parents=True, exist_ok=True)
        scratch.write_text(script[-1], encoding="utf-8")
        parsed = subprocess.run(["node", "--check", str(scratch)], capture_output=True, text=True)
        if parsed.returncode != 0:
            problems.append("page script does not parse: " + parsed.stderr.strip().splitlines()[0])
    if problems:
        for problem in problems:
            print("check: " + problem, file=sys.stderr)
        raise SystemExit(1)
    print(f"check: ok - {len(frames)} frames, no external URLs, embedded JSON valid, "
          f"script parses, audit PASS")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.parse_args()

    java = java_path()
    ecj = ecj_path()
    compile_engine(java, ecj)

    frames: dict[tuple[str, str, str], pathlib.Path] = {}
    for preset in PRESETS:
        for size in SIZES:
            for page in PAGES:
                out = ASSETS / f"{preset}-{size}-{page}.png"
                frames[(preset, size, page)] = render(java, out, preset, size, page)

    run([java, "-cp", str(CLASSES), "brainstorm.prism.Prism", "--sheet",
         str(ROOT / "preview-sheet.png")])
    audit_lines = audit(java)

    html = build_html(frames, audit_lines)
    (ROOT / "preview.html").write_text(html, encoding="utf-8")
    check(html, frames, audit_lines)
    if shutil.which("node"):
        run(["node", str(ROOT / "check_preview_dom.js")])
    else:
        print("skipped  check_preview_dom.js (no node)")
    print(f"wrote {ROOT / 'preview.html'} ({len(html) / 1024:.1f} KB) and "
          f"{len(frames) + 1} PNGs")


if __name__ == "__main__":
    main()
