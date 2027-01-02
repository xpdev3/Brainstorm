#!/usr/bin/env python3
"""Checks that Prism's rendering really is off the UI thread.

1.1.0 rendered the home-screen cards and three previews inside the click handler: about 1.2 s of
frozen UI per tap. The fix is one background thread (``Work``), so this compiles that class as it
ships and asserts the properties that make the fix real — another thread, a daemon, a submit that
returns immediately, one job at a time in order.

    python3 tools/apk/verify/check_work.py

Exit code 0 means every assertion printed ok.
"""

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP = ROOT / "projects" / "prism" / "android" / "src" / "brainstorm" / "prism" / "android"
HERE = Path(__file__).resolve().parent / "work"

SOURCES = [APP / "Work.java", HERE / "WorkCheck.java"]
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
    work = Path(tempfile.mkdtemp(prefix="prism-work-"))
    classes = work / "classes"
    classes.mkdir()
    try:
        built = subprocess.run([runner, "-jar", str(ecj), "-1.8", "-warn:none", "-proc:none",
                                "-d", str(classes)] + [str(p) for p in SOURCES],
                               capture_output=True, text=True)
        if built.returncode != 0:
            print(built.stdout + built.stderr)
            sys.exit("compile failed")
        run = subprocess.run([runner, "-cp", str(classes), "brainstorm.prism.android.WorkCheck"],
                             capture_output=True, text=True)
        print(run.stdout, end="")
        if run.returncode != 0:
            print(run.stderr, end="")
            sys.exit("work check failed")
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
