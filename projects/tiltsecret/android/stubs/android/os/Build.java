package android.os;

/**
 * Compile-time stub for the platform version.
 *
 * <p>The initialiser is deliberately a method call, not the literal {@code 0}: a
 * {@code static final int} with a constant initialiser is a compile-time constant, and javac would
 * inline it, turning {@code Build.VERSION.SDK_INT >= 29} into a dead branch that D8 then strips.
 * Keeping it non-constant forces a real {@code getstatic} against the platform field.</p>
 */
public class Build {

    public static class VERSION {
        public static final int SDK_INT = sdkInt();

        private static int sdkInt() {
            return 0;
        }
    }

    private Build() {
    }
}
