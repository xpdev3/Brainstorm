#!/usr/bin/env python3
"""Builds the TiltSecret Android APK without Gradle and without the Android SDK.

What it does, in order:

1. compiles the compile-time framework stubs (``android/**``) that stand in for ``android.jar``
2. compiles the engine (``projects/tiltsecret/src``) and the app (``projects/tiltsecret/android/src``)
3. converts the class files to ``classes.dex`` with the R8/D8 jar
4. encodes ``AndroidManifest.xml`` to binary AXML
5. zips ``AndroidManifest.xml`` + ``classes.dex``
6. signs with apksig (v1 + v2 + v3), using a keystore it creates on first run
7. verifies the signature and dumps the manifest back out

Everything it needs is a JDK (or just a JRE plus the compiler jar), ``d8``, ``apksig`` and this
repository. See ``tools/apk/README.md`` for the jars and the environment variables that point at
them.

    python3 tools/apk/build_apk.py --out dist/tiltsecret-1.2.2.apk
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
VERSION = "1.2.2"
VERSION_CODE = 3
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
    args = parser.parse_args()

    java = os.environ.get("JAVA") or shutil.which("java")
    if not java:
        raise SystemExit("no java found; set JAVA=/path/to/java")
    ecj = env_path("ECJ")
    d8 = env_path("D8")
    apksig = env_path("APKSIG", required=not args.unsigned)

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

    # ---- 5. manifest --------------------------------------------------------
    print("\n[5/8] binary AndroidManifest.xml")
    manifest_bytes = axml.encode(MANIFEST)
    decoded = axml.describe(manifest_bytes)
    (build / "AndroidManifest.xml").write_bytes(manifest_bytes)
    print("  %d bytes, %d elements, root <%s>" % (len(manifest_bytes), len(decoded),
                                                  decoded[0][0]))

    # ---- 5. package ---------------------------------------------------------
    print("\n[6/8] package")
    payload = build / "unsigned.apk"
    with zipfile.ZipFile(payload, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in (("AndroidManifest.xml", manifest_bytes),
                           ("classes.dex", dex.read_bytes())):
            info = zipfile.ZipInfo(name, date_time=(2026, 12, 29, 12, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, data)
    print("  %s (%d bytes)" % (payload.name, payload.stat().st_size))

    if args.unsigned:
        shutil.copyfile(payload, out)
        print("\nunsigned APK -> %s" % out)
        return

    # ---- 6. sign ------------------------------------------------------------
    print("\n[7/8] sign")
    keystore = Path(args.keystore) if args.keystore else build / "tiltsecret.keystore"
    if not keystore.exists():
        print("  creating " + str(keystore))
        keytool = shutil.which("keytool")
        command = [keytool] if keytool else [java, "sun.security.tools.keytool.Main"]
        run(command + ["-genkeypair", "-keystore", keystore, "-storetype", "PKCS12",
                       "-alias", KEYSTORE_ALIAS, "-keyalg", "RSA", "-keysize", "2048",
                       "-validity", "10000", "-dname", KEYSTORE_DNAME,
                       "-storepass", KEYSTORE_PASSWORD, "-keypass", KEYSTORE_PASSWORD,
                       "-noprompt"], stdout=subprocess.DEVNULL)

    driver = build / "signer"
    driver.mkdir(exist_ok=True)
    run([java, "-jar", ecj, "-8", "-nowarn", "-cp", apksig, "-d", driver,
         str(Path(__file__).resolve().parent / "ApkSign.java")])
    run([java, "-cp", os.pathsep.join([str(driver), str(apksig)]), "ApkSign", "sign",
         keystore, KEYSTORE_PASSWORD, KEYSTORE_ALIAS, KEYSTORE_PASSWORD, payload, out])

    # ---- 7. verify ----------------------------------------------------------
    print("\n[8/8] verify")
    run([java, "-cp", os.pathsep.join([str(driver), str(apksig)]), "ApkSign", "verify", out])
    with zipfile.ZipFile(out) as archive:
        names = archive.namelist()
        print("  entries   : " + ", ".join(names))
        if names.count("AndroidManifest.xml") != 1 or "classes.dex" not in names:
            raise SystemExit("APK is missing the manifest or the dex")
        for name in names:
            if name.startswith("android/"):
                raise SystemExit("framework stubs leaked into the APK: " + name)
    aapt2 = os.environ.get("AAPT2")
    if aapt2 and Path(aapt2).exists():
        print("\n  aapt2 dump badging:")
        result = subprocess.run([aapt2, "dump", "badging", str(out)],
                                capture_output=True, text=True)
        for line in (result.stdout or result.stderr).splitlines()[:12]:
            print("    " + line)

    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    print("\nAPK       : %s" % out)
    print("size      : %d bytes" % out.stat().st_size)
    print("sha256    : %s" % digest)
    print("package   : %s" % APP_ID)
    print("version   : %s (code %d)" % (VERSION, VERSION_CODE))


if __name__ == "__main__":
    main()
