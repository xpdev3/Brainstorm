# TiltSecret — detailed design and mathematics

This is the long-form companion to the README: the full derivation, every data structure, the exact
byte layout, the tuning trade-offs and the measured results.

---

## 1. The problem

A phone screen is a rectangle lying flat on a desk. An eye near the charging port sees that
rectangle at a grazing angle, so the apparent size of a feature depends on how far it is from the
eye: the near edge is magnified, the far edge is foreshortened. If we pre-distort a message by
exactly the inverse of that foreshortening, the eye reconstructs it — an anamorphic illusion.

"Just stretch the text vertically" fails because the magnification is *not* uniform along `y`; the
top of a phone is more than twice as far from the eye as the port. So we model the real 3D geometry.

## 2. Coordinate system

| Axis | Meaning |
| :--- | :--- |
| `x` | millimetres across the phone, `0` in the middle, `[-W/2, +W/2]` |
| `y` | millimetres up the phone from the **charging port** (`y = 0`) to the top edge (`y = H`) |
| `z` | millimetres above the glass (`z = 0` is the screen surface) |

* Phone glass plane: `z = 0`.
* Eye: `E = (0, -d, h)` — `d` mm behind the port, `h` mm above the desk.
* Hidden billboard: the vertical plane `y = H` (the message "hangs" behind the far edge, like a
  window recessed under the glass).

Default for a 6.5" phone: `W = 70 mm`, `H = 155 mm`, `d = 120 mm`, `h = 35 mm`.

## 3. The inverse ray

For a wallpaper pixel we first convert to millimetres:

```
x = (px / wPx - 0.5) * W          y = (py / hPx) * H
```

Parametrize the ray from `E` through `P(x, y, 0)`:

```
R(t) = E + t * (P - E) = ( t*x , -d + t*(y + d) , h*(1 - t) )
```

The billboard is hit when the `y` component equals `H`:

```
-d + t(y + d) = H     =>     t = (H + d) / (y + d)
```

At that hit, the billboard coordinates are `u = t*x` (horizontal) and `z = h(1 - t)` (vertical,
negative = below the glass). Normalising:

```
sx = 0.5 + (x * t) / W          sy = (y * t) / H
```

`sy` runs from `0` at the port to `1` at the far edge because `t` shrinks as `y` grows. The message
canvas is sampled with

```
col = sx * (srcW - 1)           row = (1 - sy) * (srcH - 1)
```

so canvas row 0 (the top of the text) lands at the far edge. That inversion is what makes the
message stand upright when you look along the glass.

### 3.1 Billboard height and the aspect ratio

The vertical extent of the billboard is `|z|` at `y -> 0`:

```
z(0) = h * (1 - (H + d)/d) = -h * H / d        =>     Vh = h * H / d   (millimetres)
```

With the defaults `Vh = 35 * 155 / 120 = 45.2 mm`. A distortion-free canvas therefore needs

```
canvasHeight = canvasWidth * Vh / W = canvasWidth * (h * H) / (d * W)
```

For a 900 px wide canvas that is 581 px. `Projector.idealCanvasHeight()` computes it; the CLI uses
it by default, which is why glyphs come out square instead of stretched.

### 3.2 Viewing angles

The grazing angle at the port is `atan(h/d) = 16.3°`; at the far edge it is
`atan(h/(d+H)) = 7.1°`. That is the "chin near the desk" zone. Larger `h` (or smaller `d`) makes the
illusion stronger *and* the straight-on ghost smaller — see §8.

### 3.3 Why backward mapping

Forward mapping (canvas → wallpaper) leaves holes: every destination pixel must be written, but
stretched regions cover many, so you would need splatting and hole filling. Backward mapping asks
each destination pixel a question and always gets exactly one answer — the image is watertight by
construction, and antialiasing becomes simple supersampling.

### 3.4 Supersampling

Each wallpaper pixel is sampled on a 2x2 grid of sub-pixel positions (`--samples 2`, 4 samples;
`3` gives 9). The four resulting colours are averaged, which is what keeps the stretched glyph edges
from turning into staircases at the top of the screen. Cost is linear in samples.

## 4. Data structures

| Structure | Role | Cost |
| :--- | :--- | :--- |
| `HashMap<Character, byte[]>` | 64 glyphs, 7 bytes each, 5 low bits per row | O(1) lookup, ~1 KB |
| `boolean[][]` canvas | the message, 1 bit of intent per pixel | O(W*H) |
| `int[][]` distance field | BFS result per canvas pixel | O(W*H) ints |
| `ArrayDeque<int[]>` | BFS frontier, ring buffer | O(W*H) pushes |
| streaming row buffer | one BMP row, `stride` bytes | O(wPx) |

### 4.1 Bit-packed font

```java
font.put('A', new byte[]{0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001});
```

Reading a pixel is one shift and one mask: `(rowByte >> (4 - col)) & 1`. Stamping a glyph scales each
set bit into a `scale x scale` block, so a single font gives crisp 12 px strokes at any size without
antialiasing data.

### 4.2 Greedy word wrap

