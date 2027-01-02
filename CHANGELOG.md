# Changelog

All notable changes to this repository. Versions follow semver; the APK's `versionName` matches the
release tag, and `versionCode` increments by one per shipped build.

## Unreleased — Prism 1.2.0: four cards, and the one that could not be placed

1.1.x could only ever put a clock on the home screen. The year card existed, was tested, and was
unplaceable: it was a second receiver, and a launcher that offers one widget per app offered the
first one. Meanwhile the thing a year-of-prep tracker actually wants on a home screen is a list of
tasks you can tick — which a bitmap cannot be.

### Added
- **Four cards from one launcher entry.** Clock and year stay renderer bitmaps; **this week** and
  **today's tasks** are real layouts. The card is now a property of the widget, not of the receiver:
  `PrismWidgetConfig` asks which one when a card is dropped, and the answer is stored per widget id.
- **Tappable checkmarks.** Each line of a task card carries its own `PendingIntent` — distinct by data
  URI, or all four would toggle the last one built — which writes the same `Store` the app writes and
  repaints that card in place. A home-screen widget cannot host a real `CheckBox`, so a row that looks
  like one is a row that answers a touch.
- **Week deliverable ticks.** `Store` grew a second record, `weeks` (`1=5;2=3`): the plan's three
  deliverables per week, ticked from the card, counted in the footer, kept across restarts.
- **Per-card pin buttons.** "Add clock", "Add year", "Add week card", "Add today's tasks" — each pins
  with the kind preset through the pin callback, so the card the button names is the card that lands.
  No dependence on a launcher choosing to run the configure screen.
- **Live previews in the app** for both task cards: the same XML, the same fills, tap-to-tick.
- Five card surfaces, one per palette, so the text cards wear the same skins as the bitmaps.

### Fixed
- **The year card's ring had nothing to say on 2 January.** It showed the share of the *calendar*
  year, which is 0 % on day 2 — a zero in a ring reads as a broken card. The ring is now the share of
  the **52-week plan**, and the caption reads "WEEK 1 OF 52".
- `YearWidgetProvider` is kept only so cards placed by 1.1.x keep drawing a year.

### Verified
- 210 020 B, sha256 `ef4732f7…62b1`, `versionCode` 5, minSdk 26 / target 34; `apksigner verify`
  passes v2 + v3 under `CN=Prism`.
- `manifest_check.py`: **4 components** (app, configure screen, both receivers) all defined in the
  dex, launcher activity reachable from MAIN/LAUNCHER; 129 `android/…` members listed, 104 classes
  present in `android.jar`.
- `check_tracker.py` grew to **90 assertions**: the week masks (tick, count, persist, untick, a
  neighbour left alone), the two cards' headers, titles, lines, footers and glyphs, how many lines fit
  a 110/172/220 dp box, and `Settings`' per-widget kinds (set, read, fall back, forget on delete,
  a neighbour undisturbed).
- `apktool` 2.4.1 decodes the shipped APK: four components, `android:configure` on both provider
  infos, five card drawables, and `prism_text.xml` with its four tick rows.
- Honest gap: no launcher has been involved. The pin callback and the configure screen are the two
  places a launcher can still surprise us.

## Unreleased — Prism 1.1.1: a tap that returns

1.1.0 answered "where is my tracker" and then made every tap in it slow. Measured on a desktop JVM,
one frame costs ~100 ms at 320 px and ~400 ms at 640 px — the renderer supersamples 3× and averages
down, so a 640 px card is nine times the pixels it shows. 1.1.0 ran **five** of those inside the
click handler (two home-screen cards plus three previews), which is about 1.2 s of frozen UI for a
single tick, and a full second just for switching to the Widget page.

### Fixed
- **Rendering left the UI thread.** `Work` is one daemon thread; the widget push and every preview
  render now happen there.
- **A tap only repaints text.** Ticking a task, adding a problem or changing the theme updates the
  page before the handler returns. The home-screen cards follow 150 ms later, debounced, so a burst
  of `+` taps is one redraw instead of five.
- **Previews cannot arrive out of order.** Each request bumps a generation counter and a finished
  bitmap is dropped unless it is still the newest — tapping three palettes quickly shows the third.
- **The year card is not re-rendered on every minute.** It only changes with the date; the clock
  previews change with the minute.
- **Opening the app renders nothing at all.** The tracker is text; the previews are only drawn when
  their page is actually on screen.

### Verified
- Same build pipeline, `versionCode` 4; `manifest_check.py` 3/3 components, `apksigner verify` v2 + v3
  under `CN=Prism`; framework audit 110 members, 97 referenced classes all present in `android.jar`.
- Benchmarks are in the tree: `tools/apk/verify/bench_render.py` — `Renderer.render` at 320×320 =
  116 ms, 640×640 = 403 ms, 640×282 = 164 ms (desktop JVM, warm), and the 1.1.0 click handler's five
  draws = 1205 ms. The number that mattered was the sum, not any one of them.
- `tools/apk/verify/check_work.py` (**new**): 11 assertions on the shipping `Work` class — another
  thread, a daemon below normal priority, a submit that returns in 0 ms behind a 300 ms job, and 200
  queued jobs that run one at a time in order.

## Unreleased — Prism 1.1.0: the year, and five palettes that finally show

