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
PRISM_APK = "prism-1.1.0.apk"
DOCS = ROOT / "docs"
MEDIA = ROOT / "media"

# served straight from the Pages folder, so the download works from the deployed origin
VERSION = "1.3.1"
APK_FILE = "tiltsecret-%s.apk" % VERSION
APK_URL = APK_FILE
REPO_URL = "https://github.com/xpdev3/Brainstorm"
DRIVE_URL = "https://drive.google.com/drive/folders/1k0p0k1Cl3TwS7v8Zinb_FBaP7aRV05uS"




def main():
    DOCS.mkdir(exist_ok=True)
    for name in ("hero.jpg", "app.jpg", "reveal.jpg"):
        shutil.copyfile(MEDIA / name, DOCS / name)
    # the live illusion: the renderer, the hidden billboard it samples, and the GIF fallback
    for name in ("illusion.js", "illusion-billboard.png", "illusion-meta.js", "illusion-loop.gif"):
        source = ROOT / "site" / name if (ROOT / "site" / name).exists() else None
        if source is None:
            source = MEDIA / name if (MEDIA / name).exists() else DOCS / name
        if not source.exists():
            raise SystemExit("missing %s — run tools/preview/make_illusion_assets.py and"
                             " tools/preview/make_loop_gif.py" % name)
        if source.resolve() != (DOCS / name).resolve():
            shutil.copyfile(source, DOCS / name)
    shutil.copyfile(MEDIA / "calibres.png", DOCS / "calibres.png")
    wall_kb = {}
    for theme in ("slate", "sculpt", "dusk", "veil"):
        path = DOCS / "wallpapers" / ("%s-1080x2400.png" % theme)
        if not path.exists():
            raise SystemExit("missing %s — run tools/preview/make_calibres.py" % path)
        wall_kb[theme] = "%.0f KB" % (path.stat().st_size / 1024.0)
    for png in sorted((DOCS / "wallpapers").glob("*.png")):
        png.stat()                      # produced by tools/preview/make_calibres.py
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
<script>document.documentElement.classList.add("js");</script>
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

  .stage {{ display:grid; gap:22px; grid-template-columns:180px 1fr; align-items:stretch; }}
  @media (max-width:760px) {{ .stage {{ grid-template-columns:1fr; }} }}
  .glass {{ display:flex; flex-direction:column; gap:10px; }}
  .glass canvas {{ width:100%; border:1px solid var(--line); border-radius:14px; display:block;
                   background:#0b0f16; }}
  .glass .cap, .viewcap {{ color:var(--muted); font:12.5px/1.5 var(--mono); }}
  .view {{ display:flex; flex-direction:column; gap:12px; }}
  .view canvas {{ width:100%; border:1px solid var(--line); border-radius:16px; display:block;
                  background:#07080a; aspect-ratio:1.55; touch-action:none; cursor:crosshair; }}
  .chips {{ display:flex; flex-wrap:wrap; gap:8px; align-items:center; }}
  .chips button {{ background:var(--panel); color:var(--muted); border:1px solid var(--line);
                   border-radius:999px; padding:7px 14px; font:13px/1 var(--mono); cursor:pointer; }}
  .chips button[aria-pressed="true"] {{ color:#fff; border-color:var(--accent); }}
  .readout {{ color:var(--muted); font:12.5px/1.6 var(--mono); margin:0; }}
  .readout b {{ color:var(--text); font-weight:600; }}
  .loopfallback {{ margin:0; }}
  .loopfallback figcaption {{ color:var(--muted); font:12.5px/1.6 var(--mono); margin-top:10px; }}
  .loopfallback img {{ max-width:520px; }}
  /* the GIF is the fallback: if the inline script runs, the live canvas takes over */
  html.js .loopfallback {{ display:none; }}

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

<section id="illusion"><div class="wrap">
  <h2>Watch the message stand up</h2>
  <p class="sub">Left: the file that goes on the glass — stripes, contour bands, and a shape that
  only makes sense from one place. Right: the same wallpaper seen from your eye. It moves because
  the projection moves: the page runs the engine's own raycast in JavaScript, with the exported
  ink mask and distance field as input. Drag across the frame to put your eye where you like, pause
  it, or leave it running. On the phone this is a still image — a lock screen cannot animate — so
  this is the one place the illusion is allowed to move.</p>

  <div class="stage">
    <div class="glass">
      <canvas id="glass" width="180" height="400" aria-label="The wallpaper as printed on the glass"></canvas>
      <p class="cap">on the glass<br>1080 × 2400</p>
    </div>
    <div class="view">
      <canvas id="view" width="720" height="464" aria-label="The wallpaper seen from the reader's eye position"></canvas>
      <div class="chips" id="themes"></div>
      <div class="chips"><button type="button" id="playpause" aria-pressed="false">pause</button>
        <button type="button" id="reseteye">back to the readable eye</button></div>
      <p class="readout" id="readout">eye <b>120 mm</b> behind the port, <b>35 mm</b> above the desk</p>
    </div>
  </div>

  <figure class="loopfallback" style="margin-top:26px">
    <img class="shot" src="illusion-loop.gif?v=4" alt="The eye drift: the message resolving out of stripes and dissolving again">
    <figcaption>The same twelve seconds, rendered to a GIF by <code style="font-family:var(--mono)">tools/preview/make_loop_gif.py</code> — shown when the canvas above cannot run.</figcaption>
  </figure>

  <p class="sub" style="margin:40px 0 0">Two things the model says, and the build check measures.
  <strong>At the design eye the frame is pixel-identical to the engine's canvas</strong> — the
  JavaScript render and the Java render differ by zero, channel by channel, over 162 000 pixels.
  And the illusion is <em>fragile by design</em>: raise the eye to twice the height and the frame
  is a uniform zoom of the same phone, but the letters are stretched ×2.0 vertically, so they stop
  being letters. That is why the app prints the viewing position on the export screen.</p>
</div></section>

<section id="calibres"><div class="wrap">
  <h2>One dial, four calibres</h2>
  <p class="sub">The projection preserves contrast: whatever the letters are worth at the design
  eye, they are worth at a flat glance too. So <strong>"hides better" and "shows quieter" are the
  same dial</strong> — there is no setting that is both invisible and blinding. What can change is
  the <em>look</em>: a wide soft halo instead of hard contour rings, and three ink treatments. Each
  row below is the shipped engine at 1080 × 2400, measured by
  <code style="font-family:var(--mono)">tools/preview/make_calibres.py</code>, and downloadable as a
  PNG you can set on a phone today — no APK needed.</p>

  <figure><img class="shot" src="calibres.png?v=5" alt="Four camouflage calibres: the wallpaper, the view from the eye, and the measured contrast of each"></figure>

  <div class="grid" style="margin-top:26px">
    <div class="card"><h3>sculpt</h3>
      <p>Soft halo, solid ink: 75% stroke contrast where the original had 79%, and no hard hexagon
      — the letters look printed rather than plotted.</p>
      <p style="margin-top:14px"><a class="inline" href="wallpapers/sculpt-1080x2400.png" download>1080 × 2400 PNG · {wall_kb["sculpt"]}</a></p></div>
    <div class="card"><h3>dusk</h3>
      <p>The ink is diced into 8 px horizontal bands. From the eye the bands are compressed below a
      pixel and merge; from a glance the words read as weave. 39%.</p>
      <p style="margin-top:14px"><a class="inline" href="wallpapers/dusk-1080x2400.png" download>1080 × 2400 PNG · {wall_kb["dusk"]}</a></p></div>
    <div class="card"><h3>veil</h3>
      <p>Ink at the background's own luminance: the shape survives only as colour. Quietest of the
      four, 18% — the message is a warm shadow until you line up.</p>
      <p style="margin-top:14px"><a class="inline" href="wallpapers/veil-1080x2400.png" download>1080 × 2400 PNG · {wall_kb["veil"]}</a></p></div>
  </div>

  <p class="sub" style="margin:26px 0 0">These are 1080 × 2400. For a different screen, render your
  own size — <code style="font-family:var(--mono)">java -cp out brainstorm.tilt.TiltSecret "STAY
  CURIOUS" --theme dusk --wpx 1440 --hpx 3120 --out mine.bmp</code> — and set the result with
  "original / do not crop".</p>

  <p class="sub" style="margin:18px 0 0">All three are new themes in the engine —
  <code style="font-family:var(--mono)">--theme sculpt|dusk|veil</code> — and in the live demo above.
  The five 1.2.3 themes are untouched: <code style="font-family:var(--mono)">--theme paper</code>
  still writes the byte-identical file it wrote before.</p>
</div></section>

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
  <div>
    <h2>The Android app</h2>
    <p class="sub">The same <code style="font-family:var(--mono)">Renderer</code> class the CLI uses.
    Type a message, cycle eight themes, render at the device's own pixel size on a background thread,
    then hand the bitmap to <code style="font-family:var(--mono)">WallpaperManager</code> — or save
    the .bmp, which is byte-identical to the desktop output.</p>
    <div class="card" style="margin-top:22px">
      <h3>Built without Android Studio</h3>
      <p>The APK is produced by <code style="font-family:var(--mono)">tools/apk/build_apk.py</code>:
      ECJ compiles against hand-written framework stubs, D8 dexes the result, <code>aapt2</code>
      links the manifest and the resource table, <code>apksigner</code> signs v1+v2+v3. No SDK, no
      Gradle, no android.jar.</p>
      <p>For 1.3.x no D8 was available on the build machine (R8 is not published to Maven Central),
      so the new <code style="font-family:var(--mono)">Theme</code> class was assembled from smali
      into <code style="font-family:var(--mono)">classes.dex</code> on top of the 1.2.3 dex — every
      other class is byte-for-byte the shipped 1.2.3 one. The dex was then <em>executed</em> on the
      desktop and compared with the Java engine, sample for sample.</p>
      <p>1.3.0 shipped that class with an <code style="font-family:var(--mono)">invoke-direct</code>
      whose receiver was an int, and the phone's verifier rejected it at launch. That is why
      <code style="font-family:var(--mono)">tools/apk/verify/verifier.py</code> now exists: it
      re-implements the part of Android's verifier that matters here, and it rejects 1.3.0's dex
      while accepting 1.2.3's and this one's.</p>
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
    <tr><td>Camouflage dial</td><td>measured on the shipped engine: <code>slate 79%</code>, <code>sculpt 75%</code>, <code>dusk 39%</code>, <code>veil 18%</code> — glance and reveal agree to a tenth in every row</td></tr>
    <tr><td>The APK's dex vs Android's verifier</td><td><code>verifier.py</code>: 1.2.3 <code>OK</code>, 1.3.0 <code>rejected</code> (the launch crash), 1.3.1 <code>OK</code></td></tr>
    <tr><td>The APK's dex vs the Java engine</td><td><code>70 560</code> colours, the delegating constructor and <code>names()</code> sampled through the dex and through the Java class: <code>identical</code> (<code>tools/apk/verify</code>)</td></tr>
    <tr><td>Live illusion vs the engine</td><td><code>0</code> channel difference over 162 000 pixels (<code>tools/preview/check_illusion_js.py</code>)</td></tr>
    <tr><td>The illusion at the wrong eye</td><td>letters stretched <code>x1.00</code> at the design eye, <code>x2.00</code> at twice the eye height — measured, not asserted</td></tr>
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
python3 tools/apk/build_apk.py --out dist/tiltsecret-1.3.1.apk</pre>
</div></section>

<script src="illusion-meta.js?v=4"></script>
<script src="illusion.js?v=4"></script>
<script>
(function () {{
  var view = document.getElementById("view");
  var glass = document.getElementById("glass");
  var readout = document.getElementById("readout");
  if (!view || !glass || !window.TiltIllusion || !window.TiltIllusionMeta) {{ return; }}
  var THEMES = window.TiltIllusion.THEME_ORDER;
  var chips = document.getElementById("themes");
  var controller = window.TiltIllusion.mount(glass, view, "illusion-billboard.png?v=4", {{
    meta: window.TiltIllusionMeta,
    onChange: function (eye) {{
      readout.innerHTML = "eye <b>" + Math.round(eye.dist) + " mm</b> behind the port, <b>"
        + Math.round(eye.height) + " mm</b> above the desk";
    }}
  }});
  var pauseButton = document.getElementById("playpause");
  var paused = false;
  if (pauseButton) {{
    pauseButton.addEventListener("click", function () {{
      paused = !paused;
      controller.setPaused(paused);
      pauseButton.textContent = paused ? "play" : "pause";
      pauseButton.setAttribute("aria-pressed", paused ? "true" : "false");
    }});
  }}
  var resetButton = document.getElementById("reseteye");
  if (resetButton) {{
    resetButton.addEventListener("click", function () {{
      controller.setAnimated(false);
      paused = true;
      if (pauseButton) {{
        pauseButton.textContent = "play";
        pauseButton.setAttribute("aria-pressed", "true");
      }}
    }});
  }}
  THEMES.forEach(function (name, index) {{
    var button = document.createElement("button");
    button.type = "button";
    button.textContent = name;
    button.setAttribute("aria-pressed", index === 0 ? "true" : "false");
    button.addEventListener("click", function () {{
      Array.prototype.forEach.call(chips.children, function (other) {{
        other.setAttribute("aria-pressed", "false");
      }});
      button.setAttribute("aria-pressed", "true");
      controller.setTheme(name);
    }});
    chips.appendChild(button);
  }});
}}());
</script>

<footer><div class="wrap">
  <p>Source: <a href="{REPO_URL}">github.com/xpdev3/Brainstorm</a> ·
     Full documentation, deep dives and release artifacts: <a href="{DRIVE_URL}">the Drive vault</a></p>
  <p>TiltSecret and ChirpDrop — two experiments in doing hard things with nothing but core Java.</p>
  <p>Also here: <a href="placement365/">365 Placement Tracker</a> — a year of placement prep, installable
     from your phone's browser — and <a href="prism/">Prism</a>, a widget engine that draws its own
     glass, five palettes at a time, which since 1.1.0 carries that same year on your home screen:
     the clock card and a second card for how much of the year has gone.</p>
</div></footer>
</body>
</html>
"""
    out = DOCS / "index.html"
    out.write_text(html, encoding="utf-8")
    print("wrote %s (%.0f KB)" % (out, out.stat().st_size / 1024))

    publish_app()
    publish_prism()


def publish_app():
    """Copy the 365 Placement Tracker into docs/placement365 so it is served from the live site.

    The app is plain static files, so publishing is a copy. It lives at /placement365/ on the
    deployment, which is also where its service worker scope sits — that is what makes
    "Add to Home Screen" work straight from the link.
    """
    source = ROOT / "projects" / "placement365"
    target = DOCS / "placement365"
    required = ("index.html", "manifest.webmanifest", "sw.js")
    for name in required:
        if not (source / name).exists():
            raise SystemExit("missing %s — the tracker lives in projects/placement365" % name)

    if target.exists():
        shutil.rmtree(target)
    target.mkdir(parents=True)
    for name in required:
        shutil.copyfile(source / name, target / name)
    shutil.copytree(source / "icons", target / "icons")

    total = sum(path.stat().st_size for path in target.rglob("*") if path.is_file())
    print("wrote %s/ (%d files, %.0f KB)" % (target.relative_to(ROOT), len(list(target.rglob("*"))) - 1,
                                             total / 1024))


def publish_prism():
    """Copy the Prism preview and its APK into docs/prism so the widget is viewable *and* installable.

    The preview is one self-contained HTML file with its frames inlined as data URIs, so publishing
    is a copy — and there is nothing for the page to fetch. The APK is copied beside it, which is
    what the "Download the APK" button on that page points at.
    """
    source = ROOT / "projects" / "prism" / "preview.html"
    if not source.exists():
        raise SystemExit("missing projects/prism/preview.html — run projects/prism/build_preview.py")
    target = DOCS / "prism"
    target.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target / "index.html")
    size = (target / "index.html").stat().st_size
    print("wrote %s/index.html (%.0f KB)" % (target.relative_to(ROOT), size / 1024))

    apk = ROOT / "projects" / "prism" / "android" / PRISM_APK
    if apk.exists():
        shutil.copyfile(apk, target / PRISM_APK)
        print("wrote %s/%s (%.0f KB)" % (target.relative_to(ROOT), PRISM_APK,
                                         (target / PRISM_APK).stat().st_size / 1024))
    else:
        print("(no %s yet — run tools/apk/build_prism_apk.py to build it)" % PRISM_APK)


if __name__ == "__main__":
    main()
