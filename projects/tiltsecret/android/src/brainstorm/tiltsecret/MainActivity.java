package brainstorm.tiltsecret;

import android.app.Activity;
import android.app.WallpaperManager;
import android.graphics.Bitmap;
import android.os.Bundle;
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

import brainstorm.tilt.Renderer;
import brainstorm.tilt.Theme;

/**
 * TiltSecret for Android: type a secret, get an anamorphic wallpaper, set it on the lock screen.
 *
 * <p>The heavy maths is the same {@link Renderer} the command-line tool uses — this class is only
 * the phone-shaped front-end: it renders on a background thread, shows a preview, and hands the
 * bitmap to {@link WallpaperManager}.</p>
 *
 * <p>Physical assumptions are the ones most 6.5" phones share: 70 x 155 mm of glass. The rendered
 * wallpaper is generated at the device's own pixel size, so nothing is ever scaled.</p>
 */
public final class MainActivity extends Activity {

    /** Physical glass size of a typical 6.5" phone, in millimetres. */
    private static final double SCREEN_WIDTH_MM = 70.0;
    private static final double SCREEN_HEIGHT_MM = 155.0;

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

    private Bitmap lastBitmap;
    private volatile boolean rendering;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("TiltSecret");

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        density = metrics.density > 0f ? metrics.density : 1f;

        buildUi(metrics);
        render();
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
        messageField.setText("STAY CURIOUS");
        messageField.setTextColor(TEXT_PRIMARY);
        messageField.setTextSize(16f);
        messageField.setSingleLine(true);
        root.addView(messageField, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(0, dp(10), 0, dp(10));

        themeButton = new Button(this);
        themeButton.setText("Theme: " + themes[themeIndex]);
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
        root.addView(preview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        details = new TextView(this);
        details.setText(metrics.widthPixels + " x " + metrics.heightPixels + " px  |  "
                + (int) SCREEN_WIDTH_MM + " x " + (int) SCREEN_HEIGHT_MM + " mm  |  eye 120/35 mm");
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

        rendering = true;
        renderButton.setEnabled(false);
        status.setText("Rendering " + wPx + " x " + hPx + "...");

        new Thread(new Runnable() {
            public void run() {
                Bitmap bitmap = null;
                String error = null;
                long started = System.currentTimeMillis();
                try {
                    Renderer renderer = Renderer.create(message, wPx, hPx,
                            SCREEN_WIDTH_MM, SCREEN_HEIGHT_MM, theme);
                    int[] pixels = renderer.renderArgb();
                    bitmap = Bitmap.createBitmap(pixels, wPx, hPx, Bitmap.Config.ARGB_8888);
                } catch (Throwable t) {
                    error = t.getClass().getSimpleName() + ": " + t.getMessage();
                }
                final Bitmap result = bitmap;
                final String failure = error;
                final long took = System.currentTimeMillis() - started;
                runOnUiThread(new Runnable() {
                    public void run() {
                        rendering = false;
                        renderButton.setEnabled(true);
                        if (failure != null) {
                            status.setText("Render failed — " + failure);
                            return;
                        }
                        lastBitmap = result;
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

    // --------------------------------------------------------------- actions

    private void applyWallpaper() {
        if (lastBitmap == null) {
            return;
        }
        try {
            WallpaperManager manager = WallpaperManager.getInstance(this);
            // setBitmap is the framework overload that exists from API 5 through the current
            // release; the deprecated setWallpaper(InputStream) is not what we want here.
            manager.setBitmap(lastBitmap);
            Toast.makeText(this, "Wallpaper set. Look along the glass from the port side.",
                    Toast.LENGTH_LONG).show();
            status.setText("Wallpaper set  |  eye 120 mm behind the port, 35 mm above the desk");
        } catch (IOException e) {
            Toast.makeText(this, "Could not set wallpaper: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            status.setText("Wallpaper failed — use Save .bmp and set it from the gallery");
        } catch (Throwable t) {
            Toast.makeText(this, "Wallpaper failed: " + t, Toast.LENGTH_LONG).show();
        }
    }

    private void saveBmp() {
        File dir = getExternalFilesDir("wallpapers");
        if (dir == null) {
            dir = getFilesDir();
        }
        final File target = new File(dir, "tiltsecret_" + themes[themeIndex] + ".bmp");
        final String message = messageField.getText().toString().trim();
        final String theme = themes[themeIndex];
        final DisplayMetrics metrics = getResources().getDisplayMetrics();
        status.setText("Saving " + target.getName() + "...");
        new Thread(new Runnable() {
            public void run() {
                String failure = null;
                try {
                    Renderer renderer = Renderer.create(message, metrics.widthPixels,
                            metrics.heightPixels, SCREEN_WIDTH_MM, SCREEN_HEIGHT_MM, theme);
                    renderer.writeBmp(target.getAbsolutePath());
                } catch (Throwable t) {
                    failure = t.getMessage();
                }
                final String error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (error != null) {
                            status.setText("Save failed — " + error);
                        } else {
                            status.setText("Saved " + target.length() + " bytes to "
                                    + target.getAbsolutePath());
                        }
                    }
                });
            }
        }).start();
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
