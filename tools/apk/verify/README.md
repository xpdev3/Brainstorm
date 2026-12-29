# Proving the APK's dex matches the Java engine

`brainstorm.tilt.Theme` is the only class that decides what colour every pixel of the illusion
gets, and 1.3.0 shipped a `Theme` that was assembled from smali rather than compiled with D8 (no
D8 was available; R8 is not on Maven Central). Hand-written bytecode is exactly the kind of thing
that looks fine and is wrong, so this directory exists to *execute* the dex and compare it with the
Java.

| file | what it is |
| --- | --- |
| `dvm.py` | a small Dalvik interpreter: parses a dex with androguard, runs it. Only the opcodes `Theme` uses are implemented — every unimplemented opcode raises instead of guessing |
| `run_theme_dex.py` | runs `Theme.<clinit>`, reads the eight themes out of it, then samples `sample(z, dist, x, y, outside)` over a fixed grid and prints one line per colour |
| `Harness.java` | the same grid, run against the ECJ-compiled Java class, printing the same lines |

## Run it

```sh
pip install androguard

# the dex as it is inside the shipped APK
unzip -o -q tiltsecret-1.3.0.apk classes.dex -d /tmp/check

export JAVA=/path/to/java ECJ=/path/to/ecj.jar
$JAVA -cp $ECJ org.eclipse.jdt.internal.compiler.batch.Main -nowarn -proc:none -d /tmp/th2 \
    projects/tiltsecret/src/brainstorm/tilt/Theme.java tools/apk/verify/Harness.java
$JAVA -cp /tmp/th2 Harness > /tmp/check/java.txt

python3 tools/apk/verify/run_theme_dex.py --dex /tmp/check/classes.dex > /tmp/check/dex.txt

diff /tmp/check/java.txt /tmp/check/dex.txt && echo identical
```

The grid is 70 560 samples: eight themes × 7 columns × 15 rows × 21 distances × ink on/off ×
on-screen/off-canvas. It covers solid ink, combed ink, the hard contour rings, the soft halo, both
edge cases of the radius, and `t` clamped at both ends of `blend()`.

## What was actually measured

`diff` reports nothing — 70 568 identical lines (8 theme headers + 70 560 colours), on
1.3.0 as shipped. The dex inside `tiltsecret-1.3.0.apk` hashes to
`dc43697578abd83ce34c38a0ba99737b37bbba246e8740e9d8a083da8e1b71e0`, the same bytes that were run
here.

Three bugs were found this way and fixed in the smali before the APK was built:

1. the hard contour ring divided `dist` by `bandRadius` instead of `bandWidth`;
2. `blend()`'s `t <= 0` test used `if-gtz` where it needed `if-lez` (the sign of the comparison
   was inverted, so every soft halo returned the background);
3. the comb test used `if-ge` where the Java is `(y % comb) < comb / 2`, inverting which rows get
   ink.

## What this does **not** prove

It does not prove the APK installs or that the phone accepts the dex. Nothing in this repository
can prove that without a device: it proves the arithmetic and the control flow, and
`apksigner verify` + `aapt2 dump badging` prove the package is well formed and signed with the same
key as 1.2.3. The install itself is unverified.
