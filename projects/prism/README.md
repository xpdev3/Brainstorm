# Prism — a widget engine that draws its own glass

An interactive, customisable phone widget, drawn pixel by pixel with no graphics library. This is
the engine plus a preview you can click through: five palettes, two sizes, two pages, and the
monochrome version a themed home screen forces on you.

**It is also an app now:** `android/prism-1.1.1.apk` (193 KB, Android 8+) puts the card on the home
screen as a real `AppWidgetProvider` — the same `Renderer`, drawing on the phone every minute — and
carries the year with it: the 52-week plan, this week's three deliverables, today's four tasks, the
DSA count and the streak. The clock is no longer the whole app.

![Five palettes, two sizes, two pages — rendered by the engine](preview-sheet.png)

Every frame above is real output from `src/brainstorm/prism`. Top row: the clock page. Bottom row:
the insight page, wide.

---

## What changed in the premium pass

The first build drew a two-stop vertical ramp, a flat 6% rim, a seven-segment clock and a 5×7 bitmap
label. It was honest and it looked like a gradient rectangle. This pass rebuilt the surface as a
*material* and replaced the typing:

| before | now |
| --- | --- |
| one vertical ramp | ramp + a radial **bloom** of wallpaper colour + a faint counter-tint + a capped **sheen** |
| flat 6% rim | **two-pixel edge**: one light line on top and left, one dark line on the bottom and right |
| crisp gradients | **grain** at about ±3 levels, deterministic, which kills banding on OLED |
| no depth below the card | a **short shadow** inside the transparent margin — tight enough to read as resting |
| flat bar | sunken groove, glow under the fill, gradient fill, pill-shaped page dots |
| 5×7 bitmap labels | a **stroke font**: glyphs as polylines drawn with round caps, so type is smooth at any size (the bitmap font is gone; it is in the history if you want it back) |
| progress only as a bar | a **ring** with a gradient sweep, round caps and the number fitted inside it |
| four palettes | five, each with an accent partner and a bloom colour |

### Where the rules came from

Design is not invented from nothing; these are the current sources the material follows.

- **Apple's Liquid Glass (iOS 26, June 2025)** — specular highlights, refracting edges, and the part
  that actually constrains a widget: when someone picks a Clear or Tinted home screen, the system
  takes your colour away and draws its own glass. So `--accented` renders that version too, where
  hierarchy comes from size and weight alone.
- **Figma's glassmorphism guide** — a glass panel is a vivid backdrop, a low-opacity fill, a thin
  light stroke and a soft shadow; the risk is always contrast, so the audit keeps measuring it.
- **Setproduct's 2027 notes on physical light** — one light source from above, a 1px light top edge
  and a 1px dark bottom edge (the layer most recreations skip), a sheen capped near 8–10% because 35%
  reads as plastic, texture down at 2%, a shadow short enough to look like contact, one accent colour,
  and depth on the frame with the data kept flat.
- **`affaan-m/ECC` → `skills/liquid-glass-design`** (GitHub) — the WidgetKit side: accented rendering
  mode, `widgetAccentable()`, and why the tinted version has to be designed rather than inherited.

## What the engine does now

### The material

`Material.background()` is a pure function of the palette and a position in the card, which is what
lets the audit subtract it:

1. **Ramp** — the palette's two stops, bright at the top, so there is one light and it is above.
2. **Bloom** — a wide ellipse of the palette's bloom colour in the upper left, up to 52% on a dark
   palette and 30% on a light one.
3. **Counter-tint** — the accent partner, at 16%/10%, in the lower right, so the card is not one flat
   glow.
4. **Sheen** — white, falling off by 62% of the height, capped at 11% (dark) and 30% (light).

Then, at final resolution: `Material.edge()` walks the alpha channel and lays a light line along every
edge that opens upward or leftward and a dark line along the ones that open downward or rightward;
`Material.grain()` adds ±3 levels of hashed noise; `Material.shadow()` blurs the card's own alpha,
pushes it down and composites it underneath, with the blur radius clamped by the padding so the
outermost pixels of the frame stay transparent.

