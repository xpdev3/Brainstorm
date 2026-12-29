package android.provider;

import android.net.Uri;

/**
 * Compile-time stub for the shared image collection.
 *
 * <p>{@code DISPLAY_NAME} and {@code MIME_TYPE} are compile-time String constants in the real
 * framework too ({@code MediaStore.MediaColumns}), so the compiler inlines them and the stub values
 * must match the platform ones exactly — they are the column names the provider looks up.</p>
 */
public final class MediaStore {

    /** Column names, values copied from {@code MediaStore.MediaColumns}. */
    public static final class MediaColumns {
        public static final String DISPLAY_NAME = "_display_name";
        public static final String MIME_TYPE = "mime_type";

        private MediaColumns() {
        }
    }

    public static final class Images {

        public static final class Media {
            /** {@code content://media/external/images/media}. */
            public static final Uri EXTERNAL_CONTENT_URI = null;

            private Media() {
            }
        }

        private Images() {
        }
    }

    private MediaStore() {
    }
}
