# Building the TiltSecret APK without Android Studio

The APK in `dist/` is built by `build_apk.py`, from this repository only. No Gradle, no Android
SDK, no `android.jar`. You need four things on the machine:

| what | why | environment variable |
|---|---|---|
| a Java runtime (JRE 8+) | runs the compiler, dexer and signer | `JAVA` (defaults to `java` on `PATH`) |
| the Eclipse batch compiler jar | compiles `.java` → `.class` (`ecj`) | `ECJ` |
| the R8/D8 jar | converts `.class` → `classes.dex` | `D8` |
| the `apksig` jar | v1 + v2 + v3 signing and verification | `APKSIG` |
| optional: `aapt2` | a second opinion on the built APK | `AAPT2` |

```bash
export JAVA=/usr/bin/java
export ECJ=/opt/tools/ecj.jar                      # org.eclipse.jdt.core.compiler.batch
export D8=/opt/tools/r8.jar                        # com.android.tools.r8.D8
export APKSIG=/opt/tools/apkbuilder-cli.jar        # contains com.android.apksig
export AAPT2=/opt/tools/aapt2                      # optional
python3 tools/apk/build_apk.py --out dist/tiltsecret-1.2.2.apk
```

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
5. **encodes the manifest** to binary AXML.
6. **zips** `AndroidManifest.xml` + `classes.dex`.
7. **signs** with `apksig`, creating a PKCS12 keystore on first run
   (`alias tiltsecret`, password `tiltsecret`, RSA-2048, 10 000 days).
8. **verifies** the result: the manifest is decoded back and compared, the signature is verified
   for all three schemes, the entry list is checked, and `aapt2 dump badging` is run when available.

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

## Why there is no `resources.arsc`

The app has no resources: every string, colour and layout is built in code, so there is nothing to
give a resource id to. Everything an APK needs is therefore the binary manifest and a dex, and
neither needs the Android SDK to produce. It also means the app has the launcher's default icon.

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

`aapt2 dump badging dist/tiltsecret-1.2.2.apk` shows the package name, version, SDK range,
permissions and launchable activity straight from the binary manifest:

```
package: name='brainstorm.tiltsecret' versionCode='3' versionName='1.2.2'
sdkVersion:'21'
targetSdkVersion:'33'
uses-permission: name='android.permission.SET_WALLPAPER'
launchable-activity: name='brainstorm.tiltsecret.MainActivity'
```

and the signature check:

```
$ python3 tools/apk/build_apk.py ... ; # ends with
verified          : true
v1 (JAR) scheme   : true
v2 scheme         : true
v3 scheme         : true
signer[0]          : CN=TiltSecret, OU=Brainstorm, O=Brainstorm Labs, L=Delhi, C=IN
```
