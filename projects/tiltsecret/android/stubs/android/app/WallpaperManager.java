package android.app;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.IOException;

/** Compile-time stub. */
public class WallpaperManager {
    public static final int FLAG_SYSTEM = 1;
    public static final int FLAG_LOCK = 2;

    public static WallpaperManager getInstance(Context context) {
        return null;
    }

    /** Deprecated since API 24 but stable in signature and still implemented on every release. */
    public void setWallpaper(Bitmap fullImage) throws IOException {
    }

    public boolean isWallpaperSupported() {
        return true;
    }
}
