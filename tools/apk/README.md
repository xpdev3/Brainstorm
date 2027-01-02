# Building the APKs without Android Studio

Two apps are built here, both without Gradle, without Android Studio and without the Android SDK:

| app | script | what it is |
|---|---|---|
| TiltSecret | `build_apk.py` | wallpapers; hand-written framework stubs, no resources, dex only |
| Prism | `build_prism_apk.py` | a home-screen clock widget; real `android.jar`, real resources, two-pass link |

The TiltSecret APK is built by `build_apk.py`, from this repository only. No Gradle, no Android
SDK, no `android.jar`. You need these tools on the machine:

| what | why | environment variable |
|---|---|---|
| a Java runtime (JRE 8+) | runs the compiler, dexer and signer | `JAVA` (defaults to `java` on `PATH`) |
| the Eclipse batch compiler jar | compiles `.java` → `.class` (`ecj`) | `ECJ` |
| the R8/D8 jar | converts `.class` → `classes.dex` | `D8` |
| `aapt2` | binary `AndroidManifest.xml` **and** `resources.arsc` — required | `AAPT2` |
| `apksigner.jar` | v1 + v2 + v3 signing and verification — required | `APKSIGNER` |

```bash
export JAVA=/usr/bin/java
export ECJ=/opt/tools/ecj.jar                      # org.eclipse.jdt.core.compiler.batch
export D8=/opt/tools/r8.jar                        # com.android.tools.r8.D8
export AAPT2=/opt/tools/aapt2                      # e.g. apktool's prebuilt/linux/aapt2_64
export APKSIGNER=/opt/tools/apksigner.jar          # google's, or uber-apk-signer's
export AAPT2_FRAMEWORK=/opt/tools/framework-1.apk  # an android.jar or apktool's framework apk
python3 tools/apk/build_apk.py --out dist/tiltsecret-1.3.0.apk
```

`aapt2 link` needs one framework resource table to resolve `android:` attributes; point
`AAPT2_FRAMEWORK` at any `android.jar`, or at apktool's `~/.local/share/apktool/framework/1.apk`
(the default). When the Java sources have not changed, `--reuse-dex build/apk/dex/classes.dex`
packages and signs an existing dex without a compiler.

## Getting the four tools without the Android SDK

```bash
python3 tools/apk/fetch_toolchain.py          # -> build/tools/, and prints the exports
```

It pins and verifies two npm tarballs and unpacks the pieces this build needs:

| file | comes from | why it is trusted |
|---|---|---|
| `d8.jar` (R8 8.2.2), `android.jar` (API 34), `apksigner.jar` (0.9), `ecj.jar` (3.45) | `@drxiaozhi/minapk` 0.5.1 | sha256 of the tarball is pinned in the script |
| `aapt2` (2.20, linux x64) | `aaptjs3` 2.0.2 | same |

A JRE is borrowed from the `jdk4py` wheel when there is no `java` on `PATH` (a JRE is enough: ECJ
is the compiler and `keytool` is never needed), and `androguard` is installed into
`build/tools/pylib` for the dex verifier. `build/` is git-ignored, so none of this is committed.

## Prism: the app with resources

```bash
python3 tools/apk/fetch_toolchain.py
python3 tools/apk/build_prism_apk.py                      # -> dist/prism-1.2.0.apk
python3 tools/apk/build_prism_apk.py --out projects/prism/android/prism-1.2.0.apk   # the release
```

Prism is the one that needed the whole pipeline rather than the dex-only one, because a widget
needs a layout, a provider-info XML and a launcher icon. The build is six stages, and stage 1 runs
before stage 2 — the app compiles against the `R` class that `aapt2 link --java` generates, so the
packager is called twice:

| stage | tool | produces |
|---|---|---|
| 1 | `aapt2 compile` + `link --link-only` | `.flat` resources, `res/…`, binary manifest, `resources.arsc`, `R.java` |
| 2 | ECJ against the real `android.jar` | engine (`projects/prism/src`, minus the CLI and the desktop audit) + app |
| 3 | D8 `--min-api 26 --lib android.jar` | `classes.dex` |
| 4 | `dexref.py`, `framework-api-prism.txt`, `manifest_check.py` | every `android/…` member listed, every referenced class present in `android.jar`, and every component the manifest names present in the dex |
| 5 | `package_apk.py --linked` | aapt2's output + the dex, aligned, signed v2 + v3 |
| 6 | `apksigner verify`, `aapt2 dump badging`, `verify/verifier.py` | a package the platform accepts |

