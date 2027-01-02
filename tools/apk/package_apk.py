#!/usr/bin/env python3
"""Package and sign an APK the way the platform expects.

This replaces the hand-written AXML encoder and the hand-rolled zip step with the real build tools:

    aapt2 compile   -> .flat resources
    aapt2 link      -> binary AndroidManifest.xml + resources.arsc + compiled res/
    zip (aligned)   -> everything aapt2 linked, plus classes.dex
    apksigner       -> v2 + v3 signatures (v1 only when minSdk < 24)

Why: 1.2.2 shipped an APK whose manifest was written by ``tools/apk/axml.py``. It parsed under
aapt2 and apktool, so every check in the build passed, but the phone's installer rejected it
("There was a problem parsing the package"). Comparing the bytes against aapt2's own output showed
three deviations:

  * android-namespaced attributes carried ns = 0xFFFFFFFF (no namespace) instead of the string
    index of ``http://schemas.android.com/apk/res/android``, so anything that resolves attributes
    by namespace (``AttributeSet.getAttributeValue(ns, name)``) saw nothing;
  * every start element had ``idIndex = 1``, claiming a non-existent ``android:id`` attribute;
  * the package contained no ``resources.arsc`` at all.

aapt2 tolerates all three; the platform's installer does not. This script no longer emits any of
them: the manifest is aapt2's, and the resource table is aapt2's.

Two callers use it:

  * ``build_apk.py`` (TiltSecret) — no resources, so it links a manifest and adds a dex;
  * ``build_prism_apk.py`` (Prism) — resources, so it links twice: once with ``--link-only`` to get
    ``R.java`` before the Java is compiled, then again with ``--linked`` to package the dex.

Usage (needs aapt2 + apksigner on PATH or via env):

    python3 tools/apk/package_apk.py --dex build/apk/dex/classes.dex --out dist/tiltsecret-1.2.3.apk
    python3 tools/apk/package_apk.py --manifest M --res R --link-only --gen build/gen --out build/linked.apk
    python3 tools/apk/package_apk.py --linked build/linked.apk --dex X --out dist/prism-1.0.0.apk
"""

import argparse
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APK_DIR = ROOT / "projects" / "tiltsecret" / "android"
MANIFEST = APK_DIR / "AndroidManifest.xml"
KEYSTORE = ROOT / "tools" / "apk" / "tiltsecret.keystore"
KEYSTORE_PASS = "tiltsecret"
KEY_ALIAS = "tiltsecret"


def tool(env_name, default):
    """Path of an external tool, from the environment or PATH."""
    value = os.environ.get(env_name) or default
    if os.sep in value:
        return value
    for directory in os.environ.get("PATH", "").split(os.pathsep):
        candidate = os.path.join(directory, value)
        if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
            return candidate
    return value


JAVA = tool("JAVA", "java")
AAPT2 = tool("AAPT2", "aapt2")
APKSIGNER = tool("APKSIGNER", "apksigner.jar")


def framework():
    """The framework resource table aapt2 resolves android: attributes against."""
    candidates = [os.environ.get("AAPT2_FRAMEWORK"),
                  str(ROOT / "build" / "tools" / "android.jar"),
                  os.path.expanduser("~/.local/share/apktool/framework/1.apk")]
    for candidate in candidates:
        if candidate and os.path.isfile(candidate):
            return candidate
    raise SystemExit(
        "no framework resource table found.\n"
        "aapt2 needs one to resolve android: attributes. Point AAPT2_FRAMEWORK at an android.jar\n"
        "(tools/apk/fetch_toolchain.py puts one in build/tools/) or at apktool's framework apk.")


def run(cmd):
    print("  $ " + " ".join(str(part) for part in cmd))
    subprocess.run([str(part) for part in cmd], check=True, stdout=sys.stdout,
                   stderr=subprocess.STDOUT)


