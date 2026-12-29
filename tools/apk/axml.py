#!/usr/bin/env python3
"""Write Android binary XML (AXML) manifests without aapt2.

An APK's ``AndroidManifest.xml`` is not text: it is a chunked binary format that ``aapt2 link``
normally emits. This module produces the same bytes from a plain XML file, for builds that have to
run without the Android SDK (an emulator-less CI box, a phone, a locked-down sandbox).

The encoder only needs to understand manifests, so it supports the subset that appears in one:
one element tree, attributes in the ``android`` namespace, string/int/boolean/reference values.

Format reference: ``frameworks/base/libs/androidfw/include/androidfw/ResourceTypes.h``.
"""

import struct
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"

RES_XML_TYPE = 0x0003
RES_STRING_POOL_TYPE = 0x0001
RES_XML_RESOURCE_MAP_TYPE = 0x0180
RES_XML_START_NAMESPACE_TYPE = 0x0100
RES_XML_END_NAMESPACE_TYPE = 0x0101
RES_XML_START_ELEMENT_TYPE = 0x0102
RES_XML_END_ELEMENT_TYPE = 0x0103

TYPE_REFERENCE = 0x01
TYPE_STRING = 0x03
TYPE_INT_DEC = 0x10
TYPE_INT_BOOLEAN = 0x12

NO_ENTRY = 0xFFFFFFFF

# Frozen framework attribute ids (frameworks/base/core/res/res/values/public-final.xml).
# Framework resource ids never change once published, which is what makes this table safe.
ATTR_IDS = {
    "theme": 0x01010000,
    "label": 0x01010001,
    "icon": 0x01010002,
    "name": 0x01010003,
    "permission": 0x01010006,
    "exported": 0x01010010,
    "hasCode": 0x0101000C,
    "launchMode": 0x0101001D,
    "screenOrientation": 0x0101001E,
    "configChanges": 0x0101001F,
    "minSdkVersion": 0x0101020C,
    "versionCode": 0x0101021B,
    "versionName": 0x0101021C,
    "targetSdkVersion": 0x01010270,
    "allowBackup": 0x01010280,
    "supportsRtl": 0x010103AF,
    "hardwareAccelerated": 0x010102D3,
}

INT_ATTRS = {
    "versionCode", "versionName", "minSdkVersion", "targetSdkVersion", "launchMode",
    "screenOrientation", "configChanges",
}
BOOL_ATTRS = {"exported", "hasCode", "allowBackup", "supportsRtl", "hardwareAccelerated"}


class AxmlError(Exception):
    pass


class StringPool:
    """Ordered, de-duplicated string pool with the UTF-8 flavour aapt uses."""

    def __init__(self):
        self._index = {}
        self.strings = []

    def index_of(self, value):
        return self._index[value]

    def ref(self, value):
        if value not in self._index:
            self._index[value] = len(self.strings)
            self.strings.append(value)
        return self._index[value]

    def encode(self):
        data = bytearray()
        offsets = []
        for s in self.strings:
            raw = s.encode("utf-8")
            offsets.append(len(data))
            if len(raw) > 0x7F:
                raise AxmlError("string too long for the one-byte length prefix: %r" % s)
            data.append(len(s))          # length in UTF-16 code units (ASCII here)
            data.append(len(raw))        # length in bytes
            data += raw
            data.append(0)
        while len(data) % 4:
            data.append(0)

        count = len(self.strings)
        header_size = 28
        strings_start = header_size + 4 * count
        size = strings_start + len(data)
        out = struct.pack("<HHIIIIII", RES_STRING_POOL_TYPE, header_size, size,
                          count, 0, 0x100, strings_start, 0)
        out += b"".join(struct.pack("<I", off) for off in offsets)
        out += bytes(data)
        return out


def _typed_value(sp, name, value, in_android_ns):
    """Returns (raw_value_ref, data_type, data)."""
    if not in_android_ns:
        if name == "package":
            return sp.ref(value), TYPE_STRING, sp.ref(value)
        raise AxmlError("attribute %r is outside the android namespace; only <manifest package> "
                        "is supported without resources.arsc" % name)
    if name in BOOL_ATTRS:
        lowered = value.strip().lower()
        if lowered not in ("true", "false"):
            raise AxmlError("%s must be true or false, got %r" % (name, value))
        return NO_ENTRY, TYPE_INT_BOOLEAN, (0xFFFFFFFF if lowered == "true" else 0)
    if name in INT_ATTRS:
        if value.strip().lower().startswith("0x"):
            return NO_ENTRY, TYPE_INT_DEC, int(value.strip(), 16)
        # versionName is an integer-typed attribute in the framework table but takes a string;
        # aapt keeps it as a string, so only convert when it really is a number.
        try:
            return NO_ENTRY, TYPE_INT_DEC, int(value.strip(), 10)
        except ValueError:
            pass
    if value.startswith("@"):
        raise AxmlError("resource references (%r) need resources.arsc; this encoder writes "
                        "apps without resources" % value)
    return sp.ref(value), TYPE_STRING, sp.ref(value)


