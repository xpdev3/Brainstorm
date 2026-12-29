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


# Human-readable notes for the audit output: owner.->member, and the API level it first appeared.
API_NOTES = {
    'Landroid/app/Activity;-><init>()V': 'API 1',
    'Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V': 'API 1',
    'Landroid/app/Activity;->setTitle(Ljava/lang/CharSequence;)V': 'API 1',
    'Landroid/app/Activity;->runOnUiThread(Ljava/lang/Runnable;)V': 'API 1',
    'Landroid/app/Activity;->setContentView(Landroid/view/View;)V': 'API 1',
    'Landroid/app/Activity;->getResources()Landroid/content/res/Resources;': 'API 1',
    'Landroid/app/Activity;->getExternalFilesDir(Ljava/lang/String;)Ljava/io/File;': 'API 8',
    'Landroid/app/Activity;->getFilesDir()Ljava/io/File;': 'API 1',
    'Landroid/app/WallpaperManager;->getInstance(Landroid/content/Context;)Landroid/app/WallpaperManager;': 'API 5',
    'Landroid/app/WallpaperManager;->setBitmap(Landroid/graphics/Bitmap;)V': 'API 5 (deprecated in 24, still implemented)',
    'Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;': 'API 1',
    'Landroid/graphics/Bitmap;->createBitmap([IIILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;': 'API 1',
    'Landroid/graphics/Bitmap$Config;->ARGB_8888:Landroid/graphics/Bitmap$Config;': 'API 1',
    'Landroid/util/DisplayMetrics;->density:F': 'API 1',
    'Landroid/util/DisplayMetrics;->widthPixels:I': 'API 1',
    'Landroid/util/DisplayMetrics;->heightPixels:I': 'API 1',
    'Landroid/view/View;->setPadding(IIII)V': 'API 1',
    'Landroid/view/View;->setBackgroundColor(I)V': 'API 1',
    'Landroid/view/View;->setEnabled(Z)V': 'API 1',
    'Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V': 'API 1',
    'Landroid/view/View;-><init>(Landroid/content/Context;)V': 'API 1',
    'Landroid/view/ViewGroup;->addView(Landroid/view/View;)V': 'API 1',
    'Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V': 'API 1',
    'Landroid/view/ViewGroup$LayoutParams;->MATCH_PARENT:I': 'API 8',
    'Landroid/view/ViewGroup$LayoutParams;->WRAP_CONTENT:I': 'API 8',
    'Landroid/view/ViewGroup$LayoutParams;-><init>(II)V': 'API 1',
    'Landroid/widget/TextView;-><init>(Landroid/content/Context;)V': 'API 1',
    'Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V': 'API 1',
    'Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;': 'API 1',
    'Landroid/widget/TextView;->setTextColor(I)V': 'API 1',
    'Landroid/widget/TextView;->setTextSize(F)V': 'API 1',
    'Landroid/widget/TextView;->setHint(Ljava/lang/CharSequence;)V': 'API 1',
    'Landroid/widget/TextView;->setSingleLine(Z)V': 'API 1',
    'Landroid/widget/EditText;-><init>(Landroid/content/Context;)V': 'API 1',
    'Landroid/widget/EditText;->getText()Ljava/lang/CharSequence;': 'API 1 (resolves to TextView.getText)',
    'Landroid/widget/Button;-><init>(Landroid/content/Context;)V': 'API 1',
    'Landroid/widget/ImageView;-><init>(Landroid/content/Context;)V': 'API 1',
    'Landroid/widget/ImageView;->setImageBitmap(Landroid/graphics/Bitmap;)V': 'API 1',
    'Landroid/widget/ImageView;->setAdjustViewBounds(Z)V': 'API 1',
    'Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V': 'API 1',
    'Landroid/widget/ImageView$ScaleType;->FIT_CENTER:Landroid/widget/ImageView$ScaleType;': 'API 1',
    'Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V': 'API 1',
    'Landroid/widget/LinearLayout;->setOrientation(I)V': 'API 1',
    'Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V': 'API 1',
    'Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V': 'API 1',
    'Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;': 'API 1',
    'Landroid/widget/Toast;->show()V': 'API 1',
    'Landroid/widget/Toast;->LENGTH_SHORT:I': 'API 1',
    'Landroid/widget/Toast;->LENGTH_LONG:I': 'API 1',
}


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('dex')
    parser.add_argument('--classes', action='store_true', help='print defined classes')
    parser.add_argument('--framework', action='store_true', help='print android/… members')
    parser.add_argument('--annotate', action='store_true', help='add the API note for each member')
    args = parser.parse_args()

    dex = Dex(args.dex)
    if args.classes:
        print('\n'.join(sorted(dex.classes())))
    if args.framework:
        for line in dex.framework_members():
            if args.annotate:
                print('%-100s %s' % (line, API_NOTES.get(line, 'NOT IN framework-api.txt')))
            else:
                print(line)
    if not (args.classes or args.framework):
        print('classes: %d, methods: %d, fields: %d'
              % (dex.class_defs_size, dex.method_ids_size, dex.field_ids_size))
        sys.exit(0)


if __name__ == '__main__':
    main()