The screenshot that started this release showed 1.0.1 doing two wrong things at once. It opened on a
clock and a picker — no plan, no year, no tasks, nothing about the thing it exists for — and its
palette row drew a single white chip where five swatches should be. Both were real; neither could
have been caught by any check in this repository.

### Added
- **The tracker, in the app.** `Roadmap` is the 365 project's 52-week plan as data — phase, title and
  three deliverables per week, 156 deliverables in all — carrying a comment that says where it came
  from. `Plan` turns a date into the plan's units: day of the year, share of the year, and the
  *plan's* week rather than the ISO one (which puts 30 December in week 1 of the next year).
  `Store` keeps one record per day (`date,problems,tasks`) in a single `SharedPreferences` string,
  with the same four bits the web app uses and the same day-complete rule: two problems (or the
  tick) plus learn, revise and GitHub.
- **Three pages instead of one.** *Tracker* opens first: the year, day 2 of 365, the share gone, this
  week's card with its three deliverables, four tappable tasks, the DSA count against 500 and the
  streak. *Year* lists all 52 weeks grouped by phase with the current one marked. *Widget* is the
  old picker, with three previews and a pin button per card.
- **A second widget.** `YearWidgetProvider` is the same provider with `page()` overridden: the
  renderer's insight page shows the share of the year in the ring, the year, and the plan's week.
  Both cards share one minute alarm, cancelled only when the last card of either kind is removed.
- **Ticks redraw the home screen.** `PrismWidgetProvider.refreshAll()` now covers both providers and
  is called from the tracker, so the numbers in the app and on the card are the same numbers.

### Fixed
- **The palette row.** `Palette` stores colours as `0xRRGGBB` — no alpha, which is what the renderer
  wants. `GradientDrawable.setColor()` read that missing top byte as *transparent*, so four of the
  five chips were invisible and only the selected one's white ring was left: one white chip. The new
  `ChipView` puts the byte back (`0xFF000000 | colour`), draws the swatch with `Paint`, and the name
  sits under each one.

### Also
- The Widget page only rasterises its three previews while it is the visible page; before, the
  minute tick re-rendered all three behind whichever tab was open.

### Verified
- `apksigner verify`: **Verifies**, v2 + v3, `CN=Prism`; 197 277 B, sha256 `a39afb11…98c3`,
  `versionCode` 3, `versionName` 1.1.0, minSdk 26 / target 34.
- `manifest_check.py`: **3 components** — `PrismActivity`, `PrismWidgetProvider`,
  `YearWidgetProvider` — all defined in the dex, activity reachable from MAIN/LAUNCHER. 34 classes in
  the dex, 110 `android/…` members all listed, 88 referenced classes all present in `android.jar`.
- `tools/apk/verify/check_tracker.py` (**new**): 51 assertions on the app's own sources with fake
  `SharedPreferences` — leap day, the 53rd week clamped to 52, year percentage at both ends of 2027,
  streaks that end yesterday when today is unfinished, counters that never go negative, and a corrupt
  record that is skipped without losing the rest of the year.
- `tools/apk/verify/check_roadmap.py` (**new**): parses the web page's `ROADMAP` and compares it with
  `Roadmap.java` cell by cell — 260 cells, exact. Doctoring one deliverable on the page makes it exit
  1 with the diff.
- Second opinion from `apktool` 2.4.1: both receivers decode with their actions and their
  `appwidget-provider` meta-data, and both preview PNGs are in the package.
- Honest gap: no layout pass in this sandbox has measured a single one of these views. The arithmetic
  is checked and the cards are the engine's audited frames; the spacing is the next screenshot's job.

## Unreleased — Prism 1.0.1: the crash on launch

1.0.0 installed and then died the moment its icon was tapped, and its widget could not be placed.
The manifest said

```xml
<activity android:name=".PrismActivity" />
```

with `package="brainstorm.prism"`, while the class was `brainstorm.prism.android.PrismActivity`. A
leading dot is not "somewhere under my package", it is *the package attribute, verbatim* — so the
launcher asked for `brainstorm.prism.PrismActivity`, which never existed. Nothing in the build could
see it: aapt2 compiles names without resolving them, apksigner only signs, the framework audit only
looks at `android/…` members, and the dex verifier only looks inside methods. The two files simply
disagreed.

### Fixed
- **Both components are named fully qualified** in the manifest, so the names in the APK are the
  names in the dex.
- **`tools/apk/manifest_check.py`** — a new gate, wired into both builds: it resolves every
  `android:name` the way the platform does (`".Foo"` → `package.Foo`), fails if the dex does not
  define it, walks the superclass chain so a component that is not an `Activity`/`BroadcastReceiver`
  fails too, and fails if no activity answers `MAIN`/`LAUNCHER`. `dexref.py` grew `superclass()` to
  make the chain walkable. Run against 1.0.0's manifest it reports both missing components.
- **`TIME_SET` and `TIMEZONE_CHANGED` are in the receiver's filter.** `onReceive` handled them and
  the README promised them, but a manifest-declared receiver only hears what its filter asks for, so
  a manual clock change or a flight did not repaint the card until the next minute.

### Notes
- **Same code, same design, same 105 KB** — 107 014 B, sha256 `aace1d38…dd70`, `versionCode` 2,
  v2 + v3 under `CN=Prism`. The only thing that changed is what the package claims about itself.