Because Prism compiles against the *real* `android.jar`, ECJ already proves that every member it
calls exists; the allowlist (`framework-api-prism.txt`) is therefore a review surface — what changed
in the dex — and the class check catches the other classic failure, a Java-9+ API resolved from the
host JDK that Android does not have.

Stage 4 also compares the manifest with the dex, because 1.0.0 shipped a `<activity>` named
`.PrismActivity` alongside a class in `brainstorm.prism.android` — it installed, then crashed on
launch, and no other step could see it. `manifest_check.py` resolves every component name the way
the platform does and fails if the dex does not define it; both builds run it.

```bash
python3 tools/apk/manifest_check.py --manifest projects/prism/android/AndroidManifest.xml \
                                    --dex build/apk-prism/dex/classes.dex
```

Prism signs with its own identity, `tools/apk/prism.p12` (PKCS#12, alias and password `prism`,
`CN=Prism`). `keytool` is a JDK tool and this toolchain only carries a JRE, so the keystore is made
by `make_keystore.py` — six lines of `cryptography` and a self-signed certificate:

```bash
PYTHONPATH=build/tools/pylib python3 tools/apk/make_keystore.py --force
```

`package_apk.py` takes `--keystore/--ks-alias/--ks-pass` for this; TiltSecret keeps its committed
JKS and its defaults.

## When there is no D8

1.3.x was built on a machine where no working D8 existed — R8 is not on Maven Central, and the
`d8.jar`s GitHub code search returns are LFS pointers or repackaged apps. (That search is now
answered by `fetch_toolchain.py`: the `@drxiaozhi/minapk` npm package ships a real R8 8.2.2,
`android.jar`, `apksigner` and ECJ, and `aaptjs3` ships a linux-x64 aapt2. The smali route below is
kept because it is what 1.3.1 shipped with, and because it still works when nothing can be
downloaded.) Rather than ship nothing,
the one class that changed (`brainstorm.tilt.Theme`) was written as smali and assembled on top of
the disassembled 1.2.3 dex:

```bash
apktool d -f -o /tmp/ts tiltsecret-1.2.3.apk
patch -p1 -d /tmp/ts < tools/apk/patches/theme-1.3.1.diff
apktool b --aapt "$AAPT2" -o /tmp/new.apk /tmp/ts
unzip -o -q /tmp/new.apk classes.dex -d /tmp/newdex
AAPT2="$AAPT2" APKSIGNER="$APKSIGNER" \
    python3 tools/apk/verify/verifier.py --dex /tmp/newdex/classes.dex     # would 1.3.0 pass? no
    python3 tools/apk/build_apk.py --reuse-dex /tmp/newdex/classes.dex --out dist/tiltsecret-1.3.1.apk
```

`build_apk.py` still runs the framework audit on that dex, so a mis-referenced platform member
still fails the build. What it cannot check is arithmetic or register kinds — hand-written bytecode
has a habit of being subtly wrong — so `tools/apk/verify/` runs two checks: a static verifier in
the shape of Android's (which is what 1.3.0 failed on a phone) and an interpreter that compares
70 560 colours against the ECJ-compiled Java class (which found three inverted comparisons in the
first draft of the smali). Run both before packaging; see `tools/apk/verify/README.md`.

### Prism's two checks, both phone-free

```bash
python3 tools/apk/verify/check_tracker.py    # 90 assertions: the year's arithmetic and the cards
python3 tools/apk/verify/check_roadmap.py    # 260 cells: the APK's plan == the web page's plan
python3 tools/apk/verify/check_work.py       # 11 assertions: a tap never renders on the UI thread
python3 tools/apk/verify/bench_render.py     # what a frame costs, and what a tap used to cost
```

