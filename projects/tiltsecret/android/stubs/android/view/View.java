package android.view;

/** Compile-time stub. */
public class View {
    public static final int VISIBLE = 0;
    public static final int INVISIBLE = 4;
    public static final int GONE = 8;

    public View(android.content.Context context) {
    }

    public void setOnClickListener(OnClickListener listener) {
    }

    public void setBackgroundColor(int color) {
    }

    public void setPadding(int left, int top, int right, int bottom) {
    }

    public void setVisibility(int visibility) {
    }

    public void setEnabled(boolean enabled) {
    }

    public void setLayoutParams(ViewGroup.LayoutParams params) {
    }

    public interface OnClickListener {
        void onClick(View v);
    }

    public void setContentDescription(CharSequence contentDescription) {
    }
}
