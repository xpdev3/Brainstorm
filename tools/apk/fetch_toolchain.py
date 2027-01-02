#!/usr/bin/env python3
"""Fetches the Android build tools this repository needs — without the Android SDK.

The APK is built by hand here: ECJ compiles, D8 dexes, aapt2 links the resources, apksigner signs.
Those four are normally installed by Android Studio, which is a 3 GB download for four files. Three
of them travel inside npm packages published for other purposes, and the fourth is a tarball of the
platform's own ``android.jar``:

    @drxiaozhi/minapk 0.5.1   d8.jar, android.jar, apksigner.jar, ecj-3.45.0.jar
    aaptjs3 2.0.2             bin/x64/linux/aapt2

Both tarballs are pinned by sha256 below, so a fetch either produces the exact bytes this
repository's builds were tested against or fails loudly. Nothing is written outside ``build/tools``
(which is git-ignored), and a Java runtime is borrowed from the ``jdk4py`` wheel when there is no
``java`` on PATH — a JRE is all the toolchain needs, because ECJ is the compiler.

    python3 tools/apk/fetch_toolchain.py
    python3 tools/apk/fetch_toolchain.py --print-env
"""

import argparse
import hashlib
import os
import shutil
import stat
import subprocess
import sys
import tarfile
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_DEST = ROOT / "build" / "tools"

PACKAGES = [
    {
        "name": "@drxiaozhi/minapk",
        "version": "0.5.1",
        "url": "https://registry.npmjs.org/@drxiaozhi/minapk/-/minapk-0.5.1.tgz",
        "sha256": "5e411bfdf4a0eae820d34afb9727e0675dcb3cc04608f602ee427c2b949c9e65",
        "members": {
            "package/tools/d8.jar": "d8.jar",
            "package/tools/android.jar": "android.jar",
            "package/tools/apksigner.jar": "apksigner.jar",
            "package/tools/ecj-3.45.0.jar": "ecj.jar",
        },
    },
    {
        "name": "aaptjs3",
        "version": "2.0.2",
        "url": "https://registry.npmjs.org/aaptjs3/-/aaptjs3-2.0.2.tgz",
        "sha256": "26031bd1acb577edce91675ae92daf63cf85795d4e2399333edeb994dd9197e9",
        "members": {
            "package/bin/x64/linux/aapt2": "aapt2",
        },
    },
]

JDK_PACKAGE = "jdk4py==25.0.5.1"

# the dex verifier (tools/apk/verify/verifier.py) needs androguard; keep it out of the system python
VERIFIER_PACKAGE = "androguard"


def digest(path):
    sha = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            sha.update(block)
    return sha.hexdigest()


def download(url, target):
    print("  fetch %s" % url)
    request = urllib.request.Request(url, headers={"User-Agent": "brainstorm-apk-toolchain"})
    with urllib.request.urlopen(request, timeout=180) as response, open(target, "wb") as handle:
        shutil.copyfileobj(response, handle)


def fetch(dest, force):
    dest.mkdir(parents=True, exist_ok=True)
    for package in PACKAGES:
        wanted = {dest / name for name in package["members"].values()}
        if not force and all(path.exists() and path.stat().st_size > 4096 for path in wanted):
            print("  %s %s: already in %s" % (package["name"], package["version"], dest))
            continue
        tarball = dest / (package["name"].replace("/", "-").replace("@", "") + ".tgz")
        if not tarball.exists() or force:
            download(package["url"], tarball)
        actual = digest(tarball)
        if actual != package["sha256"]:
            tarball.unlink(missing_ok=True)
            raise SystemExit("sha256 mismatch for %s\n  expected %s\n  got      %s"
                             % (package["url"], package["sha256"], actual))
        print("  %s %s: sha256 ok" % (package["name"], package["version"]))
        with tarfile.open(tarball) as archive:
            for member, name in package["members"].items():
                extracted = archive.extractfile(member)
                if extracted is None:
                    raise SystemExit("%s is not in %s" % (member, tarball))
                target = dest / name
                with open(target, "wb") as handle:
                    shutil.copyfileobj(extracted, handle)
                mode = target.stat().st_mode
                target.chmod(mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
                print("    %-14s %9d bytes" % (name, target.stat().st_size))
        tarball.unlink(missing_ok=True)


def java(dest):
    """A JRE: PATH first, then the jdk4py wheel, which ships a full Temurin runtime."""
    found = os.environ.get("JAVA") or shutil.which("java")
    if found:
        return found
    runtime = dest / "jdk4py" / "java-runtime" / "bin" / "java"
    if runtime.exists():
        return str(runtime)
    print("  no java on PATH: installing %s into %s" % (JDK_PACKAGE, dest / "jdk4py"))
    result = subprocess.run([sys.executable, "-m", "pip", "install", "--quiet",
                             "--target", str(dest / "jdk4py"), JDK_PACKAGE],
                            capture_output=True, text=True)
    if result.returncode != 0:
        raise SystemExit("pip could not install %s\n%s" % (JDK_PACKAGE, result.stderr[-2000:]))
    if not runtime.exists():
        raise SystemExit("jdk4py installed but %s is missing" % runtime)
    return str(runtime)


def verifier(dest, force):
    """androguard, for the dex verifier: installed into build/tools/pylib, not the system python."""
    target = dest / "pylib"
    if not force and (target / "androguard").exists():
        print("  androguard: already in %s" % target)
        return target
    print("  installing %s into %s" % (VERIFIER_PACKAGE, target))
    result = subprocess.run([sys.executable, "-m", "pip", "install", "--quiet", "--target",
                             str(target), VERIFIER_PACKAGE], capture_output=True, text=True)
    if result.returncode != 0:
        print("  (androguard could not be installed: the dex verifier will be skipped)")
        print("  " + result.stderr.strip().splitlines()[-1] if result.stderr.strip() else "")
        return target
    return target


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dest", default=str(DEFAULT_DEST), help="where to unpack the tools")
    parser.add_argument("--force", action="store_true", help="re-download even if present")
    parser.add_argument("--print-env", action="store_true", help="only print the exports")
    args = parser.parse_args()

    dest = Path(args.dest)
    if not args.print_env:
        print("Android build tools -> %s" % dest)
        fetch(dest, args.force)
        verifier(dest, args.force)

    print()
    print("export JAVA=%s" % java(dest))
    for name, file in (("ECJ", "ecj.jar"), ("D8", "d8.jar"), ("AAPT2", "aapt2"),
                       ("APKSIGNER", "apksigner.jar"), ("AAPT2_FRAMEWORK", "android.jar")):
        print("export %s=%s" % (name, dest / file))
    print("export PYTHONPATH=%s" % (dest / "pylib"))


if __name__ == "__main__":
    main()