- **The lesson is in the build now**, in the same spirit as `framework-api.txt`: this class of bug is
  only visible when two files are compared, so the build compares them.

## Unreleased — Prism 1.0.0: the widget is an app

Prism stopped being a preview. `prism-1.0.0.apk` is a real home-screen widget: the same renderer,
called on the phone, handing its `int[]` to `Bitmap.createBitmap` and pushing the frame into a
`RemoteViews` every minute. 105 KB, Android 8+, no permissions, no network.

### Added
- **`projects/prism/android/`** — the app. `PrismWidgetProvider` (an `AppWidgetProvider` that reads
  the launcher's box, renders at that aspect, pushes the bitmap and re-renders on a one-minute
  alarm), `PrismFrame` (time → frame; honours the system 12/24-hour setting, labels the date
  `MON 29 DEC`, passes the share of the day as the ring's number), `PrismActivity` (2×2 and 4×2 live
  previews, five palette chips, `requestPinAppWidget`), `Settings` (one preference), one RemoteViews
  layout, the provider-info XML and a vector launcher mark.
- **`tools/apk/build_prism_apk.py`** — a six-stage build with no Gradle: aapt2 compile + link for
  `R.java`, ECJ against the real `android.jar`, D8, the framework audit, package + sign, verify.
  `--reuse-dex` packages an existing dex; `--write-framework` regenerates the allowlist.
- **`tools/apk/fetch_toolchain.py`** — the toolchain, pinned by sha256 and fetched from npm:
  `@drxiaozhi/minapk` 0.5.1 carries R8/D8 8.2.2, `android.jar` (API 34), apksigner 0.9 and ECJ 3.45;
  `aaptjs3` 2.0.2 carries a linux-x64 aapt2. A JRE comes from the `jdk4py` wheel when there is no
  `java` on `PATH`, and `androguard` lands in `build/tools/pylib` for the dex verifier.
- **`tools/apk/make_keystore.py`** — a signing identity without `keytool` (a JDK tool that a JRE-only
  toolchain does not have): RSA-2048, self-signed certificate, PKCS#12. Produces
  `tools/apk/prism.p12` (`CN=Prism`), so Prism no longer borrows TiltSecret's key.
- **`tools/apk/framework-api-prism.txt`** — the 90 `android/…` members the Prism dex references.

### Changed
- **`package_apk.py` is generic**: `--manifest`, `--res` (repeatable), `--assets`, `--gen`, `--linked`,
  `--link-only`, `--keystore/--ks-alias/--ks-pass`, and it now carries over *every* entry aapt2
  linked instead of only the manifest and the resource table. v1 signing is enabled only below
  minSdk 24, which is where it still matters.
- **The APK compiles against the real `android.jar`**, not hand-written stubs, so every framework
  member in it is checked by the compiler; the allowlist stays as a review surface and a new check
  verifies that every referenced *class* exists in the platform image.
- **`Prism --verify` and the preview page are unchanged** — 25/25 audited frames, 40 embedded frames.
- **The site serves the APK**: `publish_prism()` copies it to `docs/prism/`, and the page's header
  carries a *Download the APK* button above the frames.

### Notes
- **Nothing has run on a phone.** The package is signed (v2 + v3, `CN=Prism`), the manifest and
  resource table are aapt2's, the dex passes `verify/verifier.py --structure`, and the widget renders
  at every box size the launcher can report — but no launcher, Doze window or OEM skin was involved
  in producing it.
- **The clock ticks on an inexact alarm**, because `updatePeriodMillis` is measured in hours. Doze
  can defer a minute; the card catches up on the next window and on `TIME_SET`/`TIMEZONE_CHANGED`.
- **Binder safety**: renders are capped at 360 px on the long side, which is under the size where a
  bitmap in a `RemoteViews` parcel starts throwing `TransactionTooLargeException`.

## Unreleased — Prism 2: the material pass

The widget engine stopped being a gradient rectangle. Same zero-dependency engine, same
`int[]`-of-ARGB contract; the surface, the type and the layouts were rebuilt, and the audit grew a
check that the light actually comes from above.

### Added
- **`Material`** — the surface as a pure function of palette and position: vertical ramp, a radial
  bloom of wallpaper colour (52% dark / 30% light), an accent-partner counter-tint in the lower
  right, and a sheen capped at 11%/30%. Then, at final resolution: a two-pixel edge (light on top and
  left, dark on bottom and right), deterministic ±3-level grain, and a shadow that blurs the card's
  own alpha and stays inside the transparent margin.
- **`Strokes`** — a stroke font: 45 glyphs as polylines in a 4×6 box, drawn as round-capped capsules,
  so type is smooth at any size and weight and tracking are parameters. Replaces the 5×7 bitmap for
  every label the widget draws.
- **A ring** with a gradient sweep, round caps, and the number fitted to the hole it has to fit —
  `62` large, `100` smaller, neither touching the stroke. Wide cards and the insight page carry it.
- **Five palettes** with an accent partner and a bloom colour each: midnight, obsidian, aurora,
  porcelain, sakura. `obsidian` is the monochrome test — no colour to lean on.
- **Accented mode** (`--accented`): the monochrome rendering a Clear or Tinted home screen forces on
  a widget, with its own palette and its own audit lines.
- **`--describe`** prints the resolved geometry for one look; the preview page pipes it into its spec
  panel, so the page can no longer drift from the engine that drew it.
