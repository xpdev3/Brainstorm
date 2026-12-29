# Verification log

Reproducible evidence for every numeric claim in the documentation. Regenerate with the two
commands at the bottom; output below is from this repository, unedited.

## 1. TiltSecret — full-size render + round-trip

```
[layout] glyph scale 12 (advance 72 px), margin 75 px
[font]   64 glyphs parsed from GlyphFont.java
[canvas] 900 x 581 px, 22608 ink, max BFS 512
[optics] tilt 16.3 deg at the port, billboard 45.2 mm tall, ideal aspect 0.646
[bmp]    /tmp/verify.bmp (7776054 bytes) = 1080x2400 24-bit
[verify] header OK: 1080x2400, 24bpp, 7776054 bytes on disk
[verify] round-trip: 2076/2076 ink samples land on ink (100.00%)
[png]    /tmp/verify_flat.png
[png]    /tmp/verify_tilt.png (760x491 simulated grazing view)
```

## 2. ChirpDrop — protocol self-test (Hamming, clean frame, noisy frame)

```
ChirpDrop reference self test
[test] Hamming(7,4): all 16 nibbles + all 112 single-bit errors repaired
[frame]  184960 samples, 11.56 s, 17 byte payload
[clean]  'SEC-KEY:77A9-F012'  repairs=0  barker_score=1.03e+14  preamble_ratio=14745431238848.3
[noise]  +-4000 white noise -> 'SEC-KEY:77A9-F012'  repairs=0
[png]    /tmp/verify_spec.png

RESULT: protocol verified — clean and noisy round trips are bit-exact.
```

## 3. Artifact identity checks

```
shipped transmission.wav  369964 bytes
shipped wallpaper .bmp    7776054 bytes
wav  magic=RIFF riff_size=369956 fmt=fmt  rate=16000 ch=1 bits=16 data=369920 total=369964
bmp  magic=BM size=7776054 w=1080 h=2400 bpp=24 stride=3240 expect=7776054 total=7776054
```

## 4. Java sources

```
projects/chirpdrop/src/ChirpDrop.java                            591 lines
projects/tiltsecret/src/brainstorm/tilt/BmpWriter.java           116 lines
projects/tiltsecret/src/brainstorm/tilt/Canvas.java              197 lines
projects/tiltsecret/src/brainstorm/tilt/DistanceField.java        89 lines
projects/tiltsecret/src/brainstorm/tilt/GlyphFont.java           136 lines
projects/tiltsecret/src/brainstorm/tilt/Projector.java           189 lines
projects/tiltsecret/src/brainstorm/tilt/Theme.java                83 lines
projects/tiltsecret/src/brainstorm/tilt/TiltSecret.java          375 lines
```

The Java sources were syntax-checked with a Java parser (no JDK in the build environment);
the Python mirrors are what executed. Line counts above are the full implementation.

## Regenerate

```bash
python3 tools/tiltsecret_ref.py --wpx 1080 --hpx 2400 --cw 900 --out out.bmp --png flat.png --tilt-png tilt.png
python3 tools/chirpdrop_ref.py --out transmission.wav --spectrogram spec.png
```
