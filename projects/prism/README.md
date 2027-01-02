# Prism — a customisable phone widget (base)

An interactive, customisable, premium-looking phone widget. This is the **base**: the drawing
engine, the customisation surface, and a preview you can click through. It does not yet decide what
the widget *does* — the behaviour, the data it shows and the final look wait for the spec.

![Four palettes, two sizes, two pages — rendered by the engine](preview-sheet.png)

Everything above came out of `src/brainstorm/prism`: four palettes across, the clock page on top,
the detail page on the wide size underneath.

---

## What the base is

| piece | what it does | file |
| --- | --- | --- |
| `Renderer` | draws one frame as ARGB pixels: card mask, gradient, rim, seven-segment clock, 5×7 labels, bar, page dots; 3× supersampled then averaged down | `Renderer.java` |
| `WidgetSpec` | the customisation surface: palette, size, corner, padding, stroke weight, label scale, four switches | `WidgetSpec.java` |
| `Palette` | five colours per look; four looks (midnight, porcelain, aurora, graphite) | `Palette.java` |
| `Glyphs` | 5×7 bit-packed font, 66 glyphs, no font file | `Glyphs.java` |
| `Audit` | measures the frame it just rendered: transparency, coverage, WCAG contrast, content margins | `Audit.java` |
| `Prism` | CLI: render one frame, a contact sheet, or run the audit as a build gate | `Prism.java` |
| `build_preview.py` | compiles, renders 16 frames, inlines them into `preview.html`, copies the audit in | `build_preview.py` |

No dependencies at all: no `android.graphics`, no `java.awt`, no image library. A frame is an
`int[]`, which is what `Bitmap.createBitmap(pixels, w, h, ARGB_8888)` wants on a phone and what the
CLI writes out as PNG through `java.util.zip.Deflater`.

### The customisation surface

| knob | range in the base | in the spec |
| --- | --- | --- |
| palette | 4 | `Palette` — background top/bottom, ink, dim, accent |
| size | anything; 320×320 and 320×160 shipped | `width`, `height` |
| corner radius | 40–64 px at 320 wide | `corner` |
| transparent margin | 8–12 px | `padding` |
| clock weight | 0.105–0.135 of digit height | `weight` |
| label scale | 2× the 5×7 font | `labelScale` |
| date / bar / dots | on or off | `showDate`, `showBar`, `showDots` |
| pages | 1 or 2 | `pages` |

Adding a look is one entry in `Palette.presets()` plus one branch in `WidgetSpec.byName()`.

---

## Run it

```bash
# with a JDK
javac -d out projects/prism/src/brainstorm/prism/*.java
java  -cp out brainstorm.prism.Prism --preset aurora --time 09:41 --date "MON 29 DEC" \
      --progress 62 --out aurora.png
```

```bash
# without a JDK — this box has no javac, so the engine is compiled with the Eclipse batch compiler
# (see "Getting a Java compiler" below)
java -jar ecj.jar -1.8 -warn:none -d /tmp/prism/classes projects/prism/src/brainstorm/prism/*.java
java -cp /tmp/prism/classes brainstorm.prism.Prism --verify      # build gate, exits 1 on failure
java -cp /tmp/prism/classes brainstorm.prism.Prism --sheet sheet.png
```

`--help` lists every flag. `--verify` audits four presets at four sizes and prints the numbers
below; `--sheet` writes the contact sheet at the top of this file.

### The preview page

`preview.html` is generated, self-contained (PNG data URIs, no network — the workspace viewer's
iframe has none) and lets you switch palette, size and page. Rebuild it with:

```bash
export JAVA=/path/to/java ECJ=/path/to/ecj.jar
python3 projects/prism/build_preview.py        # 16 frames + sheet + preview.html
```

The builder compiles the engine, renders every combination, writes `assets/*.png`, and refuses to
write the page unless `--verify` passes, the embedded JSON parses, the inline script parses under
`node --check`, and `check_preview_dom.js` can paint the page and switch all three controls against
a stub DOM.

---

## Verification

Measured, on this machine, with the engine above:

```
midnight   320x320  corners ok    solid 100.0%  card 85.8%  ink 15.1:1  label 5.6:1  accent 5.0:1  inset 11.3%  content 61.0%  PASS
porcelain  320x320  corners ok    solid 100.0%  card 86.1%  ink 15.3:1  label 5.4:1  accent 4.0:1  inset 11.3%  content 61.0%  PASS
aurora     320x320  corners ok    solid 100.0%  card 87.0%  ink 12.7:1  label 6.3:1  accent 6.4:1  inset 11.2%  content 61.2%  PASS
graphite   320x320  corners ok    solid 100.0%  card 84.3%  ink 14.8:1  label 5.3:1  accent 9.2:1  inset 11.1%  content 61.1%  PASS
midnight   320x160  corners ok    solid 100.0%  card 77.8%  ink 15.1:1  label 5.6:1  accent 5.0:1  inset 23.6%  content 52.1%  PASS
porcelain  320x160  corners ok    solid 100.0%  card 78.4%  ink 15.3:1  label 5.4:1  accent 4.0:1  inset 23.6%  content 52.1%  PASS
aurora     320x160  corners ok    solid 100.0%  card 79.0%  ink 12.7:1  label 6.3:1  accent 6.4:1  inset 22.9%  content 53.5%  PASS
graphite   320x160  corners ok    solid 100.0%  card 76.1%  ink 14.8:1  label 5.3:1  accent 9.2:1  inset 23.5%  content 52.2%  PASS
midnight   240x240  corners ok    solid 100.0%  card 85.0%  ink 15.1:1  label 5.6:1  accent 5.0:1  inset 11.6%  content 62.1%  PASS
porcelain  240x240  corners ok    solid 100.0%  card 85.3%  ink 15.3:1  label 5.4:1  accent 4.0:1  inset 11.6%  content 62.1%  PASS
aurora     240x240  corners ok    solid 100.0%  card 87.0%  ink 12.7:1  label 6.3:1  accent 6.4:1  inset 11.4%  content 62.3%  PASS
graphite   240x240  corners ok    solid 100.0%  card 84.4%  ink 14.8:1  label 5.3:1  accent 9.2:1  inset 11.7%  content 62.2%  PASS
midnight   160x160  corners ok    solid 100.0%  card 85.9%  ink 15.1:1  label 5.6:1  accent 5.0:1  inset 12.7%  content 63.3%  PASS
porcelain  160x160  corners ok    solid 100.0%  card 86.2%  ink 15.3:1  label 5.4:1  accent 4.0:1  inset 12.7%  content 63.3%  PASS
aurora     160x160  corners ok    solid 100.0%  card 87.1%  ink 12.7:1  label 6.3:1  accent 6.4:1  inset 12.5%  content 63.8%  PASS
graphite   160x160  corners ok    solid 100.0%  card 84.4%  ink 14.8:1  label 5.3:1  accent 9.2:1  inset 12.2%  content 64.2%  PASS
audit: PASS
```

