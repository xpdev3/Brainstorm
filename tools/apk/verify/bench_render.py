#!/usr/bin/env python3
"""Times the renderer, and therefore the tap that used to run five of it.

    python3 tools/apk/verify/bench_render.py

Prints a frame table and the 1.1.0 click-handler total. Informational: it always exits 0, because a
wall-clock number on a shared machine is evidence, not a gate.
"""

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
ENGINE = ROOT / "projects" / "prism" / "src"
HERE = Path(__file__).resolve().parent / "bench"
JAVA_DEFAULT = "/tmp/pylib/jdk4py/java-runtime/bin/java"


def main():
    runner = os.environ.get("JAVA") or shutil.which("java") or JAVA_DEFAULT
    if not Path(runner).exists():
        sys.exit("no java: set JAVA to a JVM")
    ecj = Path(os.environ.get("ECJ", ROOT / "build" / "tools" / "ecj.jar"))
    if not ecj.exists():
        sys.exit("no compiler: run tools/apk/fetch_toolchain.py, or set ECJ")

    sources = sorted(str(p) for p in ENGINE.rglob("*.java") if p.name != "Prism.java")
    sources.append(str(HERE / "RenderBench.java"))

    work = Path(tempfile.mkdtemp(prefix="prism-bench-"))
    classes = work / "classes"
    classes.mkdir()
    try:
        built = subprocess.run([runner, "-jar", str(ecj), "-1.8", "-warn:none", "-proc:none",
                                "-d", str(classes)] + sources, capture_output=True, text=True)
        if built.returncode != 0:
            print(built.stdout + built.stderr)
            sys.exit("compile failed")
        subprocess.run([runner, "-cp", str(classes), "RenderBench"], check=False)
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