def compile_resources(res_dirs, tmp):
    """aapt2 compile: every res directory into one zip of .flat files."""
    flats = []
    for index, directory in enumerate(res_dirs):
        out = os.path.join(tmp, "res-%d.zip" % index)
        run([AAPT2, "compile", "--dir", directory, "-o", out])
        flats.append(out)
    return flats


def link(out, manifest, flats, gen, min_sdk, target_sdk, version_code, version_name):
    """aapt2 link: manifest + resources -> binary manifest + resources.arsc (+ R.java)."""
    cmd = [AAPT2, "link", "-o", out, "-I", framework(), "--manifest", str(manifest)]
    if gen:
        cmd += ["--java", gen]
    if min_sdk is not None:
        cmd += ["--min-sdk-version", str(min_sdk)]
    if target_sdk is not None:
        cmd += ["--target-sdk-version", str(target_sdk)]
    if version_code is not None:
        cmd += ["--version-code", str(version_code)]
    if version_name:
        cmd += ["--version-name", version_name]
    run(cmd + list(flats))
    return out


def build_zip(linked, dex_path, out_path, assets_dirs=()):
    """Re-zip everything aapt2 linked, add the dex and any assets, align the stored entries."""
    src = zipfile.ZipFile(linked)
    entries = []
    for info in src.infolist():
        if info.is_dir():
            continue
        # resources.arsc is stored so the platform can mmap it; the rest is compressed
        method = zipfile.ZIP_STORED if info.filename == "resources.arsc" else zipfile.ZIP_DEFLATED
        entries.append((info.filename, src.read(info.filename), method))

    if dex_path:
        entries.append(("classes.dex", Path(dex_path).read_bytes(), zipfile.ZIP_DEFLATED))

    for directory in assets_dirs:
        root = Path(directory)
        for path in sorted(root.rglob("*")):
            if path.is_file():
                name = "assets/" + path.relative_to(root).as_posix()
                entries.append((name, path.read_bytes(), zipfile.ZIP_DEFLATED))

    with zipfile.ZipFile(out_path, "w") as out:
        for name, data, method in entries:
            info = zipfile.ZipInfo(name, date_time=(2026, 12, 29, 12, 0, 0))
            info.compress_type = method
            info.external_attr = 0o644 << 16
            out.writestr(info, data)

    align(out_path)


def align(path):
    """Rewrite the archive so every STORED entry's data starts 4-byte aligned."""
    with zipfile.ZipFile(path) as z:
        items = [(i, z.read(i.filename)) for i in z.infolist()]
    tmp = str(path) + ".aligned"
    with zipfile.ZipFile(tmp, "w") as out:
        for info, data in items:
            new = zipfile.ZipInfo(info.filename, date_time=info.date_time)
            new.compress_type = info.compress_type
            new.external_attr = info.external_attr
            if info.compress_type == zipfile.ZIP_STORED:
                new.extra = _alignment_extra(out, new.filename, len(data))
            out.writestr(new, data)
    os.replace(tmp, path)


def _alignment_extra(archive, name, size):
    """Padding extra field that lands the entry's data on a 4-byte boundary."""
    # Local file header: 30 bytes + name + extra; data offset must be 4-aligned.
    offset = archive.fp.tell() if hasattr(archive, "fp") else 0
    header = 30 + len(name.encode("utf-8"))
    pad = (4 - ((offset + header) % 4)) % 4
    if pad == 0:
        return b""
    # Extra field: id 0xd935 ("zipalign"), length, then padding bytes.
    body = b"\x00" * pad
    return struct.pack("<HH", 0xD935, len(body)) + body


def sign(unsigned, out_path, min_sdk, keystore=KEYSTORE, alias=KEY_ALIAS,
         password=KEYSTORE_PASS):
    # v1 is dead weight on a minSdk >= 24 package: v2 covers every device the app installs on.
    v1 = min_sdk < 24
    run([JAVA, "-jar", APKSIGNER, "sign",
         "--ks", str(keystore), "--ks-pass", "pass:" + password,
         "--ks-key-alias", alias, "--key-pass", "pass:" + password,
         "--min-sdk-version", str(min_sdk),
         "--v1-signing-enabled", "true" if v1 else "false",
         "--v2-signing-enabled", "true",
         "--v3-signing-enabled", "true",
         "--out", str(out_path), unsigned])


