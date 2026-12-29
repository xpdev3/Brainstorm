package android.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Resources;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import java.io.File;

/** Compile-time stub. */
public class Activity extends Context {

    protected void onCreate(Bundle savedInstanceState) {
    }

    protected void onSaveInstanceState(Bundle outState) {
    }

    protected void onRestoreInstanceState(Bundle savedInstanceState) {
    }

    protected void onResume() {
    }

    protected void onPause() {
    }

    public void setContentView(View view) {
    }

    public void setContentView(View view, ViewGroup.LayoutParams params) {
    }

    public final void runOnUiThread(Runnable action) {
    }

    public void setTitle(CharSequence title) {
    }

    public void finish() {
    }

    public Context getApplicationContext() {
        return null;
    }

    public Resources getResources() {
        return null;
    }

    public Object getSystemService(String name) {
        return null;
    }

    public File getFilesDir() {
        return null;
    }

    public File getExternalFilesDir(String type) {
        return null;
    }

    public String getPackageName() {
        return null;
    }

    public ContentResolver getContentResolver() {
        return null;
    }
}