def encode(manifest_path):
    """Encodes an AndroidManifest.xml file into AXML bytes."""
    with open(manifest_path, "r", encoding="utf-8") as handle:
        root = ET.fromstring(handle.read())
    if root.tag != "manifest":
        raise AxmlError("root element must be <manifest>, got <%s>" % root.tag)

    sp = StringPool()

    # The string pool has to be built before the resource map, because the map is indexed by
    # string id. Walk the tree once, collecting element names, attribute names and values.
    android_attrs = []
    for element in root.iter():
        sp.ref(element.tag)
        for key, value in element.attrib.items():
            if key.startswith("{%s}" % ANDROID_NS):
                name = key.split("}", 1)[1]
                if name not in ATTR_IDS:
                    raise AxmlError("no frozen resource id known for android:%s" % name)
                android_attrs.append(name)
                sp.ref(name)
                sp.ref(value)
            elif key == "package":
                sp.ref(key)
                sp.ref(value)
            else:
                raise AxmlError("attribute %r is neither android: nor the package name" % key)

    sp.ref("android")
    sp.ref(ANDROID_NS)

    # Resource map: one id per string, 0 where the string is not an attribute name.
    string_count = len(sp.strings)
    res_ids = [0] * string_count
    for name in android_attrs:
        res_ids[sp.index_of(name)] = ATTR_IDS[name]

    body = bytearray()
    body += sp.encode()
    body += struct.pack("<HHI", RES_XML_RESOURCE_MAP_TYPE, 8, 8 + 4 * string_count)
    for res_id in res_ids:
        body += struct.pack("<I", res_id)

    pool_size = len(sp.strings)
    body += _namespace(sp, RES_XML_START_NAMESPACE_TYPE)
    _walk(sp, root, body)
    if len(sp.strings) != pool_size:
        raise AxmlError("string pool grew while writing elements; the tree walk must collect "
                        "every string before the pool is encoded")
    body += _namespace(sp, RES_XML_END_NAMESPACE_TYPE)

    return struct.pack("<HHI", RES_XML_TYPE, 8, 8 + len(body)) + bytes(body)


def _walk(sp, element, out):
    """Emits start element, children, end element."""
    out += _element(sp, element, is_start=True)
    for child in element:
        _walk(sp, child, out)
    out += _element(sp, element, is_start=False)


def _namespace(sp, chunk_type):
    return struct.pack("<HHIIIII", chunk_type, 16, 24, 1, NO_ENTRY,
                       sp.ref("android"), sp.ref(ANDROID_NS))


def _element(sp, element, is_start):
    if not is_start:
        return struct.pack("<HHIIIII", RES_XML_END_ELEMENT_TYPE, 16, 24, 1, NO_ENTRY,
                           NO_ENTRY, sp.ref(element.tag))

    attrs = []
    for key, value in element.attrib.items():
        if key.startswith("{%s}" % ANDROID_NS):
            name = key.split("}", 1)[1]
            if name not in ATTR_IDS:
                raise AxmlError("no frozen resource id known for android:%s" % name)
            raw, data_type, data = _typed_value(sp, name, value, True)
            attrs.append((ATTR_IDS[name], sp.ref(ANDROID_NS), sp.ref(name), raw, data_type, data))
        elif key == "package":
            raw, data_type, data = _typed_value(sp, key, value, False)
            attrs.append((0, NO_ENTRY, sp.ref(key), raw, data_type, data))
        else:
            raise AxmlError("attribute %r is neither android: nor the package name" % key)
    attrs.sort(key=lambda a: a[0])       # aapt stores attributes in ascending resource id order

    # idIndex points at the android:id attribute; aapt writes 0 when there is none.
    id_index = 0
    for position, attr in enumerate(attrs):
        if attr[1] == sp.ref(ANDROID_NS) and sp.strings[attr[2]] == "id":
            id_index = position
            break
    ext = struct.pack("<IIHHHHHH", NO_ENTRY, sp.ref(element.tag), 20, 20, len(attrs), id_index, 0, 0)
    payload = bytearray()
    for res_id, ns_ref, name_ref, raw, data_type, data in attrs:
        payload += struct.pack("<IIIHBBI", ns_ref, name_ref, raw, 8, 0, data_type, data)
    header_size = 16
    size = header_size + len(ext) + len(payload)
    return struct.pack("<HHIII", RES_XML_START_ELEMENT_TYPE, header_size, size, 1, NO_ENTRY) \
        + ext + bytes(payload)


def describe(axml_bytes):
    """Minimal decoder, used by the build script to prove the bytes parse back."""
    chunk_type, header_size, total = struct.unpack_from("<HHI", axml_bytes, 0)
    if chunk_type != RES_XML_TYPE:
        raise AxmlError("not an AXML document")
    if total != len(axml_bytes):
        raise AxmlError("declared size %d != actual size %d" % (total, len(axml_bytes)))

    pos = 8
    strings = []
    elements = []
    while pos < len(axml_bytes):
        ctype, csize_hdr, csize = struct.unpack_from("<HHI", axml_bytes, pos)
        if ctype == RES_STRING_POOL_TYPE:
            count, _styles, _flags, strings_start, _styles_start = \
                struct.unpack_from("<IIIII", axml_bytes, pos + 8)
            offsets = struct.unpack_from("<%dI" % count, axml_bytes, pos + csize_hdr)
            for off in offsets:
                start = pos + strings_start + off
                blen = axml_bytes[start + 1]
                strings.append(axml_bytes[start + 2:start + 2 + blen].decode("utf-8"))
        elif ctype == RES_XML_START_ELEMENT_TYPE:
            _ns, name_ref = struct.unpack_from("<II", axml_bytes, pos + 16)
            attr_count = struct.unpack_from("<H", axml_bytes, pos + 28)[0]
            attrs = []
            base = pos + 16 + 20
            for i in range(attr_count):
                _ans, aname, _raw, _sz, _res0, dtype, data = struct.unpack_from(
                    "<IIIHBBI", axml_bytes, base + i * 20)
                value = strings[data] if dtype == TYPE_STRING else ("0x%08x" % data)
                attrs.append((strings[aname], value))
            elements.append((strings[name_ref], attrs))
        pos += csize
    return elements
