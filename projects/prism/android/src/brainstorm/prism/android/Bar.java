package brainstorm.prism.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * A hairline progress bar: the track, then the fill, both with rounded ends.
 *
 * <p>Drawn rather than styled from a drawable because a {@code ProgressBar} brings a theme, an
 * animation and a height of its own, and this one has to be six density-independent pixels tall and
 * the exact accent of the card.</p>
 */
final class Bar extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float fraction;
    private int track = 0xFF232838;
    private int fill = 0xFF6C8CFF;

    Bar(Context context) {
        super(context);
    }

    void set(float fraction, int trackColour, int fillColour) {
        this.fraction = Math.max(0f, Math.min(1f, fraction));
        this.track = trackColour;
        this.fill = fillColour;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float height = getHeight();
        float radius = height / 2f;
        paint.setStyle(Paint.Style.FILL);

        paint.setColor(track);
        canvas.drawRoundRect(0, 0, getWidth(), height, radius, radius, paint);

        if (fraction <= 0f) {
            return;
        }
        // a fill narrower than its own radius would render as a lens; give it a cap at least
        float width = Math.max(height, getWidth() * fraction);
        paint.setColor(fill);
        canvas.drawRoundRect(0, 0, width, height, radius, radius, paint);
    }
}
