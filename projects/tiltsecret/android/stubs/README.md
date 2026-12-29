# Compile-time framework stubs

These are **not** Android classes. They are the minimum set of signatures the app code touches,
declared exactly as the real framework declares them so the app can be compiled on a machine that
does not have `android.jar`.

They are never packaged into the APK: `tools/apk/build_apk.py` compiles the app against them, then
dexes *only* the app + engine classes. At runtime every `android.*` call binds to the real device
framework.

Signatures matter. A wrong return type (say `void` instead of `int`) silently produces a different
method descriptor in the DEX and the app dies with `NoSuchMethodError` at launch, which is why the
build script dumps the compiled descriptors and the APK is checked with `d8`/`aapt2` before shipping.
