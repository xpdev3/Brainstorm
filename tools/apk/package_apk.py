#!/usr/bin/env python3
"""Package and sign the TiltSecret APK the way the platform expects.

This replaces the hand-written AXML encoder and the hand-rolled zip step with the real
build tools:

    aapt2 link      -> binary AndroidManifest.xml + resources.arsc
    zip (aligned)   -> AndroidManifest.xml, resources.arsc, classes.dex
    apksigner       -> v1 + v2 + v3 signatures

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

Usage (needs aapt2 + apksigner on PATH or via env):

    python3 tools/apk/package_apk.py --dex build/apk/dex/classes.dex --out dist/tiltsecret-1.2.3.apk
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
FRAMEWORK = os.environ.get("AAPT2_FRAMEWORK", os.path.expanduser(
    "~/.local/share/apktool/framework/1.apk"))


def run(cmd):
    print("  $ " + " ".join(cmd))
    subprocess.run(cmd, check=True, stdout=sys.stdout, stderr=subprocess.STDOUT)


def link(tmp):
    """aapt2 link: text manifest -> binary manifest + resources.arsc."""
    if not os.path.isfile(FRAMEWORK):
        raise SystemExit(
            "no framework resource table at %s\n"
            "aapt2 needs one to resolve android: attributes. Point AAPT2_FRAMEWORK at an\n"
            "android.jar or at apktool's framework apk." % FRAMEWORK)
    out = os.path.join(tmp, "linked.apk")
    run([AAPT2, "link", "-o", out, "-I", FRAMEWORK, "--manifest", str(MANIFEST)])
    return out


def build_zip(linked, dex_path, out_path):
    """Re-zip manifest + arsc + dex, aligning stored entries the way zipalign does."""
    src = zipfile.ZipFile(linked)
    manifest = src.read("AndroidManifest.xml")
    arsc = src.read("resources.arsc")
    dex = Path(dex_path).read_bytes()

    # AndroidManifest.xml and resources.arsc are stored (zipalign -p keeps them page-aligned);
    # classes.dex is deflated, as aapt/AGP emit it.
    entries = [("AndroidManifest.xml", manifest, zipfile.ZIP_DEFLATED),
               ("resources.arsc", arsc, zipfile.ZIP_STORED),
               ("classes.dex", dex, zipfile.ZIP_DEFLATED)]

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
    tmp = path + ".aligned"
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


def sign(unsigned, out_path, min_sdk):
    run([JAVA, "-jar", APKSIGNER, "sign",
         "--ks", str(KEYSTORE), "--ks-pass", "pass:" + KEYSTORE_PASS,
         "--ks-key-alias", KEY_ALIAS, "--key-pass", "pass:" + KEYSTORE_PASS,
         "--min-sdk-version", str(min_sdk),
         "--v1-signing-enabled", "true", "--v2-signing-enabled", "true",
         "--v3-signing-enabled", "true",
         "--out", str(out_path), unsigned])


def verify(apk, min_sdk):
    run([JAVA, "-jar", APKSIGNER, "verify", "--verbose", "--print-certs",
         "--min-sdk-version", str(min_sdk), str(apk)])
    run([AAPT2, "dump", "badging", str(apk)])


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dex", required=True, help="classes.dex to package")
    parser.add_argument("--out", required=True, help="output APK")
    parser.add_argument("--min-sdk", type=int, default=21)
    parser.add_argument("--unsigned", action="store_true",
                        help="stop after packaging; do not sign")
    args = parser.parse_args()

    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory() as tmp:
        print("[1/4] aapt2 link  (manifest -> binary XML + resources.arsc)")
        linked = link(tmp)

        print("[2/4] zip + align")
        unsigned = os.path.join(tmp, "unsigned.apk")
        build_zip(linked, args.dex, unsigned)
        with zipfile.ZipFile(unsigned) as z:
            for info in z.infolist():
                z.getinfo(info.filename)
                print("  %-24s %7d comp=%d extra=%d"
                      % (info.filename, info.file_size, info.compress_type, len(info.extra)))

        if args.unsigned:
            print("[3/4] packaged unsigned (skipped signing)")
            shutil.copyfile(unsigned, out)
            print("\nunsigned APK -> %s" % out)
            return

        print("[3/4] apksigner (v1 + v2 + v3)")
        sign(unsigned, out, args.min_sdk)

        print("[4/4] verify")
        verify(out, args.min_sdk)

    import hashlib
    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    print("\nAPK    : %s" % out)
    print("size   : %d bytes" % out.stat().st_size)
    print("sha256 : %s" % digest)


if __name__ == "__main__":
    main()
