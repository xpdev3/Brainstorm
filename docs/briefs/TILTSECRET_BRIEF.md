# TiltSecret — one-page brief

**What.** Pure Core Java console tool. Type a secret phrase → get a phone-sized `.bmp` wallpaper that
hides the phrase in 3D perspective. Flat on the desk it looks like abstract striped art; look along the
glass from the charging port and the text snaps upright off the screen.

**How.** Backward 3D ray casting from the eye through every wallpaper pixel onto a virtual billboard
behind the phone's far edge. A multi-source BFS distance field turns the letters into concentric
camouflage bands. A hand-written 24-bit BMP writer streams bottom-up rows with little-endian shifts.

**Why it stands out.** No Swing, no AWT, no ImageIO, no Android SDK, no JARs — arrays, bit masks and
raw bytes only. Nothing to install on the phone to *use* the result.

**Run.**

```bash
javac -d out brainstorm/tilt/*.java
java -cp out brainstorm.tilt.TiltSecret "STAY CURIOUS" --out secret.bmp
```

**Numbers.** 1080×2400 wallpaper = 7,776,054 bytes; 900×581 virtual canvas; glyph scale 12;
round-trip verification 2076/2076 ink samples (100 %).

**Status.** v1.1 — engine, calibration target, SQL vault export and preview renders shipped.

**Where.** `01-TiltSecret/` in the Drive vault (source, docs, releases), `04-Briefs/` for this page,
and the Notion hub for the clickable index.
