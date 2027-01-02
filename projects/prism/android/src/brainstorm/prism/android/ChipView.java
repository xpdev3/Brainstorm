package brainstorm.prism.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import brainstorm.prism.Palette;

/**
 * One palette, as a colour rather than a name.
 *
 * <p>The palette's colours are {@code 0xRRGGBB} — no alpha — which is what a renderer wants and
 * exactly what a {@code Paint} does not: a colour without an alpha byte is transparent, so a swatch
 * drawn straight from the palette is invisible. {@link #bind} puts the opaque byte back, and that
 * one {@code | 0xFF000000} is the difference between five palettes and none.</p>
 *
 * <p>The swatch is a filled circle in the palette's own surface, edged with its accent, with an
 * accent dot in the middle so a dark palette still reads as a colour and a light one still reads as
 * light. Selected, it gets a white ring and no dimming.</p>
 */
final class ChipView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int surface = 0xFF101A31;
    private int accent = 0xFF6C8CFF;
    private boolean selected;

    ChipView(Context context) {
        super(context);
    }

    void bind(Palette palette, boolean selected) {
        this.surface = 0xFF000000 | palette.backgroundTop;
        this.accent = 0xFF000000 | palette.accent;
        this.selected = selected;
        setAlpha(selected ? 1f : 0.72f);
        setContentDescription(palette.name);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy) - density * 1.5f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(surface);
        canvas.drawCircle(cx, cy, radius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density * (selected ? 2.5f : 1.2f));
        paint.setColor(selected ? 0xFFEEF3FF : accent);
        canvas.drawCircle(cx, cy, radius, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawCircle(cx, cy, radius * 0.34f, paint);
    }
}
