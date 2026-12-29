# TiltSecret

**The anamorphic lockscreen illusion engine.** Type a secret, get a `.bmp` wallpaper sized for your
exact phone. Flat on a desk it reads as abstract slate-blue interference art; drop your eye to the
charging port and the stretched geometry collapses into crisp, perfectly proportioned floating text.

![flat vs grazing view](assets/preview_compare.png)

*Left: what the lockscreen looks like from above. Right: a render of the same wallpaper from the
eye's real position (`d = 120 mm` behind the port, `h = 35 mm` above the desk).*

## How it works (four stages)

```
[text + device mm] -> [bit-packed 5x7 font on a virtual canvas] -> [multi-source BFS distance field]
                   -> [3D inverse ray-plane projection, 2x2 supersampled] -> [raw 24-bit .bmp]
```

1. **Canvas** — the message is painted into a `boolean[][]` at a resolution chosen so glyphs are
   square *from the eye's point of view*: `canvasHeight = canvasWidth * h*H / (d*W)`.
2. **Camouflage** — every ink pixel seeds an `ArrayDeque`; a multi-source BFS floods the canvas and
   gives each background pixel its distance to the nearest stroke. Those distances become
   concentric contour bands, so a straight-on glance sees rhythmic geometry, not letter outlines.
3. **Projection** — for every wallpaper pixel we cast a ray *from the eye, through the glass*, and
   ask which canvas pixel it lands on (`t = (H+d)/(y+d)`). Backward mapping means no holes.
4. **Write** — a 24-bit BMP is emitted by hand: 14-byte file header, 40-byte info header, rows
   bottom-to-top (which conveniently matches `y = 0` at the charging port).

## Run it

```bash
cd src
javac -d ../out brainstorm/tilt/*.java
java -cp ../out brainstorm.tilt.TiltSecret "STAY CURIOUS" --out secret.bmp
cp secret.bmp /sdcard/Pictures/        # Termux
```

Then set it as the lockscreen with **Original / do not crop**.

Useful flags: `--wpx 1080 --hpx 2400 --wmm 70 --hmm 155 --d 120 --h 35 --theme slate --calibrate`.

## Measure your own angle first

`--calibrate` renders a virtual circle plus a ruler grid instead of text. Set it as the wallpaper,
put the phone where you naturally hold it, and change `--d/--h` until the circle looks perfectly
round. Then render your real message with those numbers.

## Files

| Path | What |
| :--- | :--- |
| `src/brainstorm/tilt/GlyphFont.java` | 64 bit-packed 5x7 glyphs in a `HashMap` |
| `src/brainstorm/tilt/Canvas.java` | ink grid, greedy word wrap, centring, calibration shapes |
| `src/brainstorm/tilt/DistanceField.java` | multi-source BFS (the camouflage sauce) |
| `src/brainstorm/tilt/Projector.java` | the optics: inverse ray cast + 2x2 supersampling |
| `src/brainstorm/tilt/Theme.java` | palettes and the band/stripe decision |
| `src/brainstorm/tilt/BmpWriter.java` | streaming 24-bit BMP writer, little-endian bitshifts |
| `src/brainstorm/tilt/TiltSecret.java` | CLI, auto fit, SQL export, BMP self-verification |
| `docs/DETAILED.md` | derivations, data structures, complexity, tuning, limits |
| `docs/USAGE.md` | Termux, Windows/Linux, iPhone route, troubleshooting |
| `sql/device_vault.sql` | `device_profiles` + `tilt_vault` schema for your own vault |
| `releases/` | ready wallpapers (1080x2400 and a calibration target) |
| `assets/` | flat view, grazing view, side-by-side comparison |

## Licence

MIT. Do not use it to hide anything you would be embarrassed to have found.
