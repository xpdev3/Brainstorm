#!/usr/bin/env python3
"""Generates docs/index.html from the copy below.

Output is docs/index.html plus copies of the three renders next to it, because that folder is what
GitHub Pages serves. Keeping the images as separate files (rather than data URIs) means the page
stays around 10 KB and the renders get cached.

Re-run after changing copy or media:

    python3 site/build_site.py
"""

import hashlib
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
MEDIA = ROOT / "media"

# served straight from the Pages folder, so the download works from the deployed origin
VERSION = "1.2.3"
APK_FILE = "tiltsecret-%s.apk" % VERSION
APK_URL = APK_FILE
REPO_URL = "https://github.com/xpdev3/Brainstorm"
DRIVE_URL = "https://drive.google.com/drive/folders/1k0p0k1Cl3TwS7v8Zinb_FBaP7aRV05uS"




def main():
    DOCS.mkdir(exist_ok=True)
    for name in ("hero.jpg", "app.jpg", "reveal.jpg"):
        shutil.copyfile(MEDIA / name, DOCS / name)
    source = ROOT / APK_FILE
    if not source.exists():
        source = ROOT / "dist" / APK_FILE
    shutil.copyfile(source, DOCS / APK_FILE)

    # facts read straight from the shipped file, so the page cannot drift from the artifact
    apk_bytes = (DOCS / APK_FILE).read_bytes()
    apk_kb = "%.0f KB" % (len(apk_bytes) / 1024.0)
    apk_sha = hashlib.sha256(apk_bytes).hexdigest()
    apk_sha_short = apk_sha[:8] + "…" + apk_sha[-4:]

    hero = "hero.jpg"
    app = "app.jpg"
    reveal = "reveal.jpg"

    html = f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>TiltSecret — an anamorphic lock screen</title>
