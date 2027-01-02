#!/usr/bin/env python3
"""Builds the TiltSecret Android APK without Gradle and without the Android SDK.

What it does, in order:

1. compiles the compile-time framework stubs (``android/**``) that stand in for ``android.jar``
2. compiles the engine (``projects/tiltsecret/src``) and the app (``projects/tiltsecret/android/src``)
3. converts the class files to ``classes.dex`` with the R8/D8 jar
4. audits the dex against the framework members the project is allowed to use
5. runs ``aapt2 link``: binary ``AndroidManifest.xml`` *and* ``resources.arsc``
6. zips and aligns ``AndroidManifest.xml`` + ``resources.arsc`` + ``classes.dex``
7. signs with ``apksigner`` (v1 + v2 + v3) and the committed keystore
8. verifies the signature and dumps the manifest back out

Steps 5-8 live in ``package_apk.py``. They use Google's own tools (``aapt2`` and
``apksigner.jar``, both shipped inside apktool's jar) rather than the hand-written AXML encoder in
``axml.py``, because 1.2.2 shipped an APK that passed every local check and was still refused by a
phone with "There was a problem parsing the package".

Needs a JDK/JRE, ``d8`` (only when compiling), ``aapt2``, ``apksigner.jar`` and this repository.
See ``tools/apk/README.md`` for the environment variables that point at them.

    python3 tools/apk/build_apk.py --out dist/tiltsecret-1.2.3.apk

When the Java sources have not changed, the dex can be reused and the packaging/signing exercised
without a compiler:

    python3 tools/apk/build_apk.py --reuse-dex build/apk/dex/classes.dex --out /tmp/x.apk
"""

import argparse
import hashlib
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import axml  # noqa: E402  (local module)
import dexref  # noqa: E402  (local module)

ROOT = Path(__file__).resolve().parents[2]
PROJECT = ROOT / "projects" / "tiltsecret"
ENGINE_SRC = PROJECT / "src"
APP_SRC = PROJECT / "android" / "src"
STUB_SRC = PROJECT / "android" / "stubs"
MANIFEST = PROJECT / "android" / "AndroidManifest.xml"

APP_ID = "brainstorm.tiltsecret"
VERSION = "1.3.1"
VERSION_CODE = 6
MIN_API = 21

KEYSTORE_ALIAS = "tiltsecret"
KEYSTORE_PASSWORD = "tiltsecret"
KEYSTORE_DNAME = "CN=TiltSecret, OU=Brainstorm, O=Brainstorm Labs, L=Delhi, C=IN"


def env_path(name, required=True):
    value = os.environ.get(name)
    if value:
        return Path(value)
    if required:
        raise SystemExit(
            "missing environment variable %s\n"
            "see tools/apk/README.md for the jars it should point at" % name)
    return None


def run(command, **kwargs):
    printable = " ".join(str(part) for part in command)
    print("  $ " + printable if len(printable) < 160 else "  $ " + printable[:157] + "...")
    result = subprocess.run([str(part) for part in command], **kwargs)
    if result.returncode != 0:
        raise SystemExit("command failed with exit code %d" % result.returncode)
    return result


def java_sources(*roots):
    files = []
    for root in roots:
        files.extend(sorted(str(path) for path in Path(root).rglob("*.java")))
    return files


