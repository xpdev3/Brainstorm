#!/usr/bin/env python3
"""Runs brainstorm.tilt.Theme out of a classes.dex and prints its colours.

The APK's illusion is decided by ``Theme.sample``, so "does the APK do what the Java says" is the
question this answers. It executes the real dex instructions with a small Dalvik interpreter
(``dvm.py``) and prints one line per sample. ``--java-ref`` prints the same lines from the ECJ
compiled class, and the two outputs are compared with ``diff``.

    python3 tools/apk/verify/run_theme_dex.py --dex build/apk/dex/classes.dex
    java -cp /tmp/th2 Harness

Needs ``androguard`` (``pip install androguard``) to parse the dex. It is a *desktop* interpreter:
it proves the arithmetic and the control flow, not that Android will load the file.
"""

import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from dvm import Dvm, Obj  # noqa: E402

THEME = "Lbrainstorm/tilt/Theme;"
ORDER = ["slate", "ember", "matrix", "mono", "paper", "sculpt", "dusk", "veil"]
XS = [0, 1, 5, 7, 13, 19, 101]
YS = [0, 1, 3, 5, 7, 8, 9, 15, 16, 17, 23, 31, 32, 63, 255]
DS = [0, 1, 3, 4, 5, 7, 8, 14, 15, 100, 119, 120, 121, 128, 139, 140, 199, 200, 201, 279, 999]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dex", required=True, help="classes.dex to run")
    args = parser.parse_args()

    vm = Dvm(Path(args.dex).read_bytes())
    vm.invoke(THEME, "<clinit>", "()V", [])

    out = []
    for name in ORDER:
        theme = vm.invoke(THEME, "byName", "(Ljava/lang/String;)Lbrainstorm/tilt/Theme;", [name])
        f = theme.fields
        out.append("%s|%d,%d,%d,%d,%d,%d,%d,%d,%s" % (
            name, f["ink"], f["band"], f["backgroundA"], f["backgroundB"], f["stripeWidth"],
            f["bandRadius"], f["bandWidth"], f["comb"], "true" if f["softBand"] else "false"))
        for x in XS:
            for y in YS:
                for dist in DS:
                    for ink in (0, 1):
                        for outside in (0, 1):
                            colour = vm.call(THEME, "sample", "(ZIIIZ)I",
                                             [ink, dist, x, y, outside], this=theme)
                            out.append("%s %d %d %d %d %d %d"
                                       % (name, x, y, dist, ink, outside, colour))

    # The delegating 8-argument constructor: 1.3.0 shipped it broken and nothing above calls it,
    # so build every theme through it as well.
    for name in ORDER:
        known = vm.invoke(THEME, "byName", "(Ljava/lang/String;)Lbrainstorm/tilt/Theme;", [name]).fields
        built = Obj(THEME)
        vm.call(THEME, "<init>", "(Ljava/lang/String;IIIIIII)V",
                [name, known["ink"], known["band"], known["backgroundA"], known["backgroundB"],
                 known["stripeWidth"], known["bandRadius"], known["bandWidth"]], this=built)
        g = built.fields
        out.append("delegate|%s|%d,%d,%d,%d,%d,%d,%d,%d,%s,samples=%d,%d,%d" % (
            name, g["ink"], g["band"], g["backgroundA"], g["backgroundB"], g["stripeWidth"],
            g["bandRadius"], g["bandWidth"], g["comb"],
            "true" if g["softBand"] else "false",
            vm.call(THEME, "sample", "(ZIIIZ)I", [1, 0, 0, 0, 0], this=built),
            vm.call(THEME, "sample", "(ZIIIZ)I", [0, 4, 7, 9, 0], this=built),
            vm.call(THEME, "sample", "(ZIIIZ)I", [0, 150, 3, 17, 0], this=built)))

    listed = vm.invoke(THEME, "names", "()[Ljava/lang/String;", [])
    out.append("names|%d|%s" % (len(listed.arr), ",".join(sorted(listed.arr))))

    sys.stdout.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
