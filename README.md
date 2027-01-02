# Brainstorm — TiltSecret, ChirpDrop, Prism & 365 Tracker

Three experiments in doing hard things with nothing but core Java, and one that is deliberately not
Java at all. One draws an anamorphic wallpaper, one shouts a secret down a speaker, one draws a
phone widget — and then there is a study tracker you can put on your home screen.

**Live:** **[tiltsecret.vercel.app](https://tiltsecret.vercel.app)** ·
**APK:** **[tiltsecret-1.3.1.apk](tiltsecret-1.3.1.apk)** ·
**[prism-1.2.0.apk](projects/prism/android/prism-1.2.0.apk)** ·
**Release:** [v1.2.3](https://github.com/xpdev3/Brainstorm/releases/tag/v1.2.3) (1.3.0 is not tagged yet) ·
**Changelog:** [CHANGELOG.md](CHANGELOG.md) ·
**Docs vault:** [Google Drive](https://drive.google.com/drive/folders/1k0p0k1Cl3TwS7v8Zinb_FBaP7aRV05uS)

![The wallpaper, the same file seen from the viewing position, and the Android app](media/hero.jpg)

---

## TiltSecret

Lay the phone flat and it is softly striped noise. Put your eye down by the charging port and the
message **stands up off the glass** — correct proportions, correct kerning, floating above the desk.

The wallpaper is pre-distorted by the same projective map that the eye inverts, so the message only
resolves from one place in space. Everything below is hand-rolled:

| stage | what it does | file |
|---|---|---|
| glyphs | 5 × 7 bit-packed font, 66 glyphs | `GlyphFont.java` |
| layout | greedy word wrap, auto-fitted glyph scale | `Canvas.java` |
| camouflage | multi-source BFS distance field → contour bands | `DistanceField.java` |
| optics | inverse ray/plane projection, 2 × 2 supersampling | `Projector.java` |
| palette | eight themes (five shipped, three camouflage calibres), four colours each | `Theme.java` |
| output | raw little-endian 24-bit BMP writer | `BmpWriter.java` |
| pipeline | the whole chain, shared by CLI and app | `Renderer.java` |
| front-ends | console CLI + Android activity | `TiltSecret.java`, `android/` |

### Run it

```bash
javac -d out projects/tiltsecret/src/brainstorm/tilt/*.java
java  -cp out brainstorm.tilt.TiltSecret "STAY CURIOUS" --out secret.bmp
#   device      : 1080 x 2400 px  (70.0 x 155.0 mm)
#   tilt        : 16.26 deg at the port, 7.25 deg at the top
#   canvas      : 900 x 581 px (ideal height 581)
#   billboard   : 45.21 mm tall
#   ink pixels  : 22608 / 522900, max BFS distance 512
#   output      : secret.bmp  (7776054 bytes, 3240-byte stride)
```

`--help` lists the optics knobs (`--wmm/--hmm` glass size, `--d/--h` eye position, `--theme`,
`--samples`, `--calibrate`, `--sql`). Set the BMP as the lock screen with *original / do not crop*,
then look along the glass from the port side.

### The Android app

`projects/tiltsecret/android` is a real APK, not a demo shell: type a message, cycle themes,
render at the device's own pixel size on a background thread, set it as the **lock-screen**
wallpaper through `WallpaperManager.FLAG_LOCK`, or export the `.bmp` into the gallery — byte-identical
to the CLI's output because both call the same `Renderer`.

| | |
|---|---|
| package | `brainstorm.tiltsecret` 1.3.1 (code 6) |
| requirements | Android 5.0+ (minSdk 21, targetSdk 33) |
| permission | `SET_WALLPAPER` (normal) |
| signing | v1 + v2 + v3, RSA-2048, self-signed |
| artefact | [`tiltsecret-1.3.1.apk`](tiltsecret-1.3.1.apk) — 33 178 B, sha256 `c9dda24106b06ddc776c8091f631567684fc4e9c03ced54b45273efe85e806a6` |

Install: enable *install unknown apps* for your browser or file manager, open the APK, then look
along the glass from the charging port.

### Building the APK without Android Studio

There is no Android SDK here, and no Gradle. `tools/apk/build_apk.py` builds the package from this
repository alone:

```
ECJ → .class → D8 → classes.dex → framework API audit
     → aapt2 link (AndroidManifest.xml + resources.arsc) → zip + align
     → apksigner (v1+v2+v3) → verify
```

The app is compiled against hand-written framework stubs
(`projects/tiltsecret/android/stubs`) that mirror the real Android signatures; the stubs are never
packaged. Because a stub can declare a method the platform does not have — which compiles, then
dies on the phone with `NoSuchMethodError` — the build now audits every framework member in the
dex against [`tools/apk/framework-api.txt`](tools/apk/framework-api.txt) and refuses to sign a
reference that is not documented there. See
[`tools/apk/README.md`](tools/apk/README.md) for the four jars/tools it needs and the exact
commands. The app has no resources of its own, so `resources.arsc` is an empty table, but it is
present and the binary manifest is aapt2's — built and signed by the same tools Android Studio
uses, not by this repository's own encoder. See the
[1.2.3 postmortem](tools/apk/README.md#why-122-would-not-install). The launcher shows the default
Android icon.

---

## ChirpDrop

An acoustic modem: type a message, play a sound, and another phone (or the same one, later) hears
the bytes in the room. 16 kHz mono, binary FSK with 1200 Hz = 0 and 2400 Hz = 1 (the preamble rides
1800 Hz), 640 samples per symbol — 25 baud — phase-continuous synthesis, Hamming(7,4) forward error
correction (each byte is two codewords, 14 symbols), a Barker-7 sync word after a 16-symbol
preamble, one Goertzel bin per candidate tone, and RIFF read/write by hand.

```bash
javac -d out projects/chirpdrop/src/ChirpDrop.java
java  -cp out ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
java  -cp out ChirpDrop decode out.wav
java  -cp out ChirpDrop selftest --noise 4000     # end-to-end, with noise
```

```
payload   "SEC-KEY:77A9-F012"
waveform  transmission.wav  184960 samples  11.56 s
clean     "SEC-KEY:77A9-F012"  (0 repairs, preamble SNR ratio 1.47E13)
+noise4000  "SEC-KEY:77A9-F012"  (0 repairs)
SUCCESS: bit-exact round trip, zero data loss.
```

---

## Prism

A customisable home-screen widget, redrawn as a material rather than a gradient rectangle: a tinted
bloom behind the glass, a capped sheen, a one-pixel light edge on top and a dark one underneath,
grain at 2%, a shadow short enough to look like contact — then a seven-segment clock, a stroke font
instead of a bitmap, a gradient ring with the number fitted inside it, and a second page. Still no
`android.graphics`, no `java.awt`, no font file: a frame is ARGB pixels, drawn 3× and averaged down.

Five palettes; every one also renders in the monochrome *accented* mode a tinted home screen forces
on a widget. The engine audits its own output and exits non-zero if a line breaks — corners
transparent, interior opaque, WCAG contrast for every text colour, and the top of the card measurably
brighter than the bottom, because the light is supposed to come from above.

![Five palettes, two sizes, two pages](projects/prism/preview-sheet.png)

```bash
java -cp out brainstorm.prism.Prism --preset aurora --time 09:41 --date "MON 29 DEC" --out a.png
java -cp out brainstorm.prism.Prism --verify     # 25 audited frames, exit 1 on failure
java -cp out brainstorm.prism.Prism --describe --preset porcelain --size 320x160
python3 projects/prism/build_preview.py         # 40 frames -> preview.html
```

It is **an app**, not a preview: **[prism-1.2.0.apk](projects/prism/android/prism-1.2.0.apk)** (205 KB,
Android 8+) is a real `AppWidgetProvider` — the same `Renderer`, called on the phone, handing its
`int[]` to `Bitmap.createBitmap`, pushed into a `RemoteViews`, redrawn every minute by an inexact
alarm and re-laid out at whatever box the launcher reports. Four cards — the clock, the year, this
week's three deliverables, and today's four tasks with checkmarks you can tick from the home screen —
five palettes, and a pin button per card. The app itself is the **tracker**: the 52-week plan from the
365 project, this week's deliverables, the daily tasks, a 500-problem DSA bar and a streak — all of it
in the package, none of it needing a network. It is published with the preview at
[tiltsecret.vercel.app/prism/](https://tiltsecret.vercel.app/prism/), where the download button sits
above the frames the engine drew.

The design rules it follows come from Apple's Liquid Glass (one light, refraction, and the fact that
a tinted home screen takes your colour away), Figma's glassmorphism guide (light stroke, soft shadow,
contrast is the risk) and a set of notes on physical light in UI (1px light top edge, 1px dark bottom
edge, sheen under 10%, texture at 2%). See [`projects/prism/README.md`](projects/prism/README.md) for
the app's architecture and [`tools/apk/README.md`](tools/apk/README.md) for the SDK-free build.

---

## 365 Placement Tracker

A year of placement prep in one mobile screen: a 52-week roadmap, a daily mission, a DSA log with a
500-problem goal, a streak, and a countdown to internship season. Built as an offline PWA — one
`index.html` with all the CSS and JS inside, a manifest and a service worker, no framework, no CDN,
no backend. Everything lives in `localStorage`.

<img src="projects/placement365/icons/icon-192.png" width="64" height="64" alt="">

**Live:** **[tiltsecret.vercel.app/placement365](https://tiltsecret.vercel.app/placement365/)** —
open it on a phone and use *Add to Home Screen*; it then opens full screen and works in aeroplane
mode.

| screen | what it does |
| --- | --- |
| Home | date, streak, week progress, four daily tasks, this week's three deliverables, Easy/Medium/Hard +1 with undo, countdown |
| Roadmap | all 52 weeks, current one highlighted, any week expandable with its deliverables and complete toggle |
| DSA | total, year and week bars, last 14 days as bars, history by date, week-by-week table |
| Settings | start date (default 12 January), storage used, export/import JSON, resets |

```bash
node projects/placement365/test_app.js     # 69 checks against the real page in jsdom
python3 projects/placement365/make_icons.py  # redraws the icons
```

The plan itself is a `ROADMAP` array in `index.html` — 52 weeks, each with a phase, a title and
three deliverables. Week and day are recomputed from the start date on every render, so changing the
date re-plans the year without touching history.

---

## Verification

Everything here was measured on this machine, not estimated:

| check | result |
|---|---|
| Desktop render, 1080 × 2400, `"STAY CURIOUS"` | 7 776 054 B, stride 3240, 0.37 s, 22 608 ink px, max BFS 512 |
| Render after the `Renderer` refactor | **byte-identical** to the archived release BMP |
| Calibration render, 540 × 1200 | byte-identical to the Java build before the refactor |
| ChirpDrop round trip | payload exact clean and at ±4000 noise; all 112 single-bit repairs recover |
| Java vs Python modulator | same length, max 1 LSB per sample; each decodes the other's audio |
| APK signature | `v1 ✓ v2 ✓ v3 ✓` verified by `apksigner verify` |
| APK manifest | `aapt2 dump badging` reads package, version, SDKs, permission, launchable activity |
| dex contents | 19 classes, all `brainstorm.*`; zero `android.*` framework stubs packaged |
| framework calls | 43 `android/…` members, each checked against the platform API and listed in `framework-api.txt` |
| render smoke test | 5 themes at 1080 × 2400, `.bmp` == previewed pixels, 13 awkward messages, 6 screen sizes |
| Prism audit | 25/25 audited frames pass (5 palettes × 4 sizes, plus 5 accented); ink 14.4–17.3:1, labels 5.1–8.9:1, accents 3.6–18.1:1, corners transparent, interior 100% solid, top edge brighter than bottom on every line |
| Prism preview | `preview.html` 1.7 MB, 40 embedded frames, zero external URLs, every PNG decodes at the requested size, page script answers all four controls |
| Prism APK | 210 020 B, `apksigner verify`: **Verifies**, v2 + v3, `CN=Prism`; `aapt2 dump badging` reads `brainstorm.prism 1.2.0` (code 5), minSdk 26, `provides-component:'app-widget'` |
| Prism components | `manifest_check.py`: **4 components** — the app, the configure screen and both receivers — resolve to classes the dex defines, and the activity is reachable from MAIN/LAUNCHER (1.0.0 shipped without this check and crashed on launch) |
| Prism tap latency | measured, not guessed: a full frame is ~100 ms at 320 px and ~400 ms at 640 px, and 1.1.0 ran five of them inside the click handler (~1.2 s of frozen UI). 1.1.1 does none of it on the UI thread: text now, cards debounced on a background thread 150 ms later |
| Prism dex | 34 classes, `verify/verifier.py --structure` passes; 110 `android/…` members all listed in `framework-api-prism.txt`; 88 referenced classes all present in `android.jar` |
| Prism tracker logic | `verify/check_tracker.py`: 90 assertions on the app's own sources with fake `SharedPreferences` — week boundaries (leap day, 53rd week clamped), year percentage, the day-complete rule, streak measured from yesterday when today is unfinished, corrupt records skipped |
| Prism widgets | four cards from one launcher entry: clock and year are renderer bitmaps, this-week and today are real layouts whose four lines each carry their own `PendingIntent` (distinct by data URI) and write the same store the app writes; `apktool` decodes all four components, both `android:configure` attributes, the five card surfaces and the two-row layout out of the shipped APK |
| Prism roadmap | 52 weeks × 3 deliverables parsed out of `placement365`'s `ROADMAP` and compared cell by cell with the PWA; every row 5 fields, no unescaped quotes, all seven phases present |
| Prism widget | renders at the launcher's box: 330 × 330, 640 × 282 and a 150 × 70 minimum all legible, card re-laid out per aspect rather than scaled |
| 365 Tracker behaviour | 69 jsdom checks on the real page: date maths, streak edge cases, every Home button, week completion, all four tabs, start-date change, reset |
| 365 Tracker offline shell | zero external URLs, manifest + maskable icon, service worker parses and precaches the page |

---

## Testing

The engine is the part the app runs, so it is tested on the JVM without a phone or an emulator:

```bash
javac -d out projects/tiltsecret/src/brainstorm/tilt/*.java \
      projects/tiltsecret/test/RenderSmokeTest.java
java -Xmx512m -cp out RenderSmokeTest
```

```
== every theme at 1080x2400 (what onCreate renders) ==
PASS  theme slate: renders 1080x2400   250 ms, ink 22608
PASS  theme slate: saved .bmp equals the previewed pixels   7776054 bytes
...
== messages a user can actually type ==
PASS  message [a very long sentence that the greedy wrapper has to fold into several lines]
PASS  message [h?llo] ... PASS  message [???"] ...
== screen sizes ==
PASS  320x480 ... PASS  1440x3200 ... PASS  100x100

ALL CHECKS PASSED
```

For the package itself, the checks that catch real breakage are:

| what | how |
|---|---|
| installable container | `unzip -t`, entry list, no framework stubs packaged |
| binary manifest | `aapt2 dump badging` + `aapt2 dump xmltree` read back package, version, SDKs, permission, activity |
| signatures | `apksigner verify` confirms v1 + v2 + v3 |
| framework calls | every `android/…` member in the dex is listed in `tools/apk/framework-api.txt` |
| what the buttons do | the JVM smoke test above, on the same `Renderer` the activity calls |

---

## Repository layout

```
projects/tiltsecret/src/brainstorm/tilt/     the engine (8 classes, no dependencies)
projects/tiltsecret/android/                 manifest, activity, framework stubs
projects/tiltsecret/test/RenderSmokeTest.java  what the app renders, checked on the JVM
projects/tiltsecret/sql/device_vault.sql     device_profiles + tilt_vault schema, sample rows
projects/chirpdrop/src/ChirpDrop.java        the acoustic modem, one file
projects/prism/src/brainstorm/prism/         the widget engine (6 classes, no dependencies)
projects/prism/preview.html                  generated interactive preview of every preset
projects/placement365/index.html             the tracker: markup, CSS and JS in one file
projects/placement365/test_app.js            69 jsdom checks against that page
docs/placement365/                           the same files, published by site/build_site.py
tools/apk/                                   SDK-free APK builder (AXML encoder, signer, dex audit)
site/build_site.py                           generates the deployed page in docs/
docs/                                        what Vercel serves: the landing page + renders
dist/                                        the signed APK
media/                                       renders used by the README and the site
```

Documentation beyond this README — deep dives, protocol references, briefs, verification logs,
release artefacts, the reference implementations in Python — lives in the
[Drive vault](https://drive.google.com/drive/folders/1k0p0k1Cl3TwS7v8Zinb_FBaP7aRV05uS), with a
two-file summary in OneDrive.

## License

MIT — do what you like, anamorphic illusions included.
