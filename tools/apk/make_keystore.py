#!/usr/bin/env python3
"""Creates an app's signing keystore without keytool.

The toolchain this repository builds with is a *JRE* — enough to run ECJ, D8, aapt2 and apksigner,
but ``keytool`` lives in the JDK. A signing identity is six lines of ``cryptography``, so that is
what this is: an RSA-2048 key, a self-signed certificate for it, wrapped in a PKCS#12 file with the
key and the store behind the same password.

The keystores are committed on purpose (they are demo keys for an app that is not on any store), so
every build of a given app carries the same identity and a phone will accept an update over the
previous install. apksigner picks PKCS#12 from the file extension, hence ``.p12``.

    python3 tools/apk/make_keystore.py                       # -> tools/apk/prism.p12
    python3 tools/apk/make_keystore.py --path x.p12 --alias x --password x --dn "CN=X" --force
"""

import argparse
import datetime
import sys
from pathlib import Path

try:
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import rsa
    from cryptography.hazmat.primitives.serialization import pkcs12
    from cryptography.x509.oid import NameOID
except ImportError:
    raise SystemExit("needs the cryptography package:\n"
                     "  python3 -m pip install --target build/tools/pylib cryptography\n"
                     "  PYTHONPATH=build/tools/pylib python3 tools/apk/make_keystore.py")

ROOT = Path(__file__).resolve().parents[2]


def build(alias, dn, password, days):
    """(pkcs12 bytes) for a fresh self-signed RSA-2048 identity."""
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    known = {"CN": NameOID.COMMON_NAME, "OU": NameOID.ORGANIZATIONAL_UNIT_NAME,
             "O": NameOID.ORGANIZATION_NAME, "L": NameOID.LOCALITY_NAME,
             "ST": NameOID.STATE_OR_PROVINCE_NAME, "C": NameOID.COUNTRY_NAME}
    name = x509.Name([x509.NameAttribute(known[key.strip()], value.strip())
                      for key, value in (part.split("=", 1) for part in dn.split(","))])
    now = datetime.datetime.now(datetime.timezone.utc)
    certificate = (
        x509.CertificateBuilder()
        .subject_name(name)
        .issuer_name(name)
        .public_key(key.public_key())
        .serial_number(x509.random_serial_number())
        .not_valid_before(now - datetime.timedelta(days=1))
        .not_valid_after(now + datetime.timedelta(days=days))
        .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
        .add_extension(x509.KeyUsage(digital_signature=True, content_commitment=False,
                                     key_encipherment=False, data_encipherment=False,
                                     key_agreement=False, key_cert_sign=False, crl_sign=False,
                                     encipher_only=False, decipher_only=False), critical=True)
        .sign(key, hashes.SHA256())
    )
    return pkcs12.serialize_key_and_certificates(
        name=alias.encode("utf-8"),
        key=key, cert=certificate, cas=None,
        encryption_algorithm=serialization.BestAvailableEncryption(password.encode("utf-8")))


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--path", default=str(ROOT / "tools" / "apk" / "prism.p12"))
    parser.add_argument("--alias", default="prism", help="key entry name (apksigner --ks-key-alias)")
    parser.add_argument("--password", default="prism")
    parser.add_argument("--dn", default="CN=Prism, OU=Brainstorm, O=Brainstorm Labs, L=Delhi, C=IN")
    parser.add_argument("--days", type=int, default=10000)
    parser.add_argument("--force", action="store_true", help="overwrite an existing keystore")
    args = parser.parse_args()

    path = Path(args.path)
    if path.exists() and not args.force:
        raise SystemExit("%s exists (use --force to replace it; an existing key must never be\n"
                         "thrown away casually — every installed copy of the app is signed by it)"
                         % path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(build(args.alias, args.dn, args.password, args.days))
    print("keystore : %s (%d bytes)" % (path, path.stat().st_size))
    print("alias    : %s" % args.alias)
    print("password : %s" % args.password)
    print("subject  : %s" % args.dn)


if __name__ == "__main__":
    main()
