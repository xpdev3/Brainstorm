# TiltSecret — usage

## 1. Compile once

Requires any JDK 8+ (Termux `openjdk-17` is fine). Nothing else.

```bash
cd projects/tiltsecret/src
javac -d ../out brainstorm/tilt/*.java
```

## 2. Measure your eye position (do this first)

```bash
java -cp ../out brainstorm.tilt.TiltSecret --calibrate --out calib.bmp
```

Copy `calib.bmp` to the phone, set it as the lockscreen with **Original / do not crop**, lie the
phone flat, and put your eye where you would naturally peek. Adjust `--d` and `--h` until the circle
looks perfectly round instead of an ellipse. Write those numbers down — that is your calibration.

Sanity values:

| `d` (mm) | `h` (mm) | tilt at port | feel |
| --- | --- | --- | --- |
| 140 | 30 | 12° | very shallow, subtle stretch |
| 120 | 35 | 16° | default, comfortable chin-on-desk |
| 100 | 50 | 27° | strong stretch, small ghost |
| 80 | 70 | 41° | dramatic, needs a real crouch |

## 3. Render your message

```bash
java -cp ../out brainstorm.tilt.TiltSecret "MEET ME AT 9" \
     --wpx 1080 --hpx 2400 --wmm 70 --hmm 155 --d 120 --h 35 \
     --theme slate --out secret.bmp
```

Get `wmm/hmm` from your phone's spec sheet (or measure the lit area with a ruler — the bezel does not
count). Pixel size comes from `Settings → Display → Resolution`.

Long messages wrap automatically. `\n` is not supported; put a short sentence and let the greedy
wrapper do the work.

## 4. Install the wallpaper

**Android (Termux)**

```bash
cp secret.bmp /sdcard/Pictures/
termux-media-scan /sdcard/Pictures/secret.bmp    # optional: make the gallery see it now
```

Gallery → open image → ⋮ → *Set as* → *Lockscreen* → **Original / do not crop**. Cropping destroys
the calibration.

**PC → iPhone**

Render on the computer, AirDrop/Drive the `.bmp` to Files, open it, *Save Image*, then
Settings → Wallpaper → Choose → pinch out to 100 % so the image is not cropped.

## 5. Read the secret

Phone flat on a table, screen up. Look down normally: abstract stripes. Now bring your eye down to
the desk on the charging-port side, about `d` mm back and `h` mm up, and look *along* the surface.
The bands collapse and the text floats in 3D.

If the message leans or shears, your `wmm` is wrong (a wrong physical width skews `sx`). If it looks
vertically stretched, `--ch` was overridden — remove it and let the projector choose the ideal height.

## 6. Themes

`--theme slate` (default, slate blue), `ember` (warm copper), `matrix` (green terminal), `mono`
(pure black/white), `paper` (dark ink on light paper — the most convincing "wallpaper" look).

## 7. Keep a vault (optional)

```bash
java -cp ../out brainstorm.tilt.TiltSecret "PAYDAY 1ST" --sql vault.sql --device pixel-7
sqlite3 tilt.db < vault.sql
sqlite3 tilt.db "SELECT secret_text, created_at FROM tilt_vault ORDER BY id DESC;"
```

## 8. Troubleshooting

| Symptom | Cause |
| --- | --- |
| Message is huge and clipped | `--wmm` too small, or `--fill` too high |
| Letters look squashed vertically | `--ch` overridden away from the ideal height |
| Nothing resolves at any angle | wallpaper was cropped when applied, or applied to the home screen while you are looking at the lockscreen |
| Ghost too obvious straight-on | raise `--h`, lower `--fill`, try `--theme mono` |
| Render is slow | lower `--samples` to 2 (default) or `--wpx/--hpx` while experimenting |