`Canvas.wrap()` walks words and appends while `line.length + 1 + word.length <= maxColumns`. A word
longer than the line is hard-split, which guarantees termination. `TiltSecret.fitScale()` then tries
scales 24 → 1 and keeps the largest one whose widest wrapped line still fits `--fill` (default 72 %)
of the usable width, so a long secret wraps instead of being clipped.

### 4.3 Multi-source BFS

```
for every ink pixel:  dist = 0, push into queue
while queue not empty:
    pop (r, c); for each of the 4 neighbours with dist == -1:
        dist = dist[r][c] + 1; push
```

Every canvas pixel is enqueued at most once, so it is O(W*H) time and memory, regardless of how many
letters there are. Manhattan distance is deliberate: the resulting bands have the diamond/hexagonal
character that makes the camouflage look like interference art rather than letter outlines.

## 5. Rendering a pixel

```
if sample outside the canvas trapezoid  -> background stripe (screen space)
else if canvas ink                      -> ink colour
else if 0 < dist <= bandRadius          -> band colour when (dist / bandWidth) is odd
else                                    -> background stripe
```

The screen-space stripes use `(px + py/3) / stripeWidth`, i.e. stripes tilted by 3:1 — cheap and it
breaks the vertical smearing into something that reads as texture.

Themes ship as five palettes (`slate`, `ember`, `matrix`, `mono`, `paper`), each four 24-bit colours
plus stripe geometry, in `Theme.java`.

## 6. The BMP writer

A 24-bit BMP is a 54-byte header followed by rows **bottom-to-top**, each row BGR and padded to a
4-byte boundary:

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 2 | `'B','M'` |
| 2 | 4 | file size = 54 + stride * height |
| 6 | 4 | reserved (0) |
| 10 | 4 | pixel data offset = 54 |
| 14 | 4 | info header size = 40 |
| 18 | 4 | width |
| 22 | 4 | height (**positive = bottom-up**) |
| 26 | 2 | planes = 1 |
| 28 | 2 | bits per pixel = 24 |
| 30 | 4 | compression = 0 (BI_RGB) |
| 34 | 4 | pixel data size |
| 38 | 8 | 2835, 2835 (72 DPI) |
| 46 | 8 | palette counts = 0 |
| 54 | … | `stride * height` bytes |

`stride = width*3 + ((4 - (width*3) % 4) % 4)`. Every value is written with explicit little-endian
shifts, no `ByteBuffer`. Bottom-up ordering is a happy accident: file row 0 *is* the charging-port
edge, so the renderer streams rows in `py = 0 … hPx-1` order with no flipping.

`TiltSecret.verifyBmp()` re-opens the file and checks magic, size, dimensions, bpp and the computed
file size, so a truncated run fails loudly instead of producing a broken wallpaper.

## 7. Measured results

The shipped 1080x2400 artifact (`releases/tiltsecret_1080x2400_staycurious.bmp`):

```
canvas      900 x 581 px (ideal height 581), glyph scale 12, margin 75 px
ink         22,608 of 522,900 canvas pixels; max BFS distance 512
optics      tilt 16.30 deg at the port, 7.06 deg at the far edge, billboard 45.2 mm
output      7,776,054 bytes == 54 + 1080*3*2400  (stride 3240, no padding needed)
round trip  2076 / 2076 interior ink samples land on ink (100.00 %)
```

The round-trip test is the important one: it takes interior canvas pixels (ink with all four
neighbours inked), maps them forward onto the wallpaper with the closed-form inverse, and asserts the
wallpaper is actually lit there. A sign error or a wrong aspect ratio drops this to < 60 %.

## 8. Tuning, and the honest trade-off

| Knob | Effect |
| :--- | :--- |
| `--d`, `--h` | the illusion geometry. `h/d` sets the tilt; `h*H/d` sets the billboard height (longer text). Larger `h` and smaller `d` = stronger stretch = smaller ghost. |
| `--cw`, `--ch` | canvas resolution. Keep `ch` at the ideal value or glyphs stretch. |
| `--fill` | how much of the canvas width the message occupies. Smaller = smaller ghost, smaller message. |
| `--theme` | contrast and camouflage character. `paper` (dark on light) reads most wallpaper-like. |
| `--samples` | edge quality vs render time. |
| `--calibrate` | measure your real `d, h` before you commit to a message. |

**The ghost.** Looking straight down, the wallpaper contains a compressed copy of the message in the
lower half of the screen; the distance-field bands and the low-contrast ink reduce it to a smudge,
but they do not delete it. That is geometry: a fixed affine squashing of a legible shape stays
legible. The preview images (`assets/preview_flat.png`, `preview_compare.png`) show the real thing
rather than a flattering mock-up. If you need more concealment, increase `h`, decrease `--fill`, and
use the low-contrast `mono`/`paper` palettes.

## 9. Verification without a JDK

`tools/tiltsecret_ref.py` mirrors this document exactly — same font (it parses `GlyphFont.java`
directly), same wrap, same BFS, same projection, same BMP layout — and additionally renders the
simulated grazing view by mapping billboard points *forward* onto the wallpaper. Two independent
implementations agreeing on 2076/2076 samples is the strongest check available here.