`check_tracker.py` compiles `Plan`, `Roadmap` and `Store` with ECJ against two in-memory stand-ins for
`android.content.Context` / `SharedPreferences`, then asserts the things a year page is allowed to get
wrong: the leap day, a 53rd week that has to clamp to 52, a percentage at both ends of the calendar, a
streak that ends yesterday while today is still unfinished, counters that floor at zero, and a corrupt
day record that must not take the rest of the year with it. `check_roadmap.py` parses `ROADMAP` out of
`projects/placement365/index.html` — string-aware, because the titles have apostrophes in them — and
compares it with `Roadmap.java` cell by cell; one re-worded deliverable on the page is a failing build
until the APK is rebuilt.

`check_work.py` compiles the shipping `Work` class and asserts what the 1.1.1 fix actually promises:
the job runs on another thread, that thread is a daemon below normal priority, a submit returns
immediately even when a 300 ms job is already running, and 200 queued jobs run one at a time in
submission order. `bench_render.py` prints the frame table behind the changelog's numbers — ~116 ms
for a 320 px card and ~403 ms for a 640 px one, which is why the five draws 1.1.0 put inside its
click handler added up to 1.2 s of frozen UI.

The build prints every command it runs, so a failing step is never a mystery.

## What the script does

1. **compiles the stubs** in `projects/tiltsecret/android/stubs`. These are declarations of the
   handful of `android.*` classes the app touches, with the real framework signatures. Without
   `android.jar` there is nothing else to compile against; with wrong signatures the app compiles
   and then dies on the phone with `NoSuchMethodError`, which is why step 4 exists.
2. **compiles** `projects/tiltsecret/src` (the engine, unchanged) plus
   `projects/tiltsecret/android/src` (the activity) against those stubs.
3. **dexes** the app and engine classes only — never the stubs — with `d8 --min-api 21`.
4. **audits the dex** (step 4 of 8): `dexref.py` decodes `classes.dex` and lists every
   `android/…` method and field the code actually calls or reads. Each one must appear in
   `framework-api.txt`, together with the API level it first shipped in. Anything undocumented
   fails the build *before* signing, and a class that is not `brainstorm.*` fails it too.
5. **links the manifest** with `aapt2 link`, which produces the binary `AndroidManifest.xml` *and*
   `resources.arsc`.
6. **zips and aligns** `AndroidManifest.xml` + `resources.arsc` + `classes.dex`, padding the stored
   entries the way `zipalign` does.
7. **signs** with `apksigner` (v1 + v2 + v3) using `tools/apk/tiltsecret.keystore`
   (`alias tiltsecret`, password `tiltsecret`, RSA-2048, 10 000 days). The keystore is committed so
   every release keeps the same signing identity and upgrades install over the previous build.
8. **verifies** the result: `apksigner verify --verbose --print-certs` must confirm all three
   schemes, `aapt2 dump badging` must read back the package, and the entry list is checked.

Steps 5–8 live in `package_apk.py`; `axml.py` is kept only as a documented fallback and is no
longer on the build path.

## Why `framework-api.txt` exists

A stub is only a promise. `WallpaperManager.setWallpaper(Bitmap)` compiled happily against a stub
that declared it, and 1.2.0 shipped like that: on the phone the button threw `NoSuchMethodError`,
because the framework's real overloads are `setWallpaper(InputStream)` (deprecated) and
`setBitmap(Bitmap)`. Nothing in `javac`, `d8` or `apksig` notices a mistake like that, and there is
no `android.jar` here to compile against.

So the build now checks the *output* against a hand-verified list:

```bash
python3 tools/apk/dexref.py build/apk/dex/classes.dex --framework --annotate
python3 tools/apk/dexref.py build/apk/dex/classes.dex --classes
```

```
Landroid/app/WallpaperManager;->setBitmap(Landroid/graphics/Bitmap;)V   API 5 (deprecated in 24, still implemented)
Landroid/widget/EditText;->getText()Ljava/lang/CharSequence;           API 1 (resolves to TextView.getText)
...
```

Run against the 1.2.0 dex, the same list contains exactly one member that is not in
`framework-api.txt` — `setWallpaper(Bitmap)V`. If a future change calls something new, the build
stops and says which member it was.

## Why TiltSecret has no `resources.arsc`

