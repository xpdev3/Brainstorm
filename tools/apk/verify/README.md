# Proving the APK's dex is the one the Java describes

`brainstorm.tilt.Theme` is the class that decides what colour every pixel of the illusion gets, and
1.3.x shipped a `Theme` that was assembled from smali rather than compiled with D8 (no D8 was
available; R8 is not on Maven Central). Hand-written bytecode is exactly the kind of thing that
looks fine and is wrong. This directory is what checks it — in two ways, because the two ways catch
different mistakes.

| file | what it is |
| --- | --- |
| `dvm.py` | a small Dalvik interpreter: parses a dex with androguard, runs it. Only the opcodes `Theme` uses are implemented — every unimplemented opcode raises instead of guessing |
| `run_theme_dex.py` | runs the dex: `Theme.<clinit>`, the eight themes, the delegating constructor, `names()`, and 70 560 sampled colours over a fixed grid, one line each |
| `Harness.java` | the same checks against the ECJ-compiled Java class, printing the same lines |
| `verifier.py` | a static verifier in the shape of Android's: abstract interpretation over every method, tracking what each register holds (int / float / constant / wide / reference) through every instruction and branch join |

The interpreter answers *"does it compute what the Java computes"*. The verifier answers *"would
Android accept this class at all"*. 1.3.0 needed both, and only had the first.

## Run them

```sh
pip install androguard

# the dex as it is inside the shipped APK
unzip -o -q tiltsecret-1.3.1.apk classes.dex -d /tmp/check

python3 tools/apk/verify/verifier.py --dex /tmp/check/classes.dex
# structure: OK
# type check: 20 class(es)
#   methods/opcodes not modelled: 47

export JAVA=/path/to/java ECJ=/path/to/ecj.jar
$JAVA -cp $ECJ org.eclipse.jdt.internal.compiler.batch.Main -nowarn -proc:none -d /tmp/th2 \
    projects/tiltsecret/src/brainstorm/tilt/Theme.java tools/apk/verify/Harness.java
$JAVA -cp /tmp/th2 Harness > /tmp/check/java.txt
python3 tools/apk/verify/run_theme_dex.py --dex /tmp/check/classes.dex > /tmp/check/dex.txt
diff /tmp/check/java.txt /tmp/check/dex.txt && echo identical
```

The grid is 70 560 colours: eight themes × 7 columns × 15 rows × 21 distances × ink on/off ×
on-canvas/off-canvas, covering solid ink, combed ink, the hard rings, the soft halo, both ends of
the radius and `t` clamped at both ends of `blend()` — plus, since 1.3.1, the theme headers, the
delegating 8-argument constructor for all eight themes, and `names()`.

## What was measured

* **Interpreter**: `diff` reports nothing — 70 577 identical lines, from the dex inside the shipped
  1.3.1 APK. That dex hashes to
  `0f7a3ddc29d65b002be5aefe35132316dffac9810a7a57cc863c66f536c377d5`, the same bytes that were run.
* **Verifier**, run on three dexes:

  | dex | result |
  | --- | --- |
  | 1.2.3 (shipped, worked on the phone) | `structures: OK`, no type errors |
  | 1.3.0 (shipped, crashed on the phone) | one error: `Theme-><init>(Ljava/lang/String;IIIIIII)V: wants a int in v3, found a ref` |
  | 1.3.1 (this build) | `structure: OK`, no type errors |

## The 1.3.0 crash

The delegating constructor was assembled as `invoke-direct/range {v1 .. v11}` with `.locals 3`,
which puts the receiver at `v3`, not `v1`. So the call passed the *integer* `0` where Dalvik
requires a reference. ART refuses to verify such a method; `MainActivity`'s first field
initialiser is `Theme.names()`, so the class was rejected at launch and the app died on every
launch — the "crashed more than 10 times" in the phone's Device care screen.

Why nothing caught it:

* `apksigner` and `aapt2` only look at the package;
* `baksmali`/`apktool` only check the file is well formed — a wrong register *kind* is legal at
  that level;
* the interpreter only runs the paths the harness exercises, and the harness never called that
  constructor. `Theme.<clinit>` builds its eight themes through the ten-argument constructor, so
  every colour in the grid was produced by code that worked.

Three things changed after that: the constructor is fixed, `run_theme_dex.py` builds every theme
through it, and `verifier.py` exists and is run before packaging.

## What this does **not** prove

Neither tool is ART. The verifier knows categories, not classes — no hierarchy, no interfaces, no
exception edges, and it skips (loudly) any method whose opcodes it does not model: 47 methods in
this dex are in that bucket, including the float- and long-heavy renderer code. It also does not
push the APK onto a phone. What it does is make the class of defect that broke 1.3.0 impossible to
ship quietly again.