- **Two new audit fields** — `light` (top band luminance minus bottom band luminance, must exceed 1.5)
  and `content` — and five accented frames in `--verify`, so the gate is now 25 measurements.

### Changed
- **`--verify` covers 25 frames** (5 palettes × 4 sizes + 5 accented), all passing: ink 14.4–17.3:1,
  labels 5.1–8.9:1, accents 3.6–18.1:1, corners transparent, interior 100% solid.
- **Preview rebuilt** — 40 frames (5 palettes × 2 sizes × 2 pages × 2 modes), a fourth control for
  the tinted mode, swatches for all seven palette colours, and the spec table filled from
  `--describe`. `check_preview_dom.js` now clicks palette, size, page and mode.
- **`Glyphs` removed** — the 5×7 bitmap font had no callers left once the stroke font landed, so it
  went rather than sitting in the tree as dead code.
- **Seven-segment clock fixed**: the vertical halves met with a one-thickness gap, which cut a visible
  seam through every `0`; they now meet at the middle.
- **Published at `/prism/`** by `site/build_site.py`, so the preview is viewable on a phone.

### Notes
- **The design rules are sourced, not invented**: Apple's Liquid Glass (June 2025) for one light and
  the accented-mode constraint, Figma's glassmorphism guide for the light stroke / soft shadow /
  contrast risk, and notes on physical light in UI for the 1px light top edge, 1px dark bottom edge,
  sub-10% sheen and 2% texture. Links are in `projects/prism/README.md`.
- **Still not an APK** *at the time of that pass* — the dexer problem was solved in Prism 1.0.0
  above, which is what made the `AppWidgetProvider` real.
- **No real glass.** A widget bitmap has no backdrop to refract, so the material reproduces the optics
  (bloom, sheen, edge, grain) and the accented mode reproduces the constraint, not Apple's composite.

## Unreleased — 365 Placement Tracker

A study tracker for the year between 5th-semester exams and placement season: 52 weeks, a daily
mission, a DSA log with a 500-problem goal, a streak and a countdown. Deliberately not Java — it is a
phone app, so it is a PWA that installs to the home screen and runs offline.

### Added
- **`projects/placement365/`** — `index.html` (markup, CSS and JS in one file), `manifest.webmanifest`,
  `sw.js` (network-first page, cache-first assets, so it opens in aeroplane mode), four generated
  icons, and `make_icons.py`, which draws those icons with a 5×7 font and a zlib PNG writer.
- **The whole 52-week roadmap in code** — phase, title and three deliverables per week, edited in one
  array. Week and day are recomputed from the start date on every render.
- **Home**: streak, week progress, four daily tasks (the DSA one ticks itself at two problems),
  this week's focus with *Mark Week Complete*, DSA card with Easy/Medium/Hard +1, a −1 undo, three
  progress bars and per-difficulty totals, and the 365/internship countdown.
- **Roadmap / DSA / Settings** tabs: all 52 weeks expandable, history by date with 14-day bars, and
  start date, storage use, JSON export/import and resets.
- **`test_app.js`** — 69 checks that run the real page in jsdom and read `localStorage` back. It
  found one real bug on the first run: the tab bar highlighted the tab but never switched the visible
  view, so every screen stayed hidden behind Home.

### Changed — the premium pass
- **Redesigned, same behaviour.** Every screen was rebuilt around design tokens: a near-black
  `#080D18` base lit by three soft radial accents, a 5%-opacity SVG grain over the top, and glassy
  cards that carry their own accent wash (`--accent`/`--accent-rgb`) — amber for the week's focus,
  mint for DSA, blue for daily tasks, violet for counts and backups. The first-pass stylesheet was
  replaced wholesale by a ~600-line one built from about thirty tokens.
- **Home now leads with a ring.** The date is set large, with a 96px SVG ring beside it showing how
  much of the year has passed (gradient stroke, `stroke-dashoffset` transition). The mission rows got
  icon tiles, a second line of context, and a real 26px check that fills with its row's accent.
  The DSA card leads with a 56px tabular total, two metric tiles, three labelled meters, three
  accent-coded steppers and a three-way difficulty pill row.
- **Roadmap is phase-grouped.** Eighteen phase headings ("Exam Phase · Weeks 1–6") hold the 52 week
  cards. The current week gets an amber number tile and a glow, done weeks go mint, and opening a
  week reveals its meter and its two buttons with the same motion the cards use.
- **Motion, but not much.** Cards rise in 10px with a 50ms stagger, only when the tab changes —
  tapping a row re-renders in place and never replays it. A DSA add pops the total by 7%. Everything
  is switched off under `prefers-reduced-motion`.
- **Readability fixes found while re-testing.** `--dim` was lifted from `#68769A` to `#7F8DB0`
  (4.8:1 on card backgrounds, for 11.5px meta text), the hero date is `clamp()`ed so "29 December"
  and the ring still fit a 320px phone, and `color-scheme: dark` gives the date picker a dark face.
- **Still 69 checks passing**, unchanged, after the rewrite — the suite reads `.row`, `[data-key]`,
  `[data-action]`, `.tab` and `#views`, and all of those hooks were kept.

### Notes
- **No backend, on purpose.** One `localStorage` key (`placement365.v1`) holds settings, per-day
  tasks, per-day DSA counts and week completions. Export/Import is the backup path.
