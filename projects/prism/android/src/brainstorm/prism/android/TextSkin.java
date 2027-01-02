package brainstorm.prism.android;

import brainstorm.prism.Palette;
import brainstorm.prism.R;

/**
 * The colours and the surface a text card wears.
 *
 * <p>The renderer's palettes are {@code 0xRRGGBB} — no alpha — because that is what a pixel array
 * wants. A {@code TextView} wants an ARGB int, and a background wants a drawable, so this is the one
 * place that translates: one opaque byte on the front, one of five shapes behind.</p>
 */
final class TextSkin {

    private TextSkin() {
    }

    static int background(String preset) {
        String name = preset == null ? "" : preset;
        if ("obsidian".equals(name)) {
            return R.drawable.card_obsidian;
        }
        if ("aurora".equals(name)) {
            return R.drawable.card_aurora;
        }
        if ("porcelain".equals(name)) {
            return R.drawable.card_porcelain;
        }
        if ("sakura".equals(name)) {
            return R.drawable.card_sakura;
        }
        return R.drawable.card_midnight;
    }

    static int ink(Palette palette) {
        return 0xFF000000 | palette.ink;
    }

    static int dim(Palette palette) {
        return 0xFF000000 | palette.dim;
    }

    static int accent(Palette palette) {
        return 0xFF000000 | palette.accent;
    }
}
