package android.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;

import java.io.IOException;

/** Compile-time stub. */
public class WallpaperManager {
    public static final int FLAG_SYSTEM = 1;
    public static final int FLAG_LOCK = 2;

    public static WallpaperManager getInstance(Context context) {
        return null;
    }

    /**
     * Sets the wallpaper from a bitmap. API 5, deprecated in API 24 but still implemented on every
     * release, so it is the one overload that works from minSdk 21 up to the current platform.
     *
     * <p>There is deliberately no {@code setWallpaper(Bitmap)} here: the framework only has
     * {@code setWallpaper(InputStream)} (deprecated) and {@code setBitmap(...)}. A stub that invents
     * the missing overload compiles happily and then dies on the device with
     * {@code NoSuchMethodError}.</p>
     */
    public int setBitmap(Bitmap fullImage, Rect visibleCropHint, boolean allowBackup,
                         int which) throws IOException {
        return 0;
    }

    public void setBitmap(Bitmap fullImage) throws IOException {
    }

    public boolean isWallpaperSupported() {
        return true;
    }
}
