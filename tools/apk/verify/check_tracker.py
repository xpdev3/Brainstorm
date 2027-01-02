#!/usr/bin/env python3
"""Checks Prism's tracker arithmetic on the JVM — no phone, no emulator.

The year page shows a week number, a percentage and a streak. All three are computed in
``Plan.java`` / ``Store.java`` from data in ``Roadmap.java``, and all three are the kind of thing
that is wrong for exactly one day a year (a leap day, a 53rd week, a streak ending yesterday).
So the app's own sources are compiled here, against two in-memory stand-ins for
``android.content.Context`` / ``SharedPreferences``, and every assertion runs.

    python3 tools/apk/verify/check_tracker.py

Exit code 0 means every assertion printed ok. Java comes from $JAVA, then the bundled runtime the
rest of the APK toolchain uses; the compiler is $ECJ (default build/tools/ecj.jar).
"""

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP = ROOT / "projects" / "prism" / "android" / "src" / "brainstorm" / "prism" / "android"
HERE = Path(__file__).resolve().parent / "tracker"

SOURCES = [
    HERE / "android" / "content" / "Context.java",
    HERE / "android" / "content" / "SharedPreferences.java",
    APP / "Plan.java",
    APP / "Roadmap.java",
    APP / "Store.java",
    APP / "Settings.java",
    APP / "TextCard.java",
    HERE / "TrackerCheck.java",
]

JAVA_DEFAULT = "/tmp/pylib/jdk4py/java-runtime/bin/java"


def java():
    found = os.environ.get("JAVA") or shutil.which("java") or JAVA_DEFAULT
    if not Path(found).exists():
        sys.exit("no java: set JAVA to a JVM")
    return found


def main():
    missing = [str(path) for path in SOURCES if not path.exists()]
    if missing:
        sys.exit("missing sources:\n  " + "\n  ".join(missing))

    ecj = Path(os.environ.get("ECJ", ROOT / "build" / "tools" / "ecj.jar"))
    if not ecj.exists():
        sys.exit("no compiler: run tools/apk/fetch_toolchain.py, or set ECJ")

    runner = java()
    work = Path(tempfile.mkdtemp(prefix="prism-tracker-"))
    classes = work / "classes"
    classes.mkdir()
    try:
        compile_cmd = [runner, "-jar", str(ecj), "-1.8", "-warn:none", "-proc:none",
                       "-d", str(classes)] + [str(path) for path in SOURCES]
        built = subprocess.run(compile_cmd, capture_output=True, text=True)
        if built.returncode != 0:
            print(built.stdout + built.stderr)
            sys.exit("compile failed")
        print("compiled %d sources" % len(SOURCES))

        run = subprocess.run([runner, "-cp", str(classes), "brainstorm.prism.android.TrackerCheck"],
                             capture_output=True, text=True)
        print(run.stdout, end="")
        if run.returncode != 0:
            print(run.stderr, end="")
            sys.exit("tracker check failed")
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
