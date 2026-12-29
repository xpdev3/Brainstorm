package android.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;

/** Compile-time stub. */
public class ImageView extends View {

    public ImageView(Context context) {
        super(context);
    }

    public void setImageBitmap(Bitmap bitmap) {
    }

    public void setAdjustViewBounds(boolean adjustViewBounds) {
    }

    public void setScaleType(ScaleType scaleType) {
    }

    public enum ScaleType {
        MATRIX, FIT_XY, FIT_START, FIT_CENTER, FIT_END, CENTER, CENTER_CROP, CENTER_INSIDE
    }
}