def main():
    parser = argparse.ArgumentParser(description="Build the TiltSecret APK")
    parser.add_argument("--out", default=str(ROOT / "dist" / ("tiltsecret-%s.apk" % VERSION)),
                        help="output .apk path")
    parser.add_argument("--build-dir", default=str(ROOT / "build" / "apk"),
                        help="scratch directory")
    parser.add_argument("--keystore", default=None,
                        help="PKCS12 keystore (created on first run if missing)")
    parser.add_argument("--unsigned", action="store_true",
                        help="stop after packaging, do not sign")
    parser.add_argument("--reuse-dex", default=None, metavar="PATH",
                        help="skip compilation and package this existing classes.dex "
                             "(useful when ECJ/D8 are unavailable but the code is unchanged)")
    args = parser.parse_args()

    java = os.environ.get("JAVA") or shutil.which("java")
    if not java:
        raise SystemExit("no java found; set JAVA=/path/to/java")
    ecj = env_path("ECJ", required=not args.reuse_dex)
    d8 = env_path("D8", required=not args.reuse_dex)
    aapt2 = os.environ.get("AAPT2") or shutil.which("aapt2")
    apksigner = os.environ.get("APKSIGNER") or shutil.which("apksigner")

    build = Path(args.build_dir)
    if build.exists():
        shutil.rmtree(build)
    classes = build / "classes"
    stubs_out = build / "stubs"
    dex_out = build / "dex"
    for directory in (classes, stubs_out, dex_out):
        directory.mkdir(parents=True, exist_ok=True)
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)

    print("TiltSecret %s — APK build" % VERSION)
    print("  java      : " + str(java))
    print("  compiler  : " + str(ecj))
    print("  d8        : " + str(d8))

    if args.reuse_dex:
        print("\n[1-3/8] reusing an existing dex (compilation skipped)")
        dex = Path(args.reuse_dex).resolve()
        if not dex.exists():
            raise SystemExit("no dex at " + str(dex))
        print("  classes.dex: %d bytes (%s)" % (dex.stat().st_size, dex))
    else:
        # ---- 1. framework stubs -------------------------------------------------
        print("\n[1/8] framework stubs")
        stub_files = java_sources(STUB_SRC)
        run([java, "-jar", ecj, "-8", "-nowarn", "-proc:none", "-d", stubs_out] + stub_files)

        # ---- 2. engine + app ----------------------------------------------------
        print("\n[2/8] engine and app classes")
        sources = java_sources(ENGINE_SRC, APP_SRC)
        print("  sources   : %d files" % len(sources))
        run([java, "-jar", ecj, "-8", "-nowarn", "-proc:none",
             "-cp", stubs_out, "-d", classes] + sources)

        # ---- 3. dex -------------------------------------------------------------
        print("\n[3/8] classes.dex")
        class_files = [str(p) for p in sorted(classes.rglob("*.class"))]
        print("  class files: %d" % len(class_files))
        run([java, "-cp", d8, "com.android.tools.r8.D8", "--min-api", str(MIN_API),
             "--output", dex_out] + class_files)
        dex = dex_out / "classes.dex"
        if not dex.exists():
            raise SystemExit("d8 did not produce classes.dex")
        print("  classes.dex: %d bytes" % dex.stat().st_size)


    # ---- 4. framework API audit ---------------------------------------------
    print("\n[4/8] framework API audit")
    allowed = {}
    for line in (Path(__file__).resolve().parent / "framework-api.txt").read_text().splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        member = line.split()[0]
        allowed[member] = line[len(member):].strip()
    referenced = dexref.Dex(dex).framework_members()
    unknown = [member for member in referenced if member not in allowed]
    print("  framework members referenced: %d (all listed in framework-api.txt)" % len(referenced))
    if unknown:
        for member in unknown:
            print("    not documented: " + member)
        raise SystemExit(
            "the dex references framework members that framework-api.txt does not list.\n"
            "Check each one against the platform API, fix the stub if the member does not exist, "
            "then add it to tools/apk/framework-api.txt.")
    stale = sorted(set(allowed) - set(referenced))
    if stale:
        print("  (listed but no longer referenced: %d)" % len(stale))

    # the same disagreement is possible in the manifest: a component named there that the dex does
    # not define installs fine and then crashes on launch (Prism 1.0.0 shipped exactly that)
    run([sys.executable, str(Path(__file__).resolve().parent / "manifest_check.py"),
         "--manifest", str(MANIFEST), "--dex", str(dex)])

    # ---- 5. manifest --------------------------------------------------------
    # ---- 5-8. manifest, package, align, sign, verify ------------------------
    # aapt2 produces the binary manifest *and* resources.arsc; apksigner produces the
    # v1+v2+v3 signatures. The hand-written AXML encoder is kept only as a fallback, because
    # 1.2.2 proved that an APK can pass every local check and still be rejected by a phone.
    print("\n[5/8] aapt2 link  (binary manifest + resources.arsc)")
    print("\n[6/8] package + align")
    print("\n[7/8] apksigner (v1 + v2 + v3)")
    print("\n[8/8] verify")
    packager = Path(__file__).resolve().parent / "package_apk.py"
    command = [sys.executable, str(packager), "--dex", str(dex), "--out", str(out),
               "--min-sdk", str(MIN_API)]
    if args.unsigned:
        command.append("--unsigned")
    env = dict(os.environ)
    env.setdefault("JAVA", java)
    if aapt2:
        env.setdefault("AAPT2", aapt2)
    if apksigner:
        env.setdefault("APKSIGNER", apksigner)
    run(command, env=env)

    with zipfile.ZipFile(out) as archive:
        names = archive.namelist()
        print("  entries   : " + ", ".join(names))
        for required in ("AndroidManifest.xml", "resources.arsc", "classes.dex"):
            if required not in names:
                raise SystemExit("APK is missing " + required)
        for name in names:
            if name.startswith("android/"):
                raise SystemExit("framework stubs leaked into the APK: " + name)

    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    print("\nAPK       : %s" % out)
    print("size      : %d bytes" % out.stat().st_size)
    print("sha256    : %s" % digest)
    print("package   : %s" % APP_ID)
    print("version   : %s (code %d)" % (VERSION, VERSION_CODE))


if __name__ == "__main__":
    main()
