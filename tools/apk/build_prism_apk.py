#!/usr/bin/env python3
"""Builds the Prism Android app — a glass clock widget — with no Gradle and no Android SDK.

The pipeline is the same shape as ``build_apk.py`` (TiltSecret), with the two extra stages an app
that ships resources needs:

    1. aapt2 compile + link       -> binary manifest, resources.arsc, res/, and R.java
    2. ECJ                        -> the engine (projects/prism/src) and the app
    3. D8                         -> classes.dex
    4. audit                      -> every framework member the dex touches, against an allowlist,
                                    and every component the manifest names, against the dex
    5. package + sign             -> aapt2's output + classes.dex, aligned, v2 + v3 signed
    6. verify                     -> apksigner, aapt2 dump, and the dex verifier

Stage 1 runs before stage 2 because the app compiles against the ``R`` class aapt2 generates — so
the packager is invoked twice: once with ``--link-only``, once with ``--linked``.

    python3 tools/apk/build_prism_apk.py
    python3 tools/apk/build_prism_apk.py --out /tmp/prism.apk --unsigned

The tools come from ``tools/apk/fetch_toolchain.py`` (npm-published d8/aapt2/apksigner/ecj plus the
platform's android.jar) unless the environment points somewhere else:

    JAVA  ECJ  D8  AAPT2  APKSIGNER  AAPT2_FRAMEWORK

Reusing a compiled dex skips stages 1-4, which is what you want when only the packaging changed:

    python3 tools/apk/build_prism_apk.py --reuse-dex build/apk-prism/dex/classes.dex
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
import dexref  # noqa: E402  (local module)

ROOT = Path(__file__).resolve().parents[2]
TOOLS = ROOT / "build" / "tools"
PROJECT = ROOT / "projects" / "prism"
ENGINE_SRC = PROJECT / "src"
APP_SRC = PROJECT / "android" / "src"
RES_DIR = PROJECT / "android" / "res"
MANIFEST = PROJECT / "android" / "AndroidManifest.xml"
ALLOWLIST = Path(__file__).resolve().parent / "framework-api-prism.txt"

APP_ID = "brainstorm.prism"
KEYSTORE = ROOT / "tools" / "apk" / "prism.p12"
KEY_ALIAS = "prism"
KEY_PASS = "prism"
VERSION = "1.1.1"
VERSION_CODE = 4
MIN_API = 26
TARGET_API = 34

# The CLI front end and the desktop audit stay out of the APK: a phone has no PNG to write and no
# home screen asks for a contrast report. Everything they share with the widget — Renderer, Material,
# Strokes, WidgetSpec, Palette — is exactly what the widget calls.
DESKTOP_ONLY = {"Prism.java", "Audit.java"}

# classes D8 itself may reference in a dex it writes; they are not ours and not in android.jar
IGNORED_PREFIXES = ("Ldalvik/annotation/", "Ljava/lang/invoke/", "Ljava/lang/reflect/")


def resolve(env_name, local_name, which=True):
    value = os.environ.get(env_name)
    if value:
        return Path(value)
    local = TOOLS / local_name
    if local.exists():
        return local
    if which:
        found = shutil.which(local_name)
        if found:
            return Path(found)
    raise SystemExit("missing %s\nrun: python3 tools/apk/fetch_toolchain.py\n"
                     "(it downloads d8, aapt2, apksigner, ECJ and android.jar into build/tools)"
                     % env_name)


def resolve_java():
    value = os.environ.get("JAVA") or shutil.which("java")
    if value:
        return Path(value)
    runtime = TOOLS / "jdk4py" / "java-runtime" / "bin" / "java"
    if runtime.exists():
        return runtime
    raise SystemExit("no java found\nset JAVA=/path/to/java, or run "
                     "python3 tools/apk/fetch_toolchain.py (it installs a JRE into build/tools)")


def run(command, **kwargs):
    printable = " ".join(str(part) for part in command)
    print("  $ " + (printable if len(printable) < 200 else printable[:197] + "..."))
    result = subprocess.run([str(part) for part in command], **kwargs)
    if result.returncode != 0:
        raise SystemExit("command failed with exit code %d" % result.returncode)
    return result


def java_sources(*roots):
    files = []
    for root in roots:
        files.extend(sorted(str(path) for path in Path(root).rglob("*.java")
                            if path.name not in DESKTOP_ONLY))
    return files


def load_allowlist():
    members = {}
    if ALLOWLIST.exists():
        for raw in ALLOWLIST.read_text().splitlines():
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            member = line.split(None, 1)[0]
            members[member] = line[len(member):].strip()
    return members


def audit(dex_path, write_allowlist, framework):
    """Every android/… member the dex references must be listed, and every class must exist."""
    dex = dexref.Dex(dex_path)
    referenced = dex.framework_members()
    allowed = load_allowlist()

    if write_allowlist:
        existing = ALLOWLIST.read_text() if ALLOWLIST.exists() else ""
        header = ("# Framework members the Prism dex references, one per line.\n"
                  "# Regenerate with: python3 tools/apk/build_prism_apk.py --write-framework\n"
                  "# A member here is a promise that android.jar has it; ECJ checks that at compile\n"
                  "# time, so the list is a review surface rather than a second compiler.\n")
        ALLOWLIST.write_text(header + "\n".join(referenced) + "\n")
        print("  wrote %d members -> %s" % (len(referenced), ALLOWLIST))
        return

    unknown = [member for member in referenced if member not in allowed]
    print("  framework members referenced: %d (listed in %s)" % (len(referenced), ALLOWLIST.name))
    if unknown:
        for member in unknown:
            print("    not listed: " + member)
        raise SystemExit("the dex references framework members that %s does not list.\n"
                         "Check each one against the platform API, then either fix the code or\n"
                         "re-run with --write-framework." % ALLOWLIST.name)

    # classes, not just members: a method on a class that android.jar does not have is the
    # TiltSecret 1.2.0 bug, and a Java-9+ API that ECJ resolved from the host JDK looks the same
    with zipfile.ZipFile(framework) as framework_zip:
        present = set(framework_zip.namelist())
    owners = set()
    for owner, _, _ in dex.methods():
        owners.add(owner)
    for owner, _, _ in dex.fields():
        owners.add(owner)
    missing = []
    for owner in sorted(owners):
        if not owner.startswith(("Landroid/", "Ljava/", "Ljavax/")):
            continue
        if owner.startswith(IGNORED_PREFIXES):
            continue
        if owner[1:-1] + ".class" not in present:
            missing.append(owner)
    print("  classes referenced: %d, all present in %s" % (len(owners), Path(framework).name))
    if missing:
        for owner in missing:
            print("    not in the framework: " + owner)
        raise SystemExit("the dex references classes the platform image does not have")


def verify_dex(dex):
    """Runs the repository's dex verifier over the whole dex (not just one class).

    It is the only check in the pipeline that looks at what ART would look at — register kinds,
    invoke forms, branch joins — and it caught the 1.3.0 crash on TiltSecret. Its one dependency is
    androguard, which ``fetch_toolchain.py`` installs into build/tools/pylib, so a fresh checkout
    has it without touching the system python.
    """
    verifier = Path(__file__).resolve().parent / "verify" / "verifier.py"
    env = dict(os.environ)
    local = str(TOOLS / "pylib")
    env["PYTHONPATH"] = local + (os.pathsep + env["PYTHONPATH"] if env.get("PYTHONPATH") else "")
    print("\n[verify] dex verifier")
    result = subprocess.run([sys.executable, str(verifier), "--dex", str(dex), "--structure"],
                            capture_output=True, text=True, env=env)
    output = (result.stdout + result.stderr).strip()
    for line in output.splitlines()[:24]:
        print("  " + line)
    if "No module named 'androguard'" in output:
        print("  (skipped: python3 -m pip install --target %s androguard)" % local)
        return
    if result.returncode != 0:
        raise SystemExit("the dex verifier rejected the build")


def main():
    parser = argparse.ArgumentParser(description="Build the Prism APK")
    parser.add_argument("--out", default=str(ROOT / "dist" / ("prism-%s.apk" % VERSION)))
    parser.add_argument("--build-dir", default=str(ROOT / "build" / "apk-prism"))
    parser.add_argument("--reuse-dex", default=None, metavar="PATH",
                        help="skip compile/dex/audit and package this classes.dex")
    parser.add_argument("--unsigned", action="store_true", help="stop after packaging")
    parser.add_argument("--write-framework", action="store_true",
                        help="rewrite framework-api-prism.txt from the dex and exit")
    args = parser.parse_args()

    java = resolve_java()
    aapt2 = resolve("AAPT2", "aapt2")
    apksigner = resolve("APKSIGNER", "apksigner.jar")
    framework = resolve("AAPT2_FRAMEWORK", "android.jar", which=False)

    build = Path(args.build_dir)
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)

    print("Prism %s — APK build" % VERSION)
    print("  java      : %s" % java)
    print("  aapt2     : %s" % aapt2)
    print("  apksigner : %s" % apksigner)
    print("  framework : %s" % framework)

    env = dict(os.environ)
    env["JAVA"] = str(java)
    env["AAPT2"] = str(aapt2)
    env["APKSIGNER"] = str(apksigner)
    env["AAPT2_FRAMEWORK"] = str(framework)
    packager = Path(__file__).resolve().parent / "package_apk.py"

    if args.reuse_dex:
        dex = Path(args.reuse_dex).resolve()
        if not dex.exists():
            raise SystemExit("no dex at " + str(dex))
        print("\n[1-4/6] reusing %s (%d bytes)" % (dex, dex.stat().st_size))
    else:
        ecj = resolve("ECJ", "ecj.jar")
        d8 = resolve("D8", "d8.jar")
        print("  compiler  : %s" % ecj)
        print("  d8        : %s" % d8)

        if build.exists():
            shutil.rmtree(build)
        classes = build / "classes"
        gen = build / "gen"
        dex_out = build / "dex"
        for directory in (classes, gen, dex_out):
            directory.mkdir(parents=True, exist_ok=True)
        linked = build / "linked.apk"

        # ---- 1. resources: compile, link, and generate R -------------------------
        print("\n[1/6] aapt2  (compile res, link, generate R.java)")
        run([sys.executable, str(packager), "--link-only",
             "--manifest", str(MANIFEST), "--res", str(RES_DIR),
             "--gen", str(gen), "--out", str(linked),
             "--min-sdk", str(MIN_API), "--target-sdk", str(TARGET_API),
             "--version-code", str(VERSION_CODE), "--version-name", VERSION], env=env)
        r_java = gen / "brainstorm" / "prism" / "R.java"
        if not r_java.exists():
            raise SystemExit("aapt2 did not generate %s — is --java supported?" % r_java)

        # ---- 2. compile ----------------------------------------------------------
        print("\n[2/6] ECJ  (engine + app + R)")
        sources = java_sources(ENGINE_SRC, APP_SRC) + [str(r_java)]
        print("  sources   : %d files" % len(sources))
        run([java, "-jar", ecj, "-1.8", "-warn:none", "-proc:none",
             "-cp", str(framework), "-d", classes] + sources)

        # ---- 3. dex --------------------------------------------------------------
        print("\n[3/6] D8  (classes.dex)")
        class_files = [str(path) for path in sorted(classes.rglob("*.class"))]
        print("  class files: %d" % len(class_files))
        run([java, "-cp", d8, "com.android.tools.r8.D8",
             "--min-api", str(MIN_API), "--lib", str(framework),
             "--output", dex_out] + class_files)
        dex = dex_out / "classes.dex"
        if not dex.exists():
            raise SystemExit("d8 did not produce classes.dex")
        print("  classes.dex: %d bytes" % dex.stat().st_size)

        # ---- 4. audit ------------------------------------------------------------
        print("\n[4/6] framework audit")
        audit(dex, args.write_framework, framework)
        if args.write_framework:
            return

        print("\n      manifest <-> dex")
        run([sys.executable, str(Path(__file__).resolve().parent / "manifest_check.py"),
             "--manifest", str(MANIFEST), "--dex", str(dex)])

    # ---- 5-6. package, align, sign, verify -------------------------------------
    print("\n[5/6] package + align + sign")
    print("\n[6/6] verify")
    command = [sys.executable, str(packager), "--dex", str(dex), "--out", str(out),
               "--min-sdk", str(MIN_API),
               "--keystore", str(KEYSTORE), "--ks-alias", KEY_ALIAS, "--ks-pass", KEY_PASS]
    if args.reuse_dex is None:
        command += ["--linked", str(build / "linked.apk")]
    else:
        command += ["--manifest", str(MANIFEST)]
        if RES_DIR.exists():
            command += ["--res", str(RES_DIR)]
    if args.unsigned:
        command.append("--unsigned")
    run(command, env=env)

    if not args.unsigned:
        verify_dex(dex)

    with zipfile.ZipFile(out) as archive:
        names = archive.namelist()
        print("\n  entries   : %d" % len(names))
        for required in ("AndroidManifest.xml", "resources.arsc", "classes.dex"):
            if required not in names:
                raise SystemExit("APK is missing " + required)
        for name in names:
            if name.startswith(("android/", "java/")):
                raise SystemExit("framework classes leaked into the APK: " + name)

    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    print("\nAPK       : %s" % out)
    print("size      : %d bytes" % out.stat().st_size)
    print("sha256    : %s" % digest)
    print("package   : %s" % APP_ID)
    print("version   : %s (code %d)" % (VERSION, VERSION_CODE))
    print("sdk       : %d..%d" % (MIN_API, TARGET_API))


if __name__ == "__main__":
    main()