### The type

`Strokes` holds every glyph as polylines in a 4×6 box — `"0,6 0,1.8 2,0 4,1.8 4,6;0.6,3.9 3.4,3.9"`
is an A. The renderer walks each polyline and draws a capsule per segment, so the same glyph is crisp
at 9px and at 90px and the weight is a parameter rather than a second font file. Tracking is a
parameter too: the widget sets 1.6–2.0 units, which is what makes a small label look considered
instead of cramped.

### The layout

- **Clock page, square** — the seven-segment clock, the tracked date under it, a slim bar at the
  bottom, page dots below.
- **Clock page, wide** — clock and date in the left column, ring on the right.
- **Insight page, square** — the ring centred with the number inside it, the label under, dots below.
- **Insight page, wide** — label and time in the left column, dots hanging off its left edge, ring on
  the right.

The ring's number is fitted to the hole it has to fit: `62` gets a big figure, `100` gets a smaller
one, and neither touches the stroke. There is no `%` glyph beside it — the ring *is* the percentage,
and repeating the sign pushed the number through the stroke on the wide card.

### The palettes

| name | surface | accent | character |
| --- | --- | --- | --- |
| `midnight` | `#0A0E1C → #101A31` | `#6C8CFF → #A98BFF` | deep blue-black, electric bloom |
| `obsidian` | `#08090C → #15171D` | `#D6DEEA → #9AA7BE` | near-black and silver, no colour to lean on |
| `aurora` | `#04191E → #0A2B33` | `#37E3C0 → #7C6BFF` | dark teal, mint into violet |
| `porcelain` | `#FCFAF6 → #EEE7D9` | `#C2410C → #E88B3C` | warm paper and terracotta |
| `sakura` | `#FFF7F4 → #F3DED8` | `#D6336C → #F2A05C` | blush paper and rose |

Each palette is seven colours: two ramp stops, ink, dim, accent, accent partner, bloom. Adding a look
is still one entry in `Palette.presets()`.

### The audit

`Prism --verify` renders and measures 25 frames — five palettes at four sizes, plus the accented
version of each at 320 — and exits non-zero if any line fails. It checks that the corners are
transparent, the interior is fully opaque, the clock clears 7:1 and the labels 4.5:1 (WCAG), the
accent clears 3:1, content stays off the edge, and — new in this pass — that the top of the card is
measurably brighter than the bottom, because the light is supposed to come from above.

```
midnight    320x320  corners ok  solid 100.0%  card 89.8%  ink 16.0:1  label 7.0:1
                     accent 5.6:1  inset 8.8%  content 64.9%  light 4.9  PASS
midnight  * 320x320  corners ok  solid 100.0%  card 89.8%  ink 16.7:1  label 8.9:1
                     accent 18.1:1  inset 8.8%  content 64.9%  light 2.8  PASS
audit: PASS
```

`*` marks the accented (tinted home screen) rendering.

---

## On a phone

`prism-1.1.1.apk` is not a screenshot of this page. The widget calls the same `Renderer.render()`,
gets the same `int[]`, and hands it to `Bitmap.createBitmap` — which is the one call the engine was
written for. Everything else in the app is plumbing.

