# TiltSecret — project deep dive

*The long-form brief. What it is, why it stands out, the machinery underneath, and what to build next.*

---

## What it is

A pure Core Java console program. You run it in Termux on the phone or on a PC, type a secret phrase,
note or geometric glyph, and it writes a custom-sized `.bmp` wallpaper for your exact screen.

Flat on a desk, the lockscreen looks like abstract, glitchy vertical wallpaper art. Drop your eye down
near the charging port at a shallow ~10°–16° grazing angle and the stretched distortion snaps
together in 3D: crisp, correctly proportioned floating text appears off the glass.

## Why this one stands out

1. **100 % pure Core Java.** No Swing, no JavaFX, no `java.awt.BufferedImage`, no `java.awt.Font`, no
   Android SDK, no external JARs. Pixels are arrays, masks, maths and raw binary bytes.
2. **Real physical magic on any phone.** Nothing to install to *use* the result — the built-in gallery
   and lockscreen already handle a BMP.
3. **Maths and DSA that carry weight.** Every structure has a visible job: the `HashMap` font makes
   glyphs possible at all, the BFS makes the illusion invisible, the projection makes it correct, the
   bit shifts make a file that a phone will actually open.

## The four stages

```
[User text + device dimensions]
        |
        v
1. Bit-packed font & canvas builder      HashMap + bitwise masks + greedy word wrap
        |
        v
2. Multi-source BFS distance field       ArrayDeque flood -> camouflage contours
        |
        v
3. 3D inverse ray-plane projection       perspective maths + 2x2 subpixel sampling
        |
        v
4. Raw 24-bit .bmp binary writer         BufferedOutputStream + little-endian shifts
```

## The optical trick

Most people assume anamorphic art is "stretch the text vertically". That fails on a phone, because
the top of the phone is more than twice as far from your eye as the charging port.

TiltSecret models the real 3D scene:

* **Phone plane** `z = 0`, width `W` centred at `x = 0`, height `H` from the charging port (`y = 0`) to
  the top speaker (`y = H`).
* **Eye** `E = (0, -d, h)`: `d` mm behind the port, `h` mm above the desk. Defaults `d = 120`,
  `h = 35` give a 16° view at the port and 7° at the far edge.
* **Virtual upright billboard** standing at `y = H`, hanging downwards by `h*H/d` mm — the message
  lives there, like a window recessed under the glass.

For each wallpaper pixel `(px, py)`:

```
x = (px/Wpx - 0.5) * W            y = (py/Hpx) * H
t = (H + d) / (y + d)             ray multiplier to reach y = H
sx = 0.5 + (x * t) / W            sy = (y * t) / H
```

### Why backward mapping matters

We loop over *destination* pixels and ask "which hidden pixel lands here?", never the reverse.
Forward projection would leave black holes at the stretched top; backward mapping fills every pixel by
construction, and because `t` grows as `y` shrinks, the bottom of the hidden message narrows into a
trapezoid whose sides are parallel to the line of sight.

The virtual canvas aspect ratio calibrates itself to the viewing angle:

```
Virtual height (mm) = h * H / d
canvasPx height     = canvasPx width * h * H / (d * W)
```

Get that ratio wrong and letters come out oval no matter how good the projection is.

## The DSA underneath

### 1. Bit-packed glyph dictionary — `HashMap<Character, byte[]>`

Core Java has no font API, so the 5x7 font lives in a `HashMap`, seven bytes per glyph:

```java
font.put('A', new byte[]{0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001});
```

Text is stamped onto a `boolean[srcH][srcW]` canvas; a pixel is `(rowByte >> (4 - col)) & 1`, and a
greedy pass wraps words so lines break cleanly inside the canvas.

### 2. Multi-source BFS distance field — `ArrayDeque<int[]>`

The catch with plain black-on-white stretched text: from directly above, long vertical bars still look
suspiciously like letters. So:

1. Every foreground pixel is pushed into an `ArrayDeque` at distance 0.
2. A BFS floods the canvas, giving every background pixel its distance to the nearest stroke.
3. Those distances become concentric contour bands (`(dist / bandWidth) % 2`), so the screen fills with
   repeating geometry. Straight-on the letters drown in it; at a grazing angle the eye locks onto the
   coherent letter forms.

O(W·H) time and memory, one enqueue per pixel.

### 3. 3D inverse ray casting + 2x2 supersampling

Four sub-pixel samples per wallpaper pixel, averaged — that is what keeps the stretched edges crisp
instead of staircase-y at the top of the screen.

### 4. Raw 24-bit BMP writer

A 54-byte header (14 + 40) and bottom-up BGR rows, each padded to a 4-byte stride. Positive height
means bottom-up, which happens to match `y = 0` at the charging port: file row 0 *is* the port edge.

## Optional SQL persistence

Two tables keep device calibrations and past renders; the CLI can export a runnable script:

```sql
CREATE TABLE device_profiles (
    device_name TEXT PRIMARY KEY, width_px INTEGER NOT NULL, height_px INTEGER NOT NULL,
    width_mm REAL NOT NULL, height_mm REAL NOT NULL,
    eye_dist_mm REAL DEFAULT 120.0, eye_ht_mm REAL DEFAULT 35.0);

CREATE TABLE tilt_vault (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    device_name TEXT REFERENCES device_profiles(device_name),
    secret_text TEXT NOT NULL, theme_mode TEXT NOT NULL,
    output_file TEXT NOT NULL, created_at TEXT DEFAULT CURRENT_TIMESTAMP);
```

`sql/device_vault.sql` in the project adds a `profile_optics` view that derives billboard height, ideal
aspect ratio and port angle for every profile.

## Using it on a phone

1. `pkg install openjdk-17` in Termux (or any JDK on a PC).
2. `javac Main.java TiltRenderer.java` — or in this repo,
   `javac -d out brainstorm/tilt/*.java`.
3. `java -cp out brainstorm.tilt.TiltSecret "STAY CURIOUS" --wpx 1080 --hpx 2400 --wmm 70 --hmm 155`
4. `cp secret.bmp /sdcard/Pictures/`, then Photos → *Set as lockscreen* → **Original / don't crop**.
5. Test the illusion: flat phone, normal glance = abstract stripes; chin near the desk at the port,
   ~12 cm back and ~3.5 cm up = the message snaps upright.

## Bold upgrades

1. **Dual-tilt checkerboard mode.** Interleave odd/even pixel columns: half computed for the port view,
   half rotated 90° for the right-edge view. Two different messages on one lockscreen.
2. **Calibration target generator.** Already shipped (`--calibrate`): a virtual circle plus grid so you
   can measure your natural `(d, h)` until the circle is round.
3. **ASCII / stego-QR support.** Feed a small matrix into the `boolean[][]` canvas to hide minimalist
   symbols, signatures or pixel-art badges instead of text.
