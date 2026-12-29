package android.content;

import android.net.Uri;

import java.io.OutputStream;

/** Compile-time stub for the app's own content-provider entry points. */
public abstract class ContentResolver {

    public final Uri insert(Uri url, ContentValues values) {
        return null;
    }

    public final OutputStream openOutputStream(Uri uri) {
        return null;
    }
}
