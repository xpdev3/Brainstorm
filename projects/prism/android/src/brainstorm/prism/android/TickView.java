package brainstorm.prism.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * A tick box: an empty rounded square, or the accent with a check in it.
 *
 * <p>The check is a stroked path, not an image, so it is crisp at any density and there is no
 * drawable for the app to ship.</p>
 */
final class TickView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path check = new Path();
    private boolean on;

    TickView(Context context) {
        super(context);
    }

    void setOn(boolean on) {
        this.on = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float inset = density * 1.2f;
        float size = Math.min(getWidth(), getHeight()) - inset * 2f;
        float radius = size * 0.28f;
        float left = (getWidth() - size) / 2f;
        float top = (getHeight() - size) / 2f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(on ? 0xFF6C8CFF : 0x00000000);
        canvas.drawRoundRect(left, top, left + size, top + size, radius, radius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density * 1.6f);
        paint.setColor(on ? 0xFF6C8CFF : 0xFF3A4560);
        canvas.drawRoundRect(left, top, left + size, top + size, radius, radius, paint);

        if (!on) {
            return;
        }
        check.reset();
        check.moveTo(left + size * 0.26f, top + size * 0.52f);
        check.lineTo(left + size * 0.44f, top + size * 0.70f);
        check.lineTo(left + size * 0.75f, top + size * 0.32f);
        paint.setColor(0xFF07080B);
        paint.setStrokeWidth(density * 2.2f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(check, paint);
    }
}