- **Published at `/placement365/`** by `site/build_site.py`, because a service worker needs a real
  `https://` origin to install — that is what makes *Add to Home Screen* work from the link.
- **Not screenshotted.** Behaviour is tested; pixels were not, because this sandbox has no browser
  with the libraries Chromium needs. The live page is the judge of the design.

## Unreleased — Prism, the widget base

A new project, started: an interactive, customisable phone widget. Base only — behaviour, data and
the final look wait for a spec.

### Added
- **`projects/prism/src/brainstorm/prism`** — a six-class engine that draws a widget frame as ARGB
  pixels with no `android.graphics` and no `java.awt`: rounded card mask, vertical gradient, 6% rim,
  seven-segment clock, 5×7 labels, progress bar, page dots, 3× supersampling. Customisation surface
  is a palette, a size, a corner radius, a padding, a stroke weight, a label scale and four
  switches; four palettes ship (midnight, porcelain, aurora, graphite).
- **`Audit`** — the engine measures its own frames: corners transparent, interior fully opaque,
  WCAG contrast for ink, label and accent, content kept off the edge. `Prism --verify` audits four
  presets at four sizes and exits non-zero on failure. It is the reason two palettes were darkened:
  porcelain's label measured 3.2:1 and graphite's 4.4:1 on the first run.
- **`preview.html`** — generated, self-contained (PNG data URIs, no network) and interactive:
  switch palette, size and page. `build_preview.py` compiles the engine, renders 16 frames, inlines
  them, then refuses to write the page unless the audit passes, the embedded JSON parses, the
  script parses under `node --check`, and `check_preview_dom.js` shows the page reacting to its
  controls.

### Notes
- **Not an APK.** There is no dexer in this environment, so the Android side (an
  `AppWidgetProvider` feeding a `Bitmap` from `Renderer`) is a plan, not a build. No installability
  is claimed.
- **No `javac` here either.** The engine is compiled with the Eclipse batch compiler that ships in
  the VS Code Java language server on npm; the recipe is in `projects/prism/README.md` so the hunt
  does not repeat.

## 1.3.1 — 2026-12-29

**1.3.0 crashed on launch, on the phone, every time.** Device care said it best: *"This app crashed
more than 10 times"*. It installed — 1.3.0 fixed that problem two releases ago — and died the
moment it started.

### Fixed
- **The delegating `Theme` constructor was invalid dex.** It was assembled as
  `invoke-direct/range {v1 .. v11}` with `.locals 3`, which puts the receiver at `v3`; the call
  therefore passed the integer `0` where Dalvik requires a reference. ART refuses to verify a
  method like that, `MainActivity`'s first field initialiser is `Theme.names()`, so the class was
  rejected at launch. The constructor now copies receiver and arguments into `v0..v8`, puts the two
  defaults in `v9`/`v10`, and calls `{v0 .. v10}` — one contiguous run starting at the receiver.
- **`tiltsecret-1.3.1.apk`** — 33 178 B, sha256
  `c9dda24106b06ddc776c8091f631567684fc4e9c03ced54b45273efe85e806a6`, `brainstorm.tiltsecret` 1.3.1
  (code 6), same signing key, so it updates over 1.3.0. The broken 1.3.0 files are gone from the
  repository — a build that crashes on launch should not be on a download link.

### Added — a verifier, because a phone found this and the build did not
- **`tools/apk/verify/verifier.py`** is an abstract interpreter in the shape of Android's: it
  tracks what every register holds (int / float / constant / wide / reference) through every
  instruction and branch join, and rejects an instruction whose operand is the wrong kind. It
  refuses to guess: opcodes it does not model are reported, and whole methods containing them are
  skipped rather than half-checked.
- **It reproduces the crash off-device.** On the three dexes in order:
  1.2.3 (shipped, worked) — `structure: OK`, no type errors; 1.3.0 (shipped, crashed) — one error,
  `Theme-><init>(Ljava/lang/String;IIIIIII)V: wants a int in v3, found a ref`; 1.3.1 (this build) —
  clean.
- **The interpreter now covers the constructor it missed.** `run_theme_dex.py` builds all eight
  themes through the 8-argument constructor and checks `names()`, not just the sampling grid:
  **70 577 identical lines** against the ECJ-compiled Java class, from the dex inside the shipped APK.
- **`tools/apk/patches/theme-1.3.1.diff`** replaces the 1.3.0 patch and reproduces this build's
  smali from the 1.2.3 disassembly.

### Not claimed
That a phone installs and runs 1.3.1. The verifier now agrees with the one piece of evidence we
have from a real device — it rejects exactly what the device rejected — but the install itself is
still untested here.

## 1.3.0 — 2026-12-29

> **Withdrawn:** this build crashes on launch. The `Theme` constructor it shipped is invalid dex;
> see 1.3.1 above.

The wallpaper is a still image; on the lock screen it can only ever be still. So the illusion moved
to where it can move: the landing page now runs the projection live, and you can put your eye
anywhere you like and watch the message stand up or smear back into the stripes.

### Shipped — the APK carries the three calibres
- **`tiltsecret-1.3.0.apk`**, 33 171 B, sha256
  `88699041f40b5a7f91b066ed0328156f3de239540485290c66ca53650916dddc`, package
  `brainstorm.tiltsecret` 1.3.0 (code 5). Same signing key as 1.2.3 (`befc5da8…`), so it installs
  over an existing copy.
