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
python3 tools/apk/build_apk.py --out dist/tiltsecret-1.2.0.apk
```

The build prints every command it runs, so a failing step is never a mystery.

## What the script does

1. **compiles the stubs** in `projects/tiltsecret/android/stubs`. These are declarations of the
   handful of `android.*` classes the app touches, with the real framework signatures. Without
   `android.jar` there is nothing else to compile against; with wrong signatures the app would die
   at launch with `NoSuchMethodError`, which is why the descriptors are checked (see below).
2. **compiles** `projects/tiltsecret/src` (the engine, unchanged) plus
   `projects/tiltsecret/android/src` (the activity) against those stubs.
3. **dexes** the app and engine classes only — never the stubs — with `d8 --min-api 21`.
4. **encodes** `AndroidManifest.xml` to binary AXML with `axml.py` (string pool, resource map,
   namespace and element chunks, attributes sorted by frozen framework resource id).
5. **zips** `AndroidManifest.xml` + `classes.dex`.
6. **signs** with `apksig`, creating a PKCS12 keystore on first run
   (`alias tiltsecret`, password `tiltsecret`, RSA-2048, 10 000 days).
7. **verifies** the result: the manifest is decoded back and compared, the signature is verified
   for all three schemes, the entry list is checked, and `aapt2 dump badging` is run when available.

## Why there is no `resources.arsc`

The app has no resources: every string, colour and layout is built in code, so there is nothing to
give a resource id to. Everything an APK needs is therefore the binary manifest and a dex, and
neither needs the Android SDK to produce. It also means the app has the launcher's default icon.

## Checking what actually went into the dex

`aapt2 dump badging dist/tiltsecret-1.2.0.apk` shows the package name, version, SDK range,
permissions and launchable activity straight from the binary manifest:

```
package: name='brainstorm.tiltsecret' versionCode='1' versionName='1.2.0'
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
