import brainstorm.tilt.Theme;

public final class Harness {
    public static void main(String[] a) {
        String[] order = {"slate","ember","matrix","mono","paper","sculpt","dusk","veil"};
        int[] xs = {0,1,5,7,13,19,101};
        int[] ys = {0,1,3,5,7,8,9,15,16,17,23,31,32,63,255};
        int[] ds = {0,1,3,4,5,7,8,14,15,100,119,120,121,128,139,140,199,200,201,279,999};
        StringBuilder sb = new StringBuilder();
        for (String n : order) {
            Theme t = Theme.byName(n);
            sb.append(n).append('|').append(t.ink).append(',').append(t.band).append(',')
              .append(t.backgroundA).append(',').append(t.backgroundB).append(',')
              .append(t.stripeWidth).append(',').append(t.bandRadius).append(',')
              .append(t.bandWidth).append(',').append(t.comb).append(',').append(t.softBand)
              .append('\n');
            for (int x : xs) for (int y : ys) for (int d : ds)
                for (int ink = 0; ink < 2; ink++) for (int out = 0; out < 2; out++) {
                    int c = t.sample(ink == 1, d, x, y, out == 1);
                    sb.append(n).append(' ').append(x).append(' ').append(y).append(' ')
                      .append(d).append(' ').append(ink).append(' ').append(out).append(' ')
                      .append(c).append('\n');
                }
        }
        // The delegating 8-argument constructor: 1.3.0 shipped it broken, and nothing above
        // exercised it, so the check has to build every theme through it as well.
        for (String n : order) {
            Theme t = Theme.byName(n);
            Theme d = new Theme(n, t.ink, t.band, t.backgroundA, t.backgroundB,
                                t.stripeWidth, t.bandRadius, t.bandWidth);
            sb.append("delegate|").append(n).append('|').append(d.ink).append(',').append(d.band)
              .append(',').append(d.backgroundA).append(',').append(d.backgroundB).append(',')
              .append(d.stripeWidth).append(',').append(d.bandRadius).append(',')
              .append(d.bandWidth).append(',').append(d.comb).append(',').append(d.softBand)
              .append(",samples=").append(d.sample(true, 0, 0, 0, false))
              .append(',').append(d.sample(false, 4, 7, 9, false))
              .append(',').append(d.sample(false, 150, 3, 17, false))
              .append('\n');
        }
        String[] listed = Theme.names();
        java.util.Arrays.sort(listed);
        sb.append("names|").append(listed.length).append('|')
          .append(String.join(",", listed)).append('\n');
        System.out.print(sb);
        System.out.flush();
        if (a.length > 0) { }
    }
}