What each column means, and what would fail it:

| column | meaning | gate |
| --- | --- | --- |
| `corners` | alpha at the four extreme pixels | must be 0 — the card is inset by `padding` and rounded |
| `solid` | share of the card's interior (two px in) that is fully opaque | must be 1.000; partial alpha is only legal on the rim |
| `card` | share of the frame the card covers | reported, not gated |
| `ink` | clock colour vs the card's mid-gradient | ≥ 7:1 |
| `label` | `dim` vs mid-gradient — the date, the inactive dot | ≥ 4.5:1 (WCAG AA body text) |
| `accent` | `accent` vs the card's lower edge, where the bar sits | ≥ 3:1 |
| `inset` | tightest gap between content and the card edge, as a share of card height | ≥ 1% |
| `content` | vertical span of everything drawn | reported, not gated |

Two palettes failed this the first time they were measured — porcelain's label was 3.2:1 and
graphite's 4.4:1 — and both `dim` colours were darkened until they passed. That is the point of the
audit: it caught a real legibility problem that a screenshot looked fine with.

The page builder adds its own checks: no external URLs anywhere in `preview.html`, all 16 frames
present, every embedded PNG decodes with the width and height the engine was asked for, and the last
audit line must read `audit: PASS`.

```console
$ node projects/prism/check_preview_dom.js
loaded     midnight square clock widget  (6 spec fields)
clicked    aurora wide detail widget
ok - paints on load, reacts to palette, size and page
```

**Not done here:** I could not open `preview.html` in a real browser — this sandbox has no Chromium
and the Playwright download is blocked — so the page is checked by parsing it and by running its
script against a stub DOM, not by looking at it. Layout and CSS are therefore unverified; the frames
inside it are the engine's own output and were inspected directly.

---

## What is deliberately not decided

The base stops before behaviour, because that is the part that needs your spec:

- **what the clock page shows besides the time** — the bar is wired to `--progress 0..100` and
  nothing else, so it can be battery, steps, a countdown, anything;
- **what the second page is** — right now it draws the date large and the time small as a
  placeholder that proves two pages exist;
- **what a tap does** — page cycling exists in the renderer (`pages`, `page`) but nothing feeds it;
- **the real look** — four palettes are a starting point, not a design.

## The Android question

A real home-screen widget means an `AppWidgetProvider` plus `RemoteViews`, which is far more
restricted than an activity: you cannot draw on a `RemoteViews` canvas, so the usual route is to
render with this `Renderer` to a `Bitmap` and set it as the view's image. That part is
straightforward — `Renderer` already outputs exactly the `int[]` that `Bitmap.createBitmap` takes.

What is **not** possible here is an installable APK. This box has no dexer — D8, R8, dx, dex2jar and
bundletool all fail to install from the registries reachable from here, and `tools/apk`'s route is
"build the dex, then verify it". So the Android wiring can be written and reviewed but not built or
installed from this environment. Say the word and I will write it as source with the packaging plan
spelled out, with no claim that an APK exists until one actually does.

## Getting a Java compiler

There is no `javac` in this sandbox and no JDK on PyPI (only `jdk4py`, which is a JRE). The working
route — used for every number above — is the Eclipse batch compiler that ships inside the VS Code
Java language server on npm:

```bash
curl -sO https://registry.npmjs.org/@vscjava/java-language-server/-/java-language-server-0.1.2.tgz
tar xzf java-language-server-0.1.2.tgz --wildcards \
    "package/server/plugins/org.eclipse.jdt.core.compiler.batch*.jar"
java -jar package/server/plugins/org.eclipse.jdt.core.compiler.batch_*.jar -version
# Eclipse Compiler for Java(TM) v20260224-0835, 3.45.0
```

3.3 MB, self-contained, compiles to Java 8 bytecode. Do not re-hunt for a dexer on this basis: this
jar produces `.class` files, not `.dex`.

## Layout

```
projects/prism/src/brainstorm/prism/   the engine (6 classes, no dependencies)
projects/prism/preview.html            generated: the interactive board
projects/prism/preview-sheet.png       generated: the contact sheet above
projects/prism/assets/                 generated: 16 frames, one per preset × size × page
projects/prism/build_preview.py        compiles, renders, inlines, checks
```
