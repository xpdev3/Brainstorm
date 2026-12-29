package brainstorm.tiltsecret;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;

import brainstorm.tilt.GlassSize;
import brainstorm.tilt.Renderer;
import brainstorm.tilt.Theme;

/**
 * TiltSecret for Android: type a secret, get an anamorphic wallpaper, set it on the lock screen.
 *
 * <p>The heavy maths is the same {@link Renderer} the command-line tool uses — this class is only
 * the phone-shaped front-end: it renders on a background thread, shows a preview, and hands the
 * bitmap to {@link WallpaperManager}.</p>
 *
 * <p>The glass size comes from {@link GlassSize}, which believes the display metrics only when they
 * describe a plausible phone. Getting it wrong changes the projection and therefore the angle the
 * message resolves at, so it is measured rather than assumed — see {@code RenderSmokeTest} for the
 * cases that are rejected.</p>
 */
public final class MainActivity extends Activity {

    private static final String STATE_MESSAGE = "tiltsecret.message";
    private static final String STATE_THEME = "tiltsecret.theme";

    private static final int BACKGROUND = 0xFF0B0E13;
    private static final int TEXT_PRIMARY = 0xFFE8EDF4;
    private static final int TEXT_SECONDARY = 0xFF8A94A6;
    private static final int ACCENT = 0xFF3D7BFF;

    private EditText messageField;
    private Button themeButton;
    private Button renderButton;
    private Button wallpaperButton;
    private Button saveButton;
    private ImageView preview;
    private TextView status;
    private TextView details;

    private final String[] themes = Theme.names();
    private int themeIndex;
    private float density = 1f;

    /** Physical glass size used for the projection. */
    private GlassSize glass = GlassSize.fallback();

    private Bitmap lastBitmap;
    /** The renderer behind {@link #lastBitmap}, reused so "Save .bmp" cannot drift from the preview. */
    private Renderer lastRenderer;
    /** Theme name that produced {@link #lastBitmap}. */
    private String lastTheme = "";

    private volatile boolean rendering;
    private volatile boolean saving;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("TiltSecret");

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        density = metrics.density > 0f ? metrics.density : 1f;
        glass = GlassSize.fromMetrics(metrics.widthPixels, metrics.heightPixels,
                metrics.xdpi, metrics.ydpi);

