# tools/preview — the illusion, running in a browser

The landing page at `docs/index.html` contains a live demo: the wallpaper on the left, the same
wallpaper seen from a moving eye on the right. It is not a video and not a mock-up — it is the
engine's projection, re-implemented in JavaScript and checked against the Java renderer on every
build.

Five files, and what each one is for:

| file | role |
| --- | --- |
| `BillboardExport.java` | runs `Renderer`, dumps the ink mask and BFS distance field as a PPM |
| `make_illusion_assets.py` | compiles the exporter, runs it, writes `docs/illusion-billboard.png` + `docs/illusion-meta.js` |
| `render_js.js` | head-less Node driver for `site/illusion.js` (renders frames as raw RGB) |
| `check_illusion_js.py` | the build check: JavaScript vs Java, then the reveal curve |
| `check_page.js` | stub-DOM smoke test of the page's inline script |

## Regenerating the assets

```sh
export JAVA=/path/to/java          # a JDK 8+ runtime
export ECJ=/path/to/ecj.jar        # org.eclipse.jdt.internal.compiler.batch.Main
python3 tools/preview/make_illusion_assets.py
python3 site/build_site.py
```

`docs/illusion-billboard.png` is 900 × 581, 21 KB: `R` = ink, `G` = distance to the nearest stroke.
The palette and the ramp live in `site/illusion.js`, which copies `Theme.java` exactly.

## What the check proves

```sh
python3 tools/preview/check_illusion_js.py --keep /tmp/preview
node tools/preview/check_page.js
```

```
wallpaper: 162 000 px, max channel diff 0, mean 0.0000
view at the design eye: max channel diff 0, mean 0.000, correlation 1.0000
design          d = 120.0 mm h =  35.0 mm  ->  letter stretch x1.00
lean-back-10pc  d = 132.0 mm h =  38.5 mm  ->  letter stretch x0.92
steeper-2x      d = 120.0 mm h =  70.0 mm  ->  letter stretch x2.00
look-up-4x      d = 132.0 mm h = 140.0 mm  ->  letter stretch x3.34
```

* **Stage 1** renders the wallpaper twice — once with `brainstorm.tilt.Renderer` through the CLI,
  once with `site/illusion.js` — and requires every channel of every pixel to match. It does.
* **Stage 2** renders the view from the design eye and requires it to be the readable billboard.
  It is, exactly: the retinal window of the design eye *is* the billboard.
* **Stage 3** moves the eye and reports what breaks. Pixel correlation is deliberately not the
  verdict — the camouflage stripes are high frequency, so a two-pixel shift of a perfectly legible
  message scores near zero. The verdict is **anisotropy**, the ratio of the vertical to the
  horizontal magnification, because that is what turns letters into non-letters.

## The calibres

```sh
python3 tools/preview/make_calibres.py          # renders + measures + composes the sheet
```

Renders `slate`, `sculpt`, `dusk` and `veil` at 1080 × 2400, turns each into a PNG under
`docs/wallpapers/`, renders the view from the design eye, and measures the stroke contrast in both
directions:

| theme | at a glance | at the eye | what it is |
| --- | --- | --- | --- |
| `slate` | 79.1% | 79.4% | the 1.2.3 look: hard contour rings |
| `sculpt` | 75.2% | 74.8% | soft halo, solid ink |
| `dusk` | 38.9% | 37.8% | soft halo, ink diced into 8 px bands |
| `veil` | 17.8% | 17.2% | soft halo, ink at the background's luminance |

The two columns agree in every row, and that is not a bug in the measurement — it is the geometry.
The projection maps the glass to the eye one-to-one, so contrast is preserved; a wall of rings or a
diced stroke can change *what* the eye integrates, not how much contrast is there. "Hides better"
and "shows quieter" are therefore one dial, and the four rows are four positions on it.

## The model, stated plainly

`perceive()` is a level pinhole camera at `(0, -d, h)` looking along the phone; the engine's canvas
mapping is affine in that camera's retinal coordinates, which is why the design eye reproduces the
billboard exactly. The window is placed on the phone's own image and zoomed by a single uniform
factor so the demo stays framed — the zoom cannot undo a stretch, which is the point.

Not modelled: lens blur, head rotation (roll/yaw), the phone's own thickness and bezel, ambient
light, or the human visual system's tolerance. The device is the authority on those; this page is
the authority on the projection, and the projection is the same code.

## A bug this work found

Writing the check needed `--h` (eye height) on the CLI, which printed the usage text and exited:
`main()` treated *any* `-h`/`--h` key as the help switch, so the eye height could never be set from
the command line. Fixed in `TiltSecret.java`; `-h` alone is still help.
