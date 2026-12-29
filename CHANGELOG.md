# Changelog

All notable changes to this repository. Versions follow semver; the APK's `versionName` matches the
release tag, and `versionCode` increments by one per shipped build.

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