| piece | what it does |
| --- | --- |
| `PrismWidgetProvider` | an `AppWidgetProvider`: for each card, reads the launcher's box, renders, pushes a `RemoteViews`, and taps open the app. Also owns the shared minute alarm and `refreshAll()`, which the tracker calls after every tick |
| `YearWidgetProvider` | the same provider, `page()` overridden: the year card instead of the clock. Two receivers, one alarm |
| `PrismFrame` | the two cards. The clock honours the system 12/24-hour setting and labels the date `MON 29 DEC`; the year card asks `Plan` for the share of the year and the week. Both are one render call |
| `PrismActivity` | three pages: **Tracker** (year, this week, today's tasks, DSA, streak), **Year** (all 52 weeks by phase, this week marked), **Widget** (five palettes, three previews, the pin) |
| `Roadmap` | the plan itself: 52 rows of phase, title and three deliverables, ported from the 365 tracker's `ROADMAP` — no calculation, so the web page and the app cannot disagree |
| `Plan` | calendar arithmetic: day of year, share of the year, *the plan's* week (not ISO), `previous()` for the streak walk |
| `Store` | the day records: `date,problems,tasks` per day in one `SharedPreferences` string; the same four bits the web app uses (`dsa`, `learn`, `revise`, `github`) and the same day-complete rule |
| `Bar`, `ChipView`, `TickView` | three small views drawn from `Paint` — a progress bar, an opaque palette swatch, a tick box. No drawables anywhere |
| `Settings` | one `SharedPreferences` string: which palette every Prism card wears |
| `res/layout/prism_widget.xml` | one `ImageView`, `fitXY` — a widget is one bitmap, so there is no layout to get wrong |
| `res/xml/prism_widget_info.xml`, `prism_year_info.xml` | resizable in both directions, `updatePeriodMillis="0"` |

**A tap never draws.** The renderer supersamples 3× and averages down, so a 640 px card costs about
400 ms on a desktop JVM — and 1.1.0 drew two widget cards plus three previews *inside the click
handler*, which is a second of frozen UI for one tick. Now a tap only repaints text; the cards are
pushed to a single background thread 150 ms later (so a burst of taps is one redraw), and the
previews are rendered there too and handed to their `ImageView`s with a generation counter, so a
palette tapped twice quickly cannot end up showing the first one.

**The clock ticks because of an alarm, not because of `updatePeriodMillis`.** The platform's widget
period is measured in hours; an inexact repeating 60-second alarm is the cheapest thing that behaves
like a clock — the system batches it, no permission is involved, and `onDisabled` cancels it so an
app with no widgets on the screen schedules nothing. `TIME_SET` and `TIMEZONE_CHANGED` are in the
receiver's filter, so the card follows a manual clock change or a flight.

**Resizing re-lays the card out, it does not zoom it.** The provider reads `OPTION_APPWIDGET_MIN_WIDTH`
and `…_HEIGHT`, renders at that aspect ratio, and lets `WidgetSpec` do what it does on the site: a
square box gets the clock and the bar, a wide box gets the clock on the left and the ring on the
right. The render is capped at 360 px on the long side — a bit above the 1 MB binder limit is how
you get a `TransactionTooLargeException` instead of a widget.

Built with the repository's own toolchain, no Gradle:

```bash
python3 tools/apk/fetch_toolchain.py                  # d8, aapt2, apksigner, ECJ, android.jar
python3 tools/apk/build_prism_apk.py --out projects/prism/android/prism-1.1.1.apk
python3 tools/apk/verify/check_tracker.py             # 51 assertions, no phone needed
python3 tools/apk/verify/check_roadmap.py             # the APK's 52 weeks vs the web page's
python3 tools/apk/verify/check_work.py                # a tap never renders on the UI thread
python3 tools/apk/verify/bench_render.py              # frame timings; the tap budget
```

Adb-free install: copy the APK to the phone and open it (the app signs with `tools/apk/prism.p12`,
so updates install over the previous build).

### The year, in the app

1.0.1 opened on a picker with a clock on it, and the year — the thing the plan is actually about —
was only in `projects/placement365`, in a browser. 1.1.0 moves the plan into the package:

| from the web app | into the APK | and now |
| --- | --- | --- |
| `ROADMAP`, 52 weeks × 3 deliverables | `Roadmap.WEEKS` | the Tracker page's "this week" card and the whole Year page, grouped by phase |
| `WEEK_TARGET`, `JOURNEY_DAYS` | `Plan` / `Roadmap.weeks()` | "WEEK 1 OF 52", day 2 of 365, the share of the year in the ring |
| `DAILY_TARGET = 2` | `Store.DSA_MISSION` | the DSA counter, its 500-problem bar, and the tick that satisfies it |
| `tasks.dsa/learn/revise/github` | `Store`'s four bits | four tappable rows; a tick redraws the home-screen cards immediately |
| `isDayComplete` | `Store.complete` | what the streak counts |

The web app is still the place the plan is *written*; the APK is a copy of it that works on a phone
with no network. Both use the same rule, so a day completed in one is a day completed in the other —
they are separate stores, and this README says so rather than pretending they sync.

### Two bugs this release exists to fix

**The palette row drew one chip.** `Palette`'s colours are `0xRRGGBB` — no alpha, because a renderer
wants them that way. `GradientDrawable.setColor()` read the missing top byte as *transparent*, so all
four unselected chips were invisible and only the selected one's white ring showed. The fix is
`0xFF000000 | palette.accent` in `ChipView`, plus the palette names under the swatches, which makes
"one white chip" impossible to ship again.

**The app had no year in it.** Covered above: `Roadmap`, `Plan`, `Store`, and a tracker page that
opens first.

---

## Files

| piece | what it does | file |
| --- | --- | --- |
| `Renderer` | draws one frame: material, seven-segment clock, stroke type, ring, bar, dots; 3× supersampled then averaged down, then the edge, grain and shadow passes | `Renderer.java` |
| `Material` | the surface: ramp, bloom, counter-tint, sheen, edge, grain, shadow | `Material.java` |
| `Strokes` | the stroke font: 45 glyphs as polylines, tracking and weight as parameters | `Strokes.java` |
| `Palette` | seven colours per look, five looks | `Palette.java` |
| `WidgetSpec` | the customisation surface, plus the accented-mode palette | `WidgetSpec.java` |
| `Audit` | measures the frame it just rendered and reports the numbers | `Audit.java` |
| `Prism` | CLI: one frame, a contact sheet, `--describe`, or `--verify` as a build gate | `Prism.java` |
| `build_preview.py` | compiles, renders 40 frames, inlines them into `preview.html`, copies the audit in | `build_preview.py` |
| `check_preview_dom.js` | paints the page's own script against a stub DOM and clicks every control | `check_preview_dom.js` |
| `PrismWidgetProvider`, `YearWidgetProvider`, `PrismFrame`, `PrismActivity`, `Settings` | the Android app: two widgets, the frame pump, three pages, one preference | `android/src/brainstorm/prism/android/` |
| `Roadmap`, `Plan`, `Store` | the year: the 52-week plan, the calendar maths, the day records | `android/src/brainstorm/prism/android/` |
| `prism-1.1.1.apk` | the signed release artifact the site serves | `android/prism-1.1.1.apk` |

No dependencies at all: no `android.graphics`, no `java.awt`, no image library, no font file. A frame
is an `int[]`, which is what `Bitmap.createBitmap(pixels, w, h, ARGB_8888)` wants on a phone and what
the CLI writes out as PNG through `java.util.zip.Deflater`.

### The customisation surface

| knob | range | lives in |
| --- | --- | --- |
| palette | 5 | `Palette` — ramp top/bottom, ink, dim, accent, accent partner, bloom |
| size | anything; 320×320 and 320×160 shipped | `width`, `height` |
| corner radius | 40–80 px at 320 wide, clamped on wide cards | `corner` |
| transparent margin | 10–12 px | `padding` |
| clock weight | 0.100–0.112 of digit height | `weight` |
| label tracking | 1.6–2.0 font units | `tracking` |
| grain | 0–1 (0.55 shipped) | `grain` |
| sheen | 0–1 | `sheen` |
| shadow | 0–1 | `shadow` |
| date / bar / dots | on or off | `showDate`, `showBar`, `showDots` |
| pages | 1 or 2 | `pages` |
| accented mode | on or off | `accented` |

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
java -jar ecj.jar -1.8 -warn:none -d /tmp/prism/classes projects/prism/src/brainstorm/prism/*.java
java -cp /tmp/prism/classes brainstorm.prism.Prism --verify      # build gate, exits 1 on failure
java -cp /tmp/prism/classes brainstorm.prism.Prism --sheet sheet.png
java -cp /tmp/prism/classes brainstorm.prism.Prism --describe --preset porcelain --size 320x160
```

`--help` lists every flag. `--describe` prints the resolved numbers for one look, and the preview page
pipes that output into its spec panel — so the page cannot drift from the engine that drew it.

### The preview page

`preview.html` is generated, self-contained (PNG data URIs, no network — the workspace viewer's iframe
has none) and lets you switch palette, size, page and mode. Rebuild it with:

```bash
export JAVA=/path/to/java ECJ=/path/to/ecj.jar
python3 projects/prism/build_preview.py        # 40 frames + sheet + preview.html
```

The builder compiles the engine, renders every combination, writes `assets/*.png`, and refuses to
write the page unless `--verify` passes, the embedded JSON parses, the inline script parses under
`node --check`, and `check_preview_dom.js` can paint the page and switch all four controls against a
stub DOM.

It is also published at `/prism/` on the live site by `site/build_site.py`.

---

## Honest limits

- **1.0.0 was the proof.** It installed and crashed on launch: the manifest named `.PrismActivity`,
  which resolves to `brainstorm.prism.PrismActivity`, while the class is `brainstorm.prism.android.
  PrismActivity`. Every check in this repository passed, because none of them compared the two files
  — that is now `tools/apk/manifest_check.py`, and it runs in both builds. 1.0.1 is the same app with
  fully qualified names; beyond that, no launcher, Doze window or OEM skin has been involved.
- **1.1.0's UI is reasoned, not observed.** The tracker's arithmetic is checked on the JVM
  (`tools/apk/verify/check_tracker.py`, 51 assertions, fake `SharedPreferences`) and the cards are the
  engine's own audited frames, but no view in `PrismActivity` has been measured by a real layout pass
  here. The palette row is the specific lesson: it compiled, it ran, and it drew one chip, because a
  colour without an alpha byte is legal and invisible. Expect the first run on the phone to be the
  real test of spacing.
- **1.1.0 was code that ran and was still wrong.** It shipped a tracker that worked and a tap that
  took a second, because rendering lived in the click handler. The numbers were measurable the whole
  time (`bench_render.py`); nobody measured them until the app was on a phone. 1.1.1 is the same
  features with the drawing moved off the UI thread, and `check_work.py` holds that line.
- **Still unverified on a device:** whether the minute alarm survives aggressive battery management,
  how the card looks behind an OEM launcher's own blur, and the exact bitmap memory of the two
  previews on a low-RAM phone.
- **No real glass.** A widget bitmap has no backdrop to blur, so "glass" here means the optical
  *effects* of glass — bloom, sheen, edge, grain — not a refractive material. Real Liquid Glass
  refracts because the system composites it live; that is not something an offline PNG can do.
- **The tinted mode is an approximation.** `--accented` reproduces the *constraint* (no colour, no
  background, hierarchy from weight and size), not Apple's actual rendering.
- **Grain is per device pixel.** At 320 wide it is one pixel of noise; when a launcher scales the
  bitmap the grain scales with it. That is deliberate (it is doing the job of dithering), but it is
  not resolution-independent.
- **Not screenshotted on a device.** The frames are the engine's own output and the audit measures
  them; what has been seen on a phone is 1.0.1's picker (one clock, one chip). 1.1.0 is the build
  that answers that screenshot, and the next screenshot decides whether the answers fit.