- **The Theme class was re-dexed from smali**, because the build machine had no D8: R8 is not
  published to Maven Central, and the `d8.jar`s that GitHub code search offers are LFS pointers,
  scripts, or — in one case — an app's own `classes.dex` renamed. So `brainstorm.tilt.Theme`, the
  one class that changed, was disassembled from the shipped 1.2.3 dex, edited as smali, and
  re-assembled; the other 19 classes are the 1.2.3 bytecode, unchanged. The 678-line diff is
  committed as `tools/apk/patches/theme-1.3.0.diff` and re-applies cleanly to the 1.2.3 disassembly.
- **The dex was executed, not eyeballed.** `tools/apk/verify/` parses the dex with androguard and
  runs it through a small Dalvik interpreter, then compares 70 560 sampled colours (eight themes ×
  7 columns × 15 rows × 21 distances × ink on/off × on-canvas/off-canvas) against the ECJ-compiled
  Java class: **identical, every line**. The same comparison is what the dex inside the shipped APK
  was checked with.
- **Three bugs the comparison caught** before the APK was built: the hard contour ring divided by
  `bandRadius` instead of `bandWidth`; `blend()`'s `t <= 0` test used the inverted conditional, so
  every soft halo returned the flat background; and the comb test inverted which rows receive ink.
  None of them would have been visible from `apksigner verify`.
- **Verified**: `apksigner verify` v1 ✓ v2 ✓ v3 ✓, `aapt2 dump badging` reads
  `versionCode='5' versionName='1.3.0'`, minSdk 21 / targetSdk 33, and the dex inside the APK hashes
  to `dc43697578abd83ce34c38a0ba99737b37bbba246e8740e9d8a083da8e1b71e0` — the exact bytes that were
  run against the Java. **Not verified**: that a phone installs and runs it; there is no device
  here, and this repository cannot prove that on its own.

### Added
- **A live illusion on the landing page** (`docs/index.html`, `site/illusion.js`). Left canvas: the
  file that goes on the glass. Right canvas: the same wallpaper seen from a moving eye, with a
  12-second drift, pointer dragging, and five theme chips. It runs the engine's own inverse raycast
  in JavaScript against the exported ink mask and distance field — no video, no mock-up.
- **`tools/preview/`** — `BillboardExport.java` (dumps the billboard as a PPM),
  `make_illusion_assets.py` (turns it into a 21 KB PNG plus the optics constants),
  `render_js.js` (head-less Node driver), `check_illusion_js.py` (the build check) and
  `check_page.js` (stub-DOM smoke test of the page script).
- **The check itself**, three stages, all passing:
  - the JavaScript wallpaper is **byte-identical** to the Java one — `max channel diff 0` over
    162 000 pixels;
  - the view from the design eye **is** the readable billboard — `max channel diff 0`;
  - the reveal curve, measured as anisotropy rather than pixel correlation, because the stripes
    are high frequency and a two-pixel shift of a legible message scores near zero:
    `×1.00` at the design eye, `×0.92` leaning back a tenth, `×2.00` at twice the eye height,
    `×3.34` at four times.

### Added — three camouflage calibres (1.3 engine)
- **`Theme.java` grew two knobs**: `comb` dices the letters into horizontal bands (merged below a
  pixel from the eye, dashes from everywhere else) and `softBand` replaces the hard contour rings
  with a continuous falloff — an embossed halo instead of a hexagon.