The app has no resources: every string, colour and layout is built in code, so there is nothing to
give a resource id to. Everything an APK needs is therefore the binary manifest and a dex, and
neither needs the Android SDK to produce. It also means the app has the launcher's default icon.
(Prism is the other way round: a widget cannot exist without a layout and an `appwidget-provider`
XML, which is why it needs `--res` and the two-pass link.)

## Two traps when writing the stubs

Both were hit while building 1.2.2 and both are silent — the code compiles and the phone does the
wrong thing.

- **A `static final int` in a stub is a compile-time constant.** `public static final int SDK_INT = 0`
  in the `Build.VERSION` stub would have been inlined by javac, turning
  `SDK_INT >= 29` into `0 >= 29`, which D8 strips: the MediaStore branch would have been dead code
  in the real APK, with no warning anywhere. The stub therefore initialises the field with a private
  method call, so the dex contains a real `getstatic android/os/Build$VERSION;->SDK_INT:I` — visible
  to the audit, which is how you know the field is really being read.
- **String constants are inlined too.** `MediaStore.MediaColumns.DISPLAY_NAME` and `MIME_TYPE` reach
  the dex as the literals `_display_name` and `mime_type`, not as field references, so the audit
  cannot see them. They are copied by hand from the platform and must be checked by hand; the values
  in `projects/tiltsecret/android/stubs/android/provider/MediaStore.java` are the real column names.

`framework-api.txt` is the only place a member's API note is written: `dexref.py --annotate` reads
it, rather than keeping a second copy in Python that drifted within one release.

## Checking what actually went into the dex

`aapt2 dump badging dist/tiltsecret-1.2.3.apk` shows the package name, version, SDK range,
permissions and launchable activity straight from the binary manifest:

```
package: name='brainstorm.tiltsecret' versionCode='4' versionName='1.2.3'
sdkVersion:'21'
targetSdkVersion:'33'
uses-permission: name='android.permission.SET_WALLPAPER'
launchable-activity: name='brainstorm.tiltsecret.MainActivity'
```

and the signature check, which `build_apk.py` runs itself:

```
$ java -jar apksigner.jar verify --verbose --print-certs dist/tiltsecret-1.2.3.apk
Verifies
Verified using v1 scheme (JAR signing): true
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): true
Signer #1 certificate DN: CN=TiltSecret, OU=Brainstorm, O=Brainstorm Labs, L=Delhi, C=IN
Signer #1 certificate SHA-256 digest: befc5da82038aaf0da1255ce5e03ffa6e24f02d2a9cbc9299acfeec24cb6c44e
```

## Why 1.2.2 would not install

1.2.2 shipped an APK built by `axml.py`, this repository's own binary-XML writer. It was wrong in
three ways, and *every local check passed anyway*:

| field | aapt2 (correct) | `axml.py` in 1.2.2 |
|---|---|---|
| namespace of every `android:` attribute | index of the `http://schemas.android.com/apk/res/android` string | `0xFFFFFFFF` — the attribute claimed to be in **no** namespace |
| `idIndex` in each start element | `0` (no `android:id`) | `1`, pointing at an attribute that is not an id |
| resource table | `resources.arsc` present | **absent** |

`aapt2 dump badging` and `apktool d` both decoded the manifest happily, which is why the release
looked verified — aapt2 resolves attributes through the *resource map*, so it never notices the
namespace field. A phone's installer is stricter: `PackageParser` resolves several attributes by
namespace (`AttributeSet.getAttributeValue(ns, name)`), and it expects the package to look like a
package. The result was *"There was a problem parsing the package"* on every device.

The lesson is in the build now: the manifest and the resource table come from `aapt2`, the signature
comes from `apksigner`, and no artifact is published on the strength of this repository's own
decoder. If you change the manifest and want a second opinion, ask the tools that a real build uses:

```bash
aapt2 dump xmltree --file AndroidManifest.xml dist/tiltsecret-1.2.3.apk   # per-attribute namespaces
apktool d -f -o /tmp/dec dist/tiltsecret-1.2.3.apk                        # AOSP-derived parser
apksigner.jar verify --verbose dist/tiltsecret-1.2.3.apk                  # android's own verifier
```