<meta name="description" content="Type a secret, get a wallpaper. Flat on the desk it is stripes; look along the glass from the charging port and the message stands up.">
<style>
  :root {{
    --bg:#080a0e; --panel:#10141b; --line:#232b38; --text:#e8edf4; --muted:#8a94a6;
    --accent:#3d7bff; --mono:ui-monospace,SFMono-Regular,Menlo,monospace;
  }}
  * {{ box-sizing:border-box; }}
  body {{
    margin:0; background:var(--bg); color:var(--text);
    font:16px/1.6 -apple-system,BlinkMacSystemFont,"Segoe UI",Inter,Roboto,sans-serif;
    -webkit-font-smoothing:antialiased;
  }}
  .wrap {{ max-width:1120px; margin:0 auto; padding:0 24px; }}
  header {{ padding:28px 0; border-bottom:1px solid var(--line); }}
  header .wrap {{ display:flex; align-items:center; justify-content:space-between; gap:16px; }}
  .logo {{ font-weight:700; letter-spacing:-.02em; font-size:19px; }}
  .logo span {{ color:var(--accent); }}
  nav a {{ color:var(--muted); text-decoration:none; margin-left:22px; font-size:14px; }}
  nav a:hover {{ color:var(--text); }}

  .hero {{ padding:86px 0 40px; }}
  .eyebrow {{ color:var(--accent); font:600 13px/1 var(--mono); letter-spacing:.14em;
              text-transform:uppercase; }}
  h1 {{ font-size:clamp(40px,6vw,68px); line-height:1.04; letter-spacing:-.035em;
        margin:18px 0 20px; font-weight:800; }}
  .lede {{ font-size:clamp(17px,2vw,21px); color:var(--muted); max-width:62ch; margin:0 0 32px; }}
  .lede strong {{ color:var(--text); font-weight:600; }}
  .buttons {{ display:flex; flex-wrap:wrap; gap:12px; }}
  .btn {{ display:inline-flex; align-items:center; gap:10px; padding:14px 22px; border-radius:10px;
          text-decoration:none; font-weight:600; font-size:15px; border:1px solid transparent; }}
  .btn.primary {{ background:var(--accent); color:#fff; }}
  .btn.primary:hover {{ filter:brightness(1.08); }}
  .btn.ghost {{ border-color:var(--line); color:var(--text); background:var(--panel); }}
  .btn.ghost:hover {{ border-color:#38445a; }}
  .meta {{ color:#5d6779; font:13px/1.5 var(--mono); margin-top:16px; }}

  figure {{ margin:0; }}
  .shot {{ width:100%; border:1px solid var(--line); border-radius:16px; display:block; }}

  section {{ padding:74px 0; border-top:1px solid var(--line); }}
  h2 {{ font-size:clamp(26px,3.4vw,36px); letter-spacing:-.025em; margin:0 0 12px; }}
  .sub {{ color:var(--muted); max-width:64ch; margin:0 0 40px; }}

  .grid {{ display:grid; gap:22px; grid-template-columns:repeat(auto-fit,minmax(260px,1fr)); }}
  .card {{ background:var(--panel); border:1px solid var(--line); border-radius:14px; padding:24px; }}
  .card h3 {{ margin:0 0 8px; font-size:17px; }}
  .card p {{ margin:0; color:var(--muted); font-size:15px; }}
  .num {{ font:700 13px/1 var(--mono); color:var(--accent); letter-spacing:.1em; }}

  .split {{ display:grid; gap:44px; grid-template-columns:1.05fr .95fr; align-items:center; }}
  @media (max-width:820px) {{ .split {{ grid-template-columns:1fr; }} }}

  table {{ width:100%; border-collapse:collapse; font-size:15px; }}
  th,td {{ text-align:left; padding:13px 14px; border-bottom:1px solid var(--line); }}
  th {{ color:var(--muted); font-weight:600; font-size:13px; text-transform:uppercase;
        letter-spacing:.08em; }}
  td code {{ font:13px/1.4 var(--mono); color:#bcd0ff; }}

  pre {{ background:#0b0f16; border:1px solid var(--line); border-radius:12px; padding:20px;
         overflow:auto; font:13.5px/1.65 var(--mono); color:#c9d6ea; }}
  pre .c {{ color:#5d6779; }}

  footer {{ border-top:1px solid var(--line); padding:40px 0 70px; color:var(--muted); font-size:14px; }}
  footer a {{ color:var(--text); text-decoration:none; border-bottom:1px solid var(--line); }}
  a.inline {{ color:var(--text); }}
</style>
</head>
<body>
<header><div class="wrap">
  <div class="logo">Tilt<span>Secret</span></div>
  <nav>
    <a href="{REPO_URL}">GitHub</a>
    <a href="{DRIVE_URL}">Drive vault</a>
    <a href="{APK_URL}">APK</a>
  </nav>
</div></header>

<div class="wrap hero">
  <div class="eyebrow">pure core Java · 24-bit BMP · no dependencies</div>
  <h1>Type a secret.<br>Get a wallpaper that only tells it at an angle.</h1>
  <p class="lede">Lay the phone flat and it is softly striped noise. Put your eye down by the
  charging port and the message <strong>stands up off the glass</strong> — correct proportions,
  correct kerning, floating above the desk. One 7.7 MB BMP from 1 889 lines of Java.</p>
  <div class="buttons">
    <a class="btn primary" href="{APK_URL}">Download the APK · {apk_kb}</a>
    <a class="btn ghost" href="{REPO_URL}">Read the source</a>
  </div>
  <p class="meta">Android 5.0+ · signed v1+v2+v3 · package brainstorm.tiltsecret · v{VERSION}</p>
</div>

<div class="wrap" style="padding-bottom:30px">
  <figure><img class="shot" src="{hero}" alt="The wallpaper, the same file seen from the viewing position, and the Android app"></figure>
</div>

<section><div class="wrap">
  <h2>The trick is one matrix</h2>
  <p class="sub">Every wallpaper pixel is an inverse raycast. For a given pixel, a ray leaves the
  eye position, hits the virtual billboard behind the desk, and asks: which glyph lives there?
  Because the mapping is projective, the message is drawn pre-distorted on the glass and
  un-distorts only from that one point of view.</p>
  <div class="grid">
    <div class="card"><div class="num">01</div><h3>Canvas</h3>
      <p>A 900 × 581 virtual billboard, sized so glyphs are square from the eye. A hand-packed
      5 × 7 font, greedy word wrap, auto-fitted glyph scale.</p></div>
    <div class="card"><div class="num">02</div><h3>Camouflage</h3>
      <p>A multi-source BFS distance field around the ink becomes contour bands, so the distortion
      reads as deliberate pattern instead of smeared letters.</p></div>
    <div class="card"><div class="num">03</div><h3>Raycast</h3>
      <p>2 × 2 supersampled inverse projection per pixel, then a hand-written little-endian 24-bit
      BMP writer — no ImageIO, no AWT, no JARs.</p></div>
  </div>
</div></section>

<section><div class="wrap split">
  <figure><img class="shot" src="{reveal}" alt="Simulated view from the eye position"></figure>
  <div>
    <h2>What your eye actually gets</h2>
    <p class="sub">This is not a mock-up: it is the shipped wallpaper sampled by rays from the
    documented viewing position — 120 mm behind the port, 35 mm above the desk — so it reproduces
    exactly what a camera there would record. The glass foreshortens into a trapezoid and the
    message snaps upright.</p>
    <p class="sub" style="margin:0">Tilt 16.3° at the port, 7.3° at the top; the billboard stands
    45.2 mm tall in virtual space.</p>
  </div>
</div></section>

<section><div class="wrap split">
  <div>
    <h2>The Android app</h2>
    <p class="sub">The same <code style="font-family:var(--mono)">Renderer</code> class the CLI uses.
    Type a message, cycle five themes, render at the device's own pixel size on a background thread,
    then hand the bitmap to <code style="font-family:var(--mono)">WallpaperManager</code> — or save
    the .bmp, which is byte-identical to the desktop output.</p>
    <div class="card" style="margin-top:22px">
      <h3>Built without Android Studio</h3>
      <p>The APK is produced by <code style="font-family:var(--mono)">tools/apk/build_apk.py</code>:
      ECJ compiles against hand-written framework stubs, D8 dexes the result, <code>aapt2</code>
      links the manifest and the resource table, <code>apksigner</code> signs v1+v2+v3. No SDK, no
      Gradle, no android.jar.</p>
    </div>
  </div>
  <figure><img class="shot" src="{app}" alt="TiltSecret app screenshot"></figure>
</div></section>

<section><div class="wrap">
  <h2>Verified, not assumed</h2>
  <p class="sub">Every number below was produced by running the code in this repository.</p>
  <table>
    <tr><th>check</th><th>result</th></tr>
    <tr><td>Desktop render, 1080 × 2400</td><td><code>7 776 054 B</code>, stride 3240, 0.37 s</td></tr>
    <tr><td>Same render after the Renderer refactor</td><td><code>byte-identical</code> to the archived release</td></tr>
    <tr><td>ChirpDrop modem round trip</td><td><code>"SEC-KEY:77A9-F012"</code> exact, clean and at ±4000 noise</td></tr>
    <tr><td>APK signature</td><td><code>v1 ✓ v2 ✓ v3 ✓</code> (<code>apksigner verify</code>), sha256 {apk_sha_short}</td></tr>
    <tr><td>APK the installer accepts</td><td>manifest and <code>resources.arsc</code> built by <code>aapt2</code>, packaged and aligned, signed by <code>apksigner</code> — the hand-written encoder whose output Android refused in 1.2.2 is no longer on the path</td></tr>
    <tr><td>Binary manifest</td><td><code>aapt2 dump badging</code> reads back name, version, sdk, permission, activity</td></tr>
    <tr><td>Framework API audit</td><td>59 <code>android/…</code> members in the dex, each checked against the platform API before signing</td></tr>
    <tr><td>Render smoke test</td><td>42 checks: 5 themes at 1080 × 2400, saved <code>.bmp</code> == previewed pixels, streamed export byte-identical, 7 glass-size cases, 13 awkward messages, 6 screen sizes</td></tr>
  </table>
</div></section>

<section><div class="wrap">
  <h2>Build it yourself</h2>
  <p class="sub">No dependencies — a JDK is the whole toolchain.</p>
<pre><span class="c"># the engine and the CLI</span>
javac -d out projects/tiltsecret/src/brainstorm/tilt/*.java
java  -cp out brainstorm.tilt.TiltSecret "STAY CURIOUS" --out secret.bmp

<span class="c"># the acoustic modem next door</span>
javac -d out projects/chirpdrop/src/ChirpDrop.java
java  -cp out ChirpDrop encode "SEC-KEY:77A9-F012" out.wav

<span class="c"># the APK (needs ECJ, D8, aapt2 and apksigner — see tools/apk/README.md)</span>
python3 tools/apk/build_apk.py --out dist/tiltsecret-1.2.3.apk</pre>
</div></section>

<footer><div class="wrap">
  <p>Source: <a href="{REPO_URL}">github.com/xpdev3/Brainstorm</a> ·
     Full documentation, deep dives and release artifacts: <a href="{DRIVE_URL}">the Drive vault</a></p>
  <p>TiltSecret and ChirpDrop — two experiments in doing hard things with nothing but core Java.</p>
</div></footer>
</body>
</html>
"""
    out = DOCS / "index.html"
    out.write_text(html, encoding="utf-8")
    print("wrote %s (%.0f KB)" % (out, out.stat().st_size / 1024))


if __name__ == "__main__":
    main()