- **Three new themes**: `sculpt` (soft halo, solid ink), `dusk` (soft halo, 8 px dicing), `veil`
  (soft halo, ink at the background's luminance). The five 1.2.3 themes are untouched —
  `--theme paper` still writes the byte-identical 7 776 054-byte file.
- **Measured, not asserted**: `tools/preview/make_calibres.py` renders each calibre at 1080 × 2400,
  renders the view from the design eye, and reports the stroke contrast both ways —
  `slate 79% / 79%`, `sculpt 75% / 75%`, `dusk 39% / 38%`, `veil 18% / 17%`. Glance and reveal
  agree to a tenth in every row, because the projection preserves contrast: hiding better and
  showing quieter are the same dial. That table is now on the landing page.
- **Wallpapers you can use today**: `docs/wallpapers/{sculpt,dusk,veil}-1080x2400.png`, 460 / 490 /
  370 KB, no APK required. The comparison sheet is `media/calibres.png`.
- `check_illusion_js.py --themes a,b,c` now proves the JavaScript demo is pixel-identical to the
  Java engine for **every** theme it offers, not just the default one.

### Fixed
- **`--h` could not be used.** `TiltSecret.main()` treated any `-h`/`--h` key as the help switch, so
  the flag documented as the eye height printed the usage text and exited. Now only a bare `-h` is
  help; `--h 35` sets the height. (`-h` is also spelled out in the usage text.) The Android app
  parses its own arguments and never went through this path, so the shipped APK is unaffected.

## 1.2.3 — 2026-12-29

**1.2.2 could not be installed.** Android answered "There was a problem parsing the package" for
the download, on every device, and it was right: the APK's binary manifest was written by this
repository's own encoder and disagreed with what a manifest is.

### Fixed
- **Install failure (root cause).** `tools/apk/axml.py` wrote `ns = 0xFFFFFFFF` for every
  `android:` attribute, so each one claimed to belong to *no* namespace; it also wrote `idIndex = 1`
  on every element, claiming an `android:id` that did not exist, and the package shipped with **no
  `resources.arsc` at all**. `aapt2` and `apktool` both decoded the file, which is why the release
  looked verified, but a phone's `PackageParser` resolves attributes by namespace and rejected it.
  The manifest and the resource table are now produced by `aapt2 link`, and the signature by
  `apksigner` (v1 + v2 + v3) — the same tools a normal Android build uses.
- **`axml.py` itself fixed** for the two encoder bugs (attributes now carry the namespace URI
  string index, `idIndex` is 0 unless the element really has an `android:id`), although it is no
  longer on the build path.
- **The signing key is committed** (`tools/apk/tiltsecret.keystore`) instead of being regenerated
  into `build/` per machine, so the next release installs as an upgrade instead of clashing with
  the previous signature.

### Added
- **`tools/apk/package_apk.py`** — link, align, sign, verify. `build_apk.py` calls it; it takes
  `aapt2` and `apksigner` from `AAPT2` / `APKSIGNER` and a framework table from
  `AAPT2_FRAMEWORK`.
- **`build_apk.py --reuse-dex PATH`** — package and sign an existing `classes.dex` without a
  compiler, so the APK path can be exercised on a machine with no ECJ/D8.
- **Postmortem** in [`tools/apk/README.md`](tools/apk/README.md#why-122-would-not-install), with
  the exact byte-level diff against aapt2's output.
- The landing page now prints the APK's size and sha256 read from the file itself, so the copy can
  no longer drift from the artifact.

`versionCode` 4. Same app code as 1.2.2 — the dex is byte-identical — new packaging.

## 1.2.2 — 2026-12-29

A second pass over the 1.2.1 app, reading it the way a crash would read it. Everything below was a
real defect in shipped code, and every fix is covered by the JVM smoke test or the dex audit.

### Fixed
- **"Set wallpaper" set the wrong wallpaper.** `setBitmap(Bitmap)` writes the *home* screen; the app
  is a lock-screen secret. It now calls `setBitmap(bitmap, null, true, FLAG_LOCK)` on API 24+ and
  falls back to the one-argument call only where there is no separate lock wallpaper — reporting
  which one happened instead of claiming success.
- **Rotating the phone threw the message away.** No `onSaveInstanceState`, so any configuration
  change reset the text to `STAY CURIOUS` and the theme to `slate`. The message and theme now
  survive rotation; the render is repeated from the restored state.
- **"Save .bmp" re-rendered from scratch and could save the wrong picture.** It built a second
  `Renderer` and named the file after the theme button's *current* label, so saving right after a
  theme tap produced one theme's pixels under another theme's name. It now streams the renderer that
  produced the preview, so the file cannot drift from what is on screen.
- **"Save .bmp" wrote somewhere no phone can find.** The file went to app-private external storage,
  which file managers cannot open from Android 11 on. On Android 10+ it now goes through MediaStore
  into the shared gallery (no storage permission needed for the app's own insert); app storage is
  the fallback, and its path is still printed.
- **The theme button stayed live during a render**, so the label and the bitmap could disagree.
  Theme and Render are locked while rendering, and the wallpaper/export buttons only unlock after a
  successful render.
- **Every failure read "Wallpaper failed".** `OutOfMemoryError` and `SecurityException` were eaten by
  one broad catch. `describe(Throwable)` now names the cause, and a failed lock-screen write falls
  back to the home screen instead of giving up.
- **The hint text was invisible** — the framework's default hint grey on the app's own dark panel;
  it is now explicitly the secondary colour.
- **The glass size was hard-coded at 70 × 155 mm** regardless of the device, which changes the
  projection and therefore the angle the message resolves at. `GlassSize` measures the panel from
  the display metrics and rejects nonsense (a reported 13" tablet or a 2" phone) in favour of the
  fallback; the app and the smoke test share it.

### Added
- `projects/tiltsecret/src/brainstorm/tilt/GlassSize.java` — pure Java, no `android.*` imports, so
  the measurement rule is testable on the JVM.
- `Renderer.writeBmp(OutputStream)` / `BmpWriter(OutputStream, …)` — the export streams into any
  sink, which is what the gallery path needs. The smoke test asserts the streamed bytes are
  byte-identical to the file bytes for all five themes.
- Framework stubs for `ContentResolver`, `ContentValues`, `Uri`, `MediaStore`, `Build$VERSION`,
  `android.graphics.Rect`, and `Activity.onSaveInstanceState` / `DisplayMetrics.xdpi` / `ydpi`.
  `Build.VERSION.SDK_INT` is deliberately **not** a compile-time constant in the stub: a
  `static final int = 0` would be inlined by javac and the API-29 branch would be dead code.
- `tools/apk/dexref.py --annotate` now reads its notes from `framework-api.txt`; the second,
  hand-maintained copy of the notes had already drifted within one release.
- The dex audit grew from 50 to **59 documented members** — the nine new references, each checked
  against the platform API by hand before being allowed.

### Also
- The Widget page only rasterises its three previews while it is the visible page; before, the
  minute tick re-rendered all three behind whichever tab was open.

### Verified
- `RenderSmokeTest`: **42 checks**, `ALL CHECKS PASSED`. Seven glass-size cases (1080 × 2400 at
  394 / 420 / 515 dpi measured; 1000 dpi, 200 dpi, 0 dpi and −1 dpi rejected), five themes at
  1080 × 2400, saved `.bmp` equal to the previewed pixels (7 776 054 B), streamed export
  byte-identical to the saved file.
- Build: `[4/8]` audit 59/59 · classes.dex 42 232 B · APK 29 007 B · signature v1 ✓ v2 ✓ v3 ✓ ·
  `aapt2 dump badging` reads `versionCode='3' versionName='1.2.2'`, minSdk 21, targetSdk 33,
  permission `SET_WALLPAPER` only.

## 1.2.1 — 2026-12-29

Found by testing the 1.2.0 APK rather than trusting the build.

### Fixed
- **"Set wallpaper" did nothing.** The activity called `WallpaperManager.setWallpaper(Bitmap)`,
  which does not exist in the platform API — 1.2.0's stub invented it, so the code compiled and
  then threw `NoSuchMethodError` on the device, caught by the broad `catch` and shown as
  "Wallpaper failed". The framework overload is `setBitmap(Bitmap)` (API 5, deprecated in 24, still
  implemented), which is what the app calls now. This was the app's headline button.

### Added
- **Framework API audit** in the build (`tools/apk/dexref.py` + `tools/apk/framework-api.txt`): the
  dex is parsed after dexing and every `android/…` member it references must be listed with its API
  level. An undocumented member fails the build before anything is signed. Run against the 1.2.0
  dex, the audit flags exactly one member — the bogus `setWallpaper`.
- **`projects/tiltsecret/test/RenderSmokeTest.java`** — the app's render path, executed on the JVM:
  all five themes at 1080 × 2400, saved `.bmp` compared byte-for-byte with the previewed pixels,
  thirteen awkward messages (empty, long, accented, CJK, emoji, punctuation) and six screen sizes.
- The dex dump itself (`dexref.py --classes`, `--framework`), so what is inside the package can be
  read without the Android SDK.

### Notes
- `versionCode` 2, `versionName` 1.2.1; signatures v1 + v2 + v3 re-verified; `aapt2 dump badging`
  reads back `versionCode='2' versionName='1.2.1'`.

## 1.2.0 — 2026-12-29

The release that turns TiltSecret into something you can install.

### Added
- **Android app** (`projects/tiltsecret/android`): a message field, five themes, render at the
  device's own pixel size on a background thread, set as wallpaper through `WallpaperManager`, or
  save the `.bmp`.
- **`Renderer`** — the whole pipeline extracted into one class, shared by the CLI and the app, so
  both produce byte-identical output.
- **`tools/apk/`** — an APK builder with no Android SDK, no Gradle and no `android.jar`: ECJ against
  hand-written framework stubs, D8 for dexing, a Python binary-AXML encoder for the manifest, and
  apksig for v1 + v2 + v3 signing.
- **`dist/tiltsecret-1.2.0.apk`** — signed, 29 007 B, `brainstorm.tiltsecret` 1.2.0, minSdk 21,
  targetSdk 33.
- **Landing page** (`site/build_site.py` → `docs/`) and its deployment at
  https://tiltsecret.vercel.app/, with the APK downloadable from the same origin.
- **README** rewritten: live link, screenshots, per-stage engine table, install steps, build
  instructions, verification table.
- Framework stubs for the pieces of `android.*` the app touches, kept out of the packaged dex.

### Fixed
- ChirpDrop's description in the docs: the modem is binary FSK (1200 Hz = 0, 2400 Hz = 1) with an
  1800 Hz preamble, 640 samples per symbol — 25 baud — not three data tones.

### Also
- The Widget page only rasterises its three previews while it is the visible page; before, the
  minute tick re-rendered all three behind whichever tab was open.

### Verified
- Desktop render 1080 × 2400: 7 776 054 B, stride 3 240, 0.37 s.
- Render after the refactor: byte-identical to the archived release (md5 `93ad1bde…`).
- `aapt2 dump badging` reads back package, version, SDKs, permission and launchable activity.
- apksig: v1 ✓ v2 ✓ v3 ✓.
- ChirpDrop `selftest --noise 4000`: `SEC-KEY:77A9-F012` recovered with zero repairs.

## 1.1 — 2026-12-28

- Artifacts and documentation moved out of the repository into the Drive vault, with a two-file
  summary in OneDrive and a Notion hub; the renderers in `tools/*_ref.py` produce and verify every
  binary.
- ChirpDrop protocol self-test wired up: all 16 Hamming nibbles and all 112 single-bit repairs,
  clean and ±4000-noise frames bit-exact.

## 1.0 — 2026-12-28

- TiltSecret engine and CLI: 5 × 7 bit-packed font, greedy wrap with auto-fit, multi-source BFS
  distance field for camouflage, inverse ray/plane projection with 2 × 2 supersampling, and a
  hand-written little-endian 24-bit BMP writer. Core Java only.
- ChirpDrop acoustic modem: 16 kHz mono binary FSK, Hamming(7,4), Barker-7 sync, Goertzel
  demodulation, RIFF read/write by hand.
- `projects/tiltsecret/sql/device_vault.sql`: device profiles and the tilt vault schema.
