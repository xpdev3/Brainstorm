package android.content;

import android.content.res.Resources;

import java.io.File;

/** Compile-time stub. */
public abstract class Context {
    public abstract Context getApplicationContext();

    public abstract Resources getResources();

    public abstract Object getSystemService(String name);

    public abstract File getFilesDir();

    public abstract File getExternalFilesDir(String type);

    public abstract String getPackageName();

    public abstract ContentResolver getContentResolver();
}
