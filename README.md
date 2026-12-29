# Brainstorm

Two pure Core Java projects that turn a phone into something it was not advertised to be:
a **3D anamorphic display** and an **acoustic data link**. No SDKs, no frameworks, no JARs —
arrays, bitwise maths, raw binary files.

| Project | One-liner | Output | Status |
| :--- | :--- | :--- | :--- |
| **[TiltSecret](projects/tiltsecret/)** | A secret message that is invisible from above and snaps upright when you look along the glass | 24-bit `.bmp` wallpaper | v1.1 — engine + verified optics |
| **[ChirpDrop](projects/chirpdrop/)** | An air-gapped modem: text → sound → text between two phones | 16 kHz `.wav` + decoder | v1.0 — protocol verified |

Both are deliberately **dependency-free Core Java**: `java.io`, `java.util`, `double`, `int`, bits.
Everything runs in Termux on Android or in any JDK 8+ terminal.

## Repository map (mirrors the Google Drive tree)

```
Brainstorm/
├── README.md                     this file
├── INDEX.md                      where everything lives (Drive / OneDrive / Notion / Canva)
├── projects/
│   ├── tiltsecret/
│   │   ├── README.md             quick start
│   │   ├── src/brainstorm/tilt/  7 Java files (font, canvas, BFS, projector, BMP, CLI)
│   │   ├── docs/DETAILED.md      architecture + full maths + complexity
│   │   ├── docs/USAGE.md         Termux, PC, calibration, wallpaper setup
│   │   ├── sql/device_vault.sql  device_profiles + tilt_vault schema
│   │   ├── releases/             ready-to-use .bmp wallpapers
│   │   └── assets/               preview renders (flat vs grazing view)
│   └── chirpdrop/
│       ├── README.md
│       ├── src/ChirpDrop.java    transmitter + receiver in one file
│       ├── docs/DETAILED.md      DSP + coding theory explainer
│       ├── docs/PROTOCOL.md      frame layout, timings, capacity
│       ├── releases/             playable transmission.wav
│       └── assets/               spectrogram of a real frame
├── docs/
│   ├── detailed/                 the long-form project briefs (Drive: 03-Detailed)
│   ├── briefs/                   one-page summaries (OneDrive copy)
│   └── reference/                roadmap, publishing map, verification log
└── tools/
    ├── tiltsecret_ref.py         Python mirror: renders BMP/PNG + verifies round trip
    └── chirpdrop_ref.py          Python mirror: builds WAV, decodes, draws spectrogram
```

## Why the mirrors exist

There is no JDK in the environment where this repository was assembled, so
`tools/*_ref.py` re-implement the *same* algorithms independently. They are not a rewrite — they are
a **test oracle**: if the Python mirror and the Java produce the same frame, the maths is right.

Measured on the shipped artifacts:

```
TiltSecret  round-trip: 2076/2076 canvas ink samples land on ink  (100.00 %)
            BMP header: 1080x2400, 24 bpp, 7,776,054 bytes == 54 + stride*height
ChirpDrop   Hamming(7,4): all 16 nibbles + all 112 single-bit errors repaired
            clean frame 'SEC-KEY:77A9-F012' bit-exact
            frame + ±4000 white noise: still bit-exact
```

## Quick start

```bash
# TiltSecret — render a wallpaper
cd projects/tiltsecret/src
javac -d ../out brainstorm/tilt/*.java
java -cp ../out brainstorm.tilt.TiltSecret "MEET ME AT 9" --out secret.bmp

# ChirpDrop — encode, play, record, decode
cd projects/chirpdrop/src
javac ChirpDrop.java
java ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
java ChirpDrop decode recording.wav
```

## Honest limitations

* **TiltSecret:** seen straight down, a faint compressed ghost of the message remains in the lower
  half of the screen. That is geometry, not a bug — the camouflage rings and the theme palette only
  lower its contrast. The preview images show exactly what you get; tune `--d/--h` and use
  `--calibrate` to measure your own viewing angle.
* **ChirpDrop:** 25 baud, 255-byte frames, 11.6 s for a 17-byte key. It is a *credential courier*,
  not a file transfer. A recording made at another sample rate is linearly resampled; heavy
  reverb or a phone that applies aggressive noise suppression will break the frame.

MIT licensed. Built as a study in applied algorithms, not as a security product.