def verify(apk, min_sdk):
    run([JAVA, "-jar", APKSIGNER, "verify", "--verbose", "--print-certs",
         "--min-sdk-version", str(min_sdk), str(apk)])
    run([AAPT2, "dump", "badging", str(apk)])


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dex", default=None, help="classes.dex to package")
    parser.add_argument("--out", required=True, help="output APK")
    parser.add_argument("--manifest", default=str(MANIFEST), help="text AndroidManifest.xml")
    parser.add_argument("--res", action="append", default=[],
                        help="resource directory to compile (repeatable)")
    parser.add_argument("--assets", action="append", default=[],
                        help="assets directory to copy into the APK (repeatable)")
    parser.add_argument("--gen", default=None, help="write the generated R.java here")
    parser.add_argument("--linked", default=None,
                        help="package this already linked APK instead of linking one")
    parser.add_argument("--link-only", action="store_true",
                        help="compile + link to --out (and R.java to --gen), then stop")
    parser.add_argument("--min-sdk", type=int, default=21)
    parser.add_argument("--target-sdk", type=int, default=None)
    parser.add_argument("--version-code", type=int, default=None)
    parser.add_argument("--version-name", default=None)
    parser.add_argument("--keystore", default=str(KEYSTORE),
                        help="signing keystore (.p12 is read as PKCS#12)")
    parser.add_argument("--ks-alias", default=KEY_ALIAS)
    parser.add_argument("--ks-pass", default=KEYSTORE_PASS)
    parser.add_argument("--unsigned", action="store_true",
                        help="stop after packaging; do not sign")
    args = parser.parse_args()

    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)

    if args.link_only:
        if not args.res:
            raise SystemExit("--link-only needs at least one --res directory")
        with tempfile.TemporaryDirectory() as tmp:
            if args.gen:
                Path(args.gen).mkdir(parents=True, exist_ok=True)
            flats = compile_resources(args.res, tmp)
            link(out, args.manifest, flats, args.gen, args.min_sdk, args.target_sdk,
                 args.version_code, args.version_name)
        print("\nlinked  -> %s" % out)
        return

    if args.linked and not Path(args.linked).exists():
        raise SystemExit("no linked apk at " + args.linked)
    if not args.linked and not args.dex:
        raise SystemExit("either --linked or --dex is required")

    with tempfile.TemporaryDirectory() as tmp:
        if args.linked:
            print("[1/4] aapt2 link  (reusing %s)" % args.linked)
            linked = args.linked
        else:
            print("[1/4] aapt2 link  (manifest -> binary XML + resources.arsc)")
            flats = compile_resources(args.res, tmp) if args.res else []
            linked = link(os.path.join(tmp, "linked.apk"), args.manifest, flats, args.gen,
                          args.min_sdk, args.target_sdk, args.version_code, args.version_name)

        print("[2/4] zip + align")
        unsigned = os.path.join(tmp, "unsigned.apk")
        build_zip(linked, args.dex, unsigned, args.assets)
        with zipfile.ZipFile(unsigned) as z:
            for info in z.infolist():
                print("  %-28s %7d comp=%d extra=%d"
                      % (info.filename, info.file_size, info.compress_type, len(info.extra)))

        if args.unsigned:
            print("[3/4] packaged unsigned (skipped signing)")
            shutil.copyfile(unsigned, out)
            print("\nunsigned APK -> %s" % out)
            return

        print("[3/4] apksigner (v1 + v2 + v3)")
        sign(unsigned, out, args.min_sdk, args.keystore, args.ks_alias, args.ks_pass)

        print("[4/4] verify")
        verify(out, args.min_sdk)

    import hashlib
    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    print("\nAPK    : %s" % out)
    print("size   : %d bytes" % out.stat().st_size)
    print("sha256 : %s" % digest)


if __name__ == "__main__":
    main()