        buildUi(metrics);
        restoreState(savedInstanceState);
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        // Without this, rotating the phone (or any other configuration change) silently threw the
        // typed message and the chosen theme away and went back to "STAY CURIOUS" / slate.
        outState.putString(STATE_MESSAGE, messageField.getText().toString());
        outState.putInt(STATE_THEME, themeIndex);
    }

    private void restoreState(Bundle saved) {
        String message = saved == null ? null : saved.getString(STATE_MESSAGE, null);
        messageField.setText(message == null ? "STAY CURIOUS" : message);

        int savedTheme = saved == null ? 0 : saved.getInt(STATE_THEME, 0);
        themeIndex = Math.max(0, Math.min(themes.length - 1, savedTheme));
        themeButton.setText("Theme: " + themes[themeIndex]);
    }

    // ------------------------------------------------------------------ UI

    private void buildUi(DisplayMetrics metrics) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        root.setPadding(dp(20), dp(16), dp(20), dp(16));

        TextView title = new TextView(this);
        title.setText("TiltSecret");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(26f);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Anamorphic lock screen. Hold the phone flat and you see stripes; "
                + "look along the glass from the charging port and the message stands up.");
        subtitle.setTextColor(TEXT_SECONDARY);
        subtitle.setTextSize(13f);
        subtitle.setPadding(0, dp(6), 0, dp(14));
        root.addView(subtitle);

        messageField = new EditText(this);
        messageField.setHint("secret message");
        // The app draws its own dark panel, so the framework's default hint grey is invisible here.
        messageField.setHintTextColor(TEXT_SECONDARY);
        messageField.setTextColor(TEXT_PRIMARY);
        messageField.setTextSize(16f);
        messageField.setSingleLine(true);
        root.addView(messageField, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(0, dp(10), 0, dp(10));

        themeButton = new Button(this);
        themeButton.setTextSize(12f);
        themeButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cycleTheme();
            }
        });
        controls.addView(themeButton, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        renderButton = new Button(this);
        renderButton.setText("Render");
        renderButton.setTextSize(12f);
        renderButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                render();
            }
        });
        controls.addView(renderButton, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(controls);

        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackgroundColor(0xFF06080B);
        preview.setContentDescription("Preview of the striped wallpaper");
        root.addView(preview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        details = new TextView(this);
        details.setText(metrics.widthPixels + " x " + metrics.heightPixels + " px  |  "
                + glass.describe() + "  |  eye 120/35 mm");
        details.setTextColor(TEXT_SECONDARY);
        details.setTextSize(11f);
        details.setPadding(0, dp(10), 0, dp(4));
        root.addView(details);

        status = new TextView(this);
        status.setText("Ready.");
        status.setTextColor(ACCENT);
        status.setTextSize(11f);
        root.addView(status);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(6), 0, 0);

        wallpaperButton = new Button(this);
        wallpaperButton.setText("Set wallpaper");
        wallpaperButton.setTextSize(12f);
        wallpaperButton.setEnabled(false);
        wallpaperButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                applyWallpaper();
            }
        });
        actions.addView(wallpaperButton, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        saveButton = new Button(this);
        saveButton.setText("Save .bmp");
        saveButton.setTextSize(12f);
        saveButton.setEnabled(false);
        saveButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveBmp();
            }
        });
        actions.addView(saveButton, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(actions);

        setContentView(root);
    }

    private void cycleTheme() {
        themeIndex = (themeIndex + 1) % themes.length;
        themeButton.setText("Theme: " + themes[themeIndex]);
        render();
    }

    // ------------------------------------------------------------- rendering

    private void render() {
        if (rendering) {
            return;
        }
        final String message = messageField.getText().toString().trim();
        if (message.length() == 0) {
            Toast.makeText(this, "Type a message first", Toast.LENGTH_SHORT).show();
            return;
        }
        final String theme = themes[themeIndex];
        final DisplayMetrics metrics = getResources().getDisplayMetrics();
        final int wPx = metrics.widthPixels;
        final int hPx = metrics.heightPixels;
        final double widthMm = glass.widthMm;
        final double heightMm = glass.heightMm;

        rendering = true;
        setBusy(true);
        status.setText("Rendering " + wPx + " x " + hPx + "...");

        new Thread(new Runnable() {
            public void run() {
                Bitmap bitmap = null;
                Renderer renderer = null;
                String error = null;
                long started = System.currentTimeMillis();
                try {
                    renderer = Renderer.create(message, wPx, hPx, widthMm, heightMm, theme);
                    int[] pixels = renderer.renderArgb();
                    bitmap = Bitmap.createBitmap(pixels, wPx, hPx, Bitmap.Config.ARGB_8888);
                } catch (Throwable t) {
                    error = describe(t);
                }
                final Bitmap result = bitmap;
                final Renderer produced = renderer;
                final String failure = error;
                final long took = System.currentTimeMillis() - started;
                runOnUiThread(new Runnable() {
                    public void run() {
                        rendering = false;
                        setBusy(false);
                        if (failure != null) {
                            status.setText("Render failed — " + failure);
                            return;
                        }
                        lastBitmap = result;
                        lastRenderer = produced;
                        lastTheme = theme;
                        preview.setImageBitmap(result);
                        wallpaperButton.setEnabled(true);
                        saveButton.setEnabled(true);
                        status.setText("Ready in " + took + " ms  |  theme " + theme
                                + "  |  hold flat: stripes, tilt: text");
                    }
                });
            }
        }).start();
    }

    /**
     * Both controls that can start a render are switched off while one is running. Before, the theme
     * button stayed live: tapping it mid-render relabelled itself and changed {@link #themeIndex}
     * while the pixels on screen still belonged to the previous theme.
     */
    private void setBusy(boolean busy) {
        themeButton.setEnabled(!busy);
        renderButton.setEnabled(!busy);
    }

    private static String describe(Throwable t) {
        if (t instanceof OutOfMemoryError) {
            return "out of memory — close some apps and try again";
        }
        String message = t.getMessage();
        String name = t.getClass().getSimpleName();
        return message == null || message.length() == 0 ? name : name + ": " + message;
    }

    // --------------------------------------------------------------- actions

    private void applyWallpaper() {
        if (lastBitmap == null) {
            return;
        }
        WallpaperManager manager = WallpaperManager.getInstance(this);
        String where;
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                // The plain setBitmap(Bitmap) writes the HOME wallpaper. The whole point of this app
                // is a lock-screen secret, so ask for the lock wallpaper explicitly and only fall
                // back to the home screen on devices that do not have one.
                manager.setBitmap(lastBitmap, null, true, WallpaperManager.FLAG_LOCK);
                where = "Lock-screen wallpaper set";
            } else {
                manager.setBitmap(lastBitmap);
                where = "Wallpaper set (this Android version has one wallpaper for both screens)";
            }
        } catch (Throwable lockFailed) {
            try {
                manager.setBitmap(lastBitmap);
                where = "Set on the home screen — this device has no separate lock wallpaper ("
                        + describe(lockFailed) + ")";
            } catch (Throwable homeFailed) {
                Toast.makeText(this, "Wallpaper failed: " + describe(homeFailed),
                        Toast.LENGTH_LONG).show();
                status.setText("Wallpaper failed — export a .bmp and set it from the gallery");
                return;
            }
        }
        Toast.makeText(this, where + ". Look along the glass from the port side.",
                Toast.LENGTH_LONG).show();
        status.setText(where + "  |  eye 120 mm behind the port, 35 mm above the desk");
    }

    /**
     * Exports the previewed bitmap. From Android 10 the file goes into the shared image collection,
     * so any gallery or file manager can see it; app-private storage (invisible to file managers
     * since Android 11) is only the fallback, and on older releases the default.
     */
    private void saveBmp() {
        final Renderer renderer = lastRenderer;
        if (renderer == null || saving) {
            return;
        }
        final String name = "tiltsecret_" + lastTheme + ".bmp";
        saving = true;
        saveButton.setEnabled(false);
        status.setText("Exporting " + name + "...");
        new Thread(new Runnable() {
            public void run() {
                String note = null;
                String failure = null;
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        note = exportToGallery(renderer, name);
                    } else {
                        note = exportToAppStorage(renderer, name);
                    }
                } catch (Throwable t) {
                    // A locked-down profile or read-only volume must not lose the export.
                    String galleryError = describe(t);
                    try {
                        note = exportToAppStorage(renderer, name) + " (app folder: " + galleryError + ")";
                    } catch (Throwable t2) {
                        failure = describe(t2);
                    }
                }
                final String ok = note;
                final String error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        saving = false;
                        saveButton.setEnabled(true);
                        status.setText(error != null ? "Export failed — " + error : ok);
                    }
                });
            }
        }).start();
    }

    /**
     * Writes into {@code content://media/external/images/media} through the app's own resolver, so
     * no storage permission is needed on Android 10+ (the app owns the row it inserts).
     */
    private String exportToGallery(Renderer renderer, String name) throws IOException {
        ContentResolver resolver = getContentResolver();
        if (resolver == null) {
            throw new IOException("no content resolver");
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/bmp");
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("MediaStore refused the insert");
        }
        OutputStream out = resolver.openOutputStream(uri);
        if (out == null) {
            throw new IOException("MediaStore opened no stream");
        }
        renderer.writeBmp(out);
        return "Saved to the gallery as " + name;
    }

    /** Last resort: app-private external storage, reachable over adb but not over the file manager. */
    private String exportToAppStorage(Renderer renderer, String name) throws IOException {
        File dir = getExternalFilesDir("wallpapers");
        if (dir == null) {
            dir = getFilesDir();
        }
        File target = new File(dir, name);
        renderer.writeBmp(target.getAbsolutePath());
        return "Saved " + target.length() + " bytes to " + target.getAbsolutePath();
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
