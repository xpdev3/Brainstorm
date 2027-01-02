#!/usr/bin/env python3
"""Lists what a ``classes.dex`` actually references, so the APK can be audited without the SDK.

Two jobs, both used by ``build_apk.py`` step 8:

* ``--classes`` prints every class defined in the dex (should be ``brainstorm.*`` only);
* ``--framework`` prints every ``android/…`` member the code calls or reads, one descriptor per
  line, in the same format as ``framework-api.txt``.

The point is that a stub can declare a method the real framework does not have — the code compiles,
and then the phone throws ``NoSuchMethodError`` the moment the button is pressed. TiltSecret 1.2.0
shipped with exactly that bug (``WallpaperManager.setWallpaper(Bitmap)`` does not exist; the
framework has ``setBitmap(Bitmap)``), so every framework member is now checked against a list.

    python3 tools/apk/dexref.py build/apk/dex/classes.dex --framework
"""

import argparse
from pathlib import Path
import struct
import sys

MEMBER = 8   # method_id_item / field_id_item size


class Dex:
    def __init__(self, path):
        with open(path, 'rb') as handle:
            self.data = handle.read()
        if self.data[:4] != b'dex\n':
            raise SystemExit('%s is not a dex file' % path)
        self.string_ids_size, self.string_ids_off = self._u4(0x38), self._u4(0x3C)
        self.type_ids_size, self.type_ids_off = self._u4(0x40), self._u4(0x44)
        self.proto_ids_size, self.proto_ids_off = self._u4(0x48), self._u4(0x4C)
        self.field_ids_size, self.field_ids_off = self._u4(0x50), self._u4(0x54)
        self.method_ids_size, self.method_ids_off = self._u4(0x58), self._u4(0x5C)
        self.class_defs_size, self.class_defs_off = self._u4(0x60), self._u4(0x64)

    def _u4(self, offset):
        return struct.unpack_from('<I', self.data, offset)[0]

    def _u2(self, offset):
        return struct.unpack_from('<H', self.data, offset)[0]

    def string(self, index):
        offset = self._u4(self.string_ids_off + 4 * index)
        shift = value = 0
        while True:
            byte = self.data[offset]
            offset += 1
            value |= (byte & 0x7F) << shift
            shift += 7
            if not byte & 0x80:
                break
        return self.data[offset:offset + value].decode('utf-8', 'replace')

    def type(self, index):
        return self.string(self._u4(self.type_ids_off + 4 * index))

    def proto(self, index):
        offset = self.proto_ids_off + 12 * index
        returns = self.type(self._u4(offset + 4))
        params_off = self._u4(offset + 8)
        params = []
        if params_off:
            count = self._u4(params_off)
            params = [self.type(self._u2(params_off + 4 + 2 * i)) for i in range(count)]
        return '(%s)%s' % (''.join(params), returns)

    def methods(self):
        for index in range(self.method_ids_size):
            offset = self.method_ids_off + MEMBER * index
            yield (self.type(self._u2(offset)),
                   self.string(self._u4(offset + 4)),
                   self.proto(self._u2(offset + 2)))

    def fields(self):
        for index in range(self.field_ids_size):
            offset = self.field_ids_off + MEMBER * index
            yield (self.type(self._u2(offset)),
                   self.string(self._u4(offset + 4)),
                   self.type(self._u2(offset + 2)))

    def classes(self):
        for index in range(self.class_defs_size):
            yield self.type(self._u4(self.class_defs_off + 32 * index))

    def type_index(self, descriptor):
        """Index of a type descriptor in the dex's type table, or None."""
        if not hasattr(self, "_type_index_by_name"):
            self._type_index_by_name = {self.type(i): i for i in range(self.type_ids_size)}
        return self._type_index_by_name.get(descriptor)

    def class_def(self, descriptor):
        """File offset of a class_def_item for a class this dex defines, or None."""
        index = self.type_index(descriptor)
        if index is None:
            return None
        for i in range(self.class_defs_size):
            offset = self.class_defs_off + 32 * i
            if self._u4(offset) == index:
                return offset
        return None

    def superclass(self, descriptor):
        """Descriptor of a class's superclass, or None at java/lang/Object.

        The manifest check needs this: a component that exists but does not extend
        BroadcastReceiver or Activity would inflate and then fail, which is the same user-visible
        crash as a missing class.
        """
        offset = self.class_def(descriptor)
        if offset is None:
            return None
        index = self._u4(offset + 8)          # class_def_item.superclass_idx
        if index == 0xFFFFFFFF:               # NO_INDEX: java/lang/Object
            return None
        return self.type(index)

    def framework_members(self):
        """Every android/… method and field, as 'Class;->name(desc)' lines."""
        lines = set()
        for owner, name, proto in self.methods():
            if owner.startswith('Landroid/'):
                lines.add('%s->%s%s' % (owner, name, proto))
        for owner, name, kind in self.fields():
            if owner.startswith('Landroid/'):
                lines.add('%s->%s:%s' % (owner, name, kind))
        return sorted(lines)


API_FILE = Path(__file__).with_name('framework-api.txt')


def load_notes(path=API_FILE):
    """Descriptor -> note, read from framework-api.txt.

    The notes used to live in a dict here as well; the two copies drifted apart within one
    release, so the allowlist file is now the only place a note is written. Lines are
    "<descriptor><padding><note>"; the descriptor never contains spaces.
    """
    notes = {}
    for raw in path.read_text().splitlines():
        line = raw.strip()
        if not line or line.startswith('#'):
            continue
        parts = line.split(None, 1)
        notes[parts[0]] = parts[1].strip() if len(parts) > 1 else ''
    return notes


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('dex')
    parser.add_argument('--classes', action='store_true', help='print defined classes')
    parser.add_argument('--framework', action='store_true', help='print android/… members')
    parser.add_argument('--annotate', action='store_true', help='add the API note for each member')
    parser.add_argument('--super', metavar='CLASS',
                        help='print the superclass chain of a class descriptor, e.g. Lbrainstorm/prism/Renderer;')
    args = parser.parse_args()

    dex = Dex(args.dex)
    notes = load_notes() if args.annotate else {}
    if args.classes:
        print('\n'.join(sorted(dex.classes())))
    if args.super:
        current = args.super
        while current:
            print(current)
            current = dex.superclass(current)
    if args.framework:
        for line in dex.framework_members():
            if args.annotate:
                print('%-100s %s' % (line, notes.get(line, 'NOT IN framework-api.txt')))
            else:
                print(line)
    if not (args.classes or args.framework):
        print('classes: %d, methods: %d, fields: %d'
              % (dex.class_defs_size, dex.method_ids_size, dex.field_ids_size))
        sys.exit(0)


if __name__ == '__main__':
    main()
