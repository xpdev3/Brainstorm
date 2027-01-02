#!/usr/bin/env python3
"""Build the Prism preview: render every preset with the Java engine, then inline it into one HTML file.

Run it after changing anything in ``src/brainstorm/prism``:

    export JAVA=/path/to/java ECJ=/path/to/ecj.jar
    python3 projects/prism/build_preview.py

It compiles the engine, renders every palette x size x page in both the full-colour and the accented
(tinted home screen) mode, keeps the PNGs in ``projects/prism/assets``, writes
``projects/prism/preview.html`` with the frames embedded as data URIs, and copies the audit table from
``Prism --verify`` into the page. Nothing in the page is fetched at runtime, so it works offline in the
workspace viewer.

The spec panel is not hand-written: it is piped out of ``Prism --describe``, so the page cannot
disagree with the engine that drew it.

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

PRESETS = ["midnight", "obsidian", "aurora", "porcelain", "sakura"]
SIZES = {"square": (320, 320), "wide": (320, 160)}
PAGES = {"clock": 0, "insight": 1}
MODES = {"colour": "", "tinted": "tinted"}
DATE_TEXT = "MON 29 DEC"
TIME_TEXT = "09:41"
PROGRESS = 62

# Colours that go with each preset on the page itself (background, ink) so the board feels composed.
BOARD = {
    "midnight": ("#0a0e1c", "#eef3ff"),
    "obsidian": ("#08090c", "#f5f7fa"),
    "aurora": ("#04191e", "#e8fffb"),
    "porcelain": ("#fcfaf6", "#16171b"),
    "sakura": ("#fff7f4", "#2a1720"),
}

SWATCHES = {  # background top, background bottom, ink, dim, accent, accent2, bloom
    "midnight": ["#0A0E1C", "#101A31", "#EEF3FF", "#94A3C8", "#6C8CFF", "#A98BFF", "#2A46B8"],
    "obsidian": ["#08090C", "#15171D", "#F5F7FA", "#9099A9", "#D6DEEA", "#9AA7BE", "#3C4557"],
    "aurora": ["#04191E", "#0A2B33", "#E8FFFB", "#8FC0C4", "#37E3C0", "#7C6BFF", "#0E8A78"],
    "porcelain": ["#FCFAF6", "#EEE7D9", "#16171B", "#6A6553", "#C2410C", "#E88B3C", "#FFD9A8"],
    "sakura": ["#FFF7F4", "#F3DED8", "#2A1720", "#7C5A60", "#D6336C", "#F2A05C", "#FFC9B8"],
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


def render(java: str, out: pathlib.Path, preset: str, size: str, page: str, mode: str) -> pathlib.Path:
    width, height = SIZES[size]
    out.parent.mkdir(parents=True, exist_ok=True)
    flags = [java, "-cp", str(CLASSES), "brainstorm.prism.Prism",
             "--preset", preset, "--size", f"{width}x{height}", "--page", str(PAGES[page]),
             "--time", TIME_TEXT, "--date", DATE_TEXT, "--progress", str(PROGRESS),
             "--out", str(out)]
    if mode == "tinted":
        flags.insert(-2, "--accented")
    run(flags)
    return out


def describe(java: str, preset: str, size: str, mode: str) -> dict[str, str]:
    """Ask the engine for the resolved numbers instead of keeping a second copy here."""
    width, height = SIZES[size]
    flags = [java, "-cp", str(CLASSES), "brainstorm.prism.Prism",
             "--preset", preset, "--size", f"{width}x{height}", "--describe"]
    if mode == "tinted":
        flags.insert(-1, "--accented")
    result = run(flags)
    spec: dict[str, str] = {}
    for line in result.stdout.splitlines():
        if "=" in line:
            key, value = line.split("=", 1)
            spec[key.strip()] = value.strip()
    return spec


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


def frame_key(preset: str, size: str, page: str, mode: str) -> str:
    key = f"{preset}/{size}/{page}"
    return key + "/tinted" if mode == "tinted" else key


def build_html(frames: dict[tuple[str, str, str, str], pathlib.Path], specs: dict,
               audit_lines: list[str]) -> str:
    frames_json = []
    for preset in PRESETS:
        for size in SIZES:
            for page in PAGES:
                for mode in MODES:
                    key = frame_key(preset, size, page, mode)
                    frames_json.append(
                        f'    "{key}": "{data_uri(frames[(preset, size, page, mode)])}"'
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

    spec_rows = "".join(
        "<tr>"
        f"<th>{preset} / {size}</th>"
        f"<td>{specs[f'{preset}/{size}/colour'].get('corner', '')}</td>"
        f"<td>{specs[f'{preset}/{size}/colour'].get('padding', '')}</td>"
        f"<td>{specs[f'{preset}/{size}/colour'].get('weight', '')}</td>"
        f"<td>{specs[f'{preset}/{size}/colour'].get('tracking', '')}</td>"
        f"<td>{specs[f'{preset}/{size}/colour'].get('shadow', '')}</td>"
        "</tr>"
        for preset in PRESETS
        for size in SIZES
    )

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
<title>Prism - premium widget engine</title>
<style>
  :root {{ color-scheme: dark; }}
  * {{ box-sizing: border-box; }}
  body {{
    margin: 0; padding: 32px clamp(16px, 4vw, 56px) 64px;
    background: #08090c; color: #e7e9ef;
    font: 15px/1.5 ui-sans-serif, -apple-system, "Segoe UI", Roboto, system-ui, sans-serif;
    -webkit-font-smoothing: antialiased;
  }}
  header {{ max-width: 1180px; margin: 0 auto 28px; }}
  h1 {{ margin: 0 0 8px; font-size: 13px; letter-spacing: .34em; text-transform: uppercase;
        font-weight: 600; color: #8b93a5; }}
  header .lede {{ margin: 0; font-size: clamp(22px, 3.4vw, 34px); line-height: 1.15;
                 letter-spacing: -.02em; font-weight: 650; max-width: 24ch; }}
  header p.body {{ margin: 14px 0 0; color: #98a0b3; max-width: 66ch; }}
  .badge {{
    display: inline-block; margin-top: 16px; padding: 5px 12px; border-radius: 999px;
    border: 1px solid #262b38; color: #aab3c7; font-size: 11px; letter-spacing: .14em;
    text-transform: uppercase;
  }}
  main {{ max-width: 1180px; margin: 0 auto; display: grid; gap: 28px;
         grid-template-columns: minmax(0, 1fr) 310px; align-items: start; }}
  @media (max-width: 900px) {{ main {{ grid-template-columns: minmax(0, 1fr); }} }}
  .stage {{
    border-radius: 28px; padding: clamp(24px, 5vw, 56px); display: grid; place-items: center;
    background: radial-gradient(120% 120% at 20% 0%, #16181f 0%, #0e1014 55%, #08090c 100%);
    border: 1px solid #1b1f29; min-height: 440px;
    transition: background .4s ease;
  }}
  .stage img {{ width: min(320px, 100%); height: auto; display: block; }}
  .controls {{ display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 18px; }}
  button {{
    font: inherit; font-size: 12.5px; letter-spacing: .05em; padding: 8px 14px; border-radius: 999px;
    background: #101319; color: #b9c0d0; border: 1px solid #232836; cursor: pointer;
    transition: background .16s ease, color .16s ease, border-color .16s ease;
  }}
  button:hover {{ border-color: #333a4b; }}
  button[aria-pressed="true"] {{ background: #e7e9ef; color: #0b0c10; border-color: #e7e9ef; }}
  button:focus-visible {{ outline: 2px solid #6c8cff; outline-offset: 2px; }}
  .group {{ display: flex; gap: 4px; padding: 4px; border-radius: 999px; border: 1px solid #1c212c; }}
  .group .legend {{ align-self: center; padding: 0 9px 0 6px; color: #6f7789; font-size: 10.5px;
                    letter-spacing: .16em; text-transform: uppercase; }}
  aside {{ display: grid; gap: 14px; }}
  .panel {{ border: 1px solid #1b1f29; border-radius: 18px; padding: 16px 18px; background: #0c0e13; }}
  .panel h2 {{ margin: 0 0 12px; font-size: 10.5px; letter-spacing: .16em; text-transform: uppercase;
               color: #7b8395; }}
  dl {{ margin: 0; display: grid; grid-template-columns: auto 1fr; gap: 7px 14px; font-size: 12.5px; }}
  dt {{ color: #7b8395; }}
  dd {{ margin: 0; text-align: right; font-variant-numeric: tabular-nums; }}
  .swatches {{ display: flex; gap: 5px; align-items: center; margin-bottom: 9px; font-size: 11.5px; }}
  .swatches b {{ width: 78px; font-weight: 500; color: #aab3c7; }}
  .chip {{ width: 16px; height: 16px; border-radius: 5px; border: 1px solid rgba(255,255,255,.14); }}
  table {{ width: 100%; border-collapse: collapse; font-size: 12.5px; }}
  th, td {{ text-align: left; padding: 6px 8px; border-bottom: 1px solid #161a22; }}
  th {{ color: #7b8395; font-weight: 500; }}
  td {{ font-variant-numeric: tabular-nums; color: #c7cddb; }}
  .auditbox {{ overflow-x: auto; }}
  td.audit {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 11px;
              color: #9aa3b5; white-space: nowrap; }}
  footer {{ max-width: 1180px; margin: 32px auto 0; color: #6f7789; font-size: 12.5px; }}
  footer .panel {{ margin-bottom: 14px; }}
  a {{ color: #9db6ff; }}
  .install {{ display: flex; flex-wrap: wrap; align-items: center; gap: 8px 16px; margin: 20px 0 0; }}
  .install a.apk {{ display: inline-block; padding: 11px 22px; border-radius: 999px;
                   background: #6c8cff; color: #0a0e1c; font-weight: 600; font-size: 13.5px;
                   text-decoration: none; letter-spacing: 0.01em; }}
  .install a.apk:hover {{ background: #8ba4ff; }}
  .install span {{ color: #94a3c8; font-size: 12.5px; }}
</style>
</head>
<body>
<header>
  <h1>Prism 2</h1>
  <p class="lede">A widget engine that draws its own glass.</p>
  <p class="body">Every frame below is real output from <code>src/brainstorm/prism</code> &mdash; five
     palettes, two sizes, two pages, in both full colour and the monochrome tinted mode a themed home
     screen forces on you. No image library, no font file: the ring, the type and the grain are
     computed as pixels.</p>
  <span class="badge">five palettes &middot; material pass &middot; audited</span>
  <div class="install">
    <a class="apk" href="prism-1.2.0.apk">Download the APK</a>
    <span>1.2.0 &middot; 205 KB &middot; Android 8 and later &middot; the same renderer, drawing the
      card on your home screen every minute &mdash; plus four home-screen cards and the 52-week tracker they belong to</span>
  </div>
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
        <button type="button" data-page="insight" aria-pressed="false">insight</button>
      </div>
      <div class="group" id="modes">
        <span class="legend">mode</span>
        <button type="button" data-mode="colour" aria-pressed="true">colour</button>
        <button type="button" data-mode="tinted" aria-pressed="false">tinted</button>
      </div>
    </div>
    <div class="stage"><img id="frame" alt="widget preview" src=""></div>
  </section>

  <aside>
    <div class="panel">
      <h2>resolved spec</h2>
      <dl id="spec"></dl>
    </div>
    <div class="panel">
      <h2>palette</h2>
      {"".join(swatches_rows)}
      <p style="margin:10px 0 0;color:#6f7789;font-size:11px;line-height:1.5">
        ramp top &middot; ramp bottom &middot; ink &middot; dim &middot; accent &middot; accent
        partner &middot; bloom
      </p>
    </div>
    <div class="panel">
      <h2>what the numbers mean</h2>
      <p style="margin:0;color:#98a0b3;font-size:12px;line-height:1.55">
        <code>light</code> is the measured brightness difference between the top and bottom of the
        card: a positive value is the sun. <code>inset</code> keeps content off the edge.
        The engine audits itself and <code>Prism --verify</code> exits non-zero if any line breaks.
      </p>
    </div>
  </aside>
</main>

<footer>
  <div class="panel" style="margin-bottom:14px">
    <h2 style="margin:0 0 12px">customisation surface</h2>
    <table>
      <thead><tr><th></th><th>corner</th><th>padding</th><th>clock weight</th><th>tracking</th><th>shadow</th></tr></thead>
      <tbody>{spec_rows}</tbody>
    </table>
  </div>
  <div class="panel auditbox">
    <h2 style="margin:0 0 12px">audit &mdash; Prism --verify</h2>
    <table><tbody>{audit_rows}</tbody></table>
  </div>
  <p style="margin:16px 2px 0">
    The material follows one light from above: a vertical ramp, a radial bloom behind the glass, a
    sheen capped near 10%, one light edge line on top and one dark line underneath, about 2% grain,
    and a shadow short enough to read as resting rather than floating. The tinted frames exist
    because iOS 26 can take a widget's colour away; the layout has to carry the hierarchy alone.
  </p>
</footer>

<script>
  const FRAMES = {{
{",".join(frames_json)}
  }};
  const SPECS = {json_js(specs)};
  const BOARD = {board};
  const state = {{ preset: "midnight", size: "square", page: "clock", mode: "colour" }};

  const frame = document.getElementById("frame");
  const specList = document.getElementById("spec");

  function paint() {{
    const key = state.preset + "/" + state.size + "/" + state.page +
      (state.mode === "tinted" ? "/tinted" : "");
    frame.src = FRAMES[key];
    frame.alt = state.preset + " " + state.size + " " + state.page +
      (state.mode === "tinted" ? " tinted" : "") + " widget";
    const spec = SPECS[state.preset + "/" + state.size + "/" + state.mode];
    specList.innerHTML = Object.entries(spec)
      .map(([k, v]) => "<dt>" + k + "</dt><dd>" + v + "</dd>").join("");
    const [bg, ink] = BOARD[state.preset];
    const stage = frame.parentElement;
    const tinted = state.mode === "tinted";
    stage.style.background = tinted
      ? "radial-gradient(120% 120% at 20% 0%, #22242b 0%, #14161b 55%, #0a0b0e 100%)"
      : "radial-gradient(120% 120% at 20% 0%, " + mix(bg, "#ffffff", 0.16) + " 0%, " +
        mix(bg, "#000000", 0.52) + " 58%, #08090c 100%)";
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
  for (const button of document.querySelectorAll("#modes button")) {{
    button.addEventListener("click", () => {{ state.mode = button.dataset.mode; press("modes", "mode"); paint(); }});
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
        label = frame_key(*key)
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
        if set(embedded) != {frame_key(*key) for key in frames}:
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

    frames: dict[tuple[str, str, str, str], pathlib.Path] = {}
    specs: dict[str, dict[str, str]] = {}
    for preset in PRESETS:
        for size in SIZES:
            for mode in MODES:
                specs[f"{preset}/{size}/{mode}"] = describe(java, preset, size, mode)
            for page in PAGES:
                for mode in MODES:
                    suffix = "-tinted" if mode == "tinted" else ""
                    out = ASSETS / f"{preset}-{size}-{page}{suffix}.png"
                    frames[(preset, size, page, mode)] = render(java, out, preset, size, page, mode)

    run([java, "-cp", str(CLASSES), "brainstorm.prism.Prism", "--sheet",
         str(ROOT / "preview-sheet.png")])
    audit_lines = audit(java)

    html = build_html(frames, specs, audit_lines)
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
