# Brainstorm — minimal copy

This OneDrive folder is the **lightweight** copy: two one-page briefs and this index. The full
material (source code, deep-dive docs, ready-made `.bmp` wallpapers, a playable `.wav`, protocol
spec) lives in the Google Drive vault, because Drive renders markdown and previews images better.

## The two projects

| Project | What it does | Proof |
| :--- | :--- | :--- |
| **TiltSecret** | Hides a message inside a phone wallpaper in 3D perspective. Flat on the desk it looks like abstract striped art; look along the glass from the charging port and the text stands up off the screen. | 1080×2400 `.bmp`, 100 % projection round-trip (2076/2076 samples) |
| **ChirpDrop** | Air-gapped modem: text → sound → text between two phones with no network, no pairing, no shared app. | Hamming(7,4) repairs all 112 single-bit errors; clean and ±4000-noise frames decode bit-exact |

Both are **pure Core Java** — no frameworks, no SDKs, no JARs.

## Where the full copy is

* **Google Drive:** `Brainstorm — Project Vault`
  <https://drive.google.com/drive/folders/1k0p0k1Cl3TwS7v8Zinb_FBaP7aRV05uS>
  * `01-TiltSecret/` — src, docs, sql, releases (.bmp), assets (previews)
  * `02-ChirpDrop/` — src, docs, releases (.wav), assets (spectrogram)
  * `03-Detailed/` — the long-form deep dives
  * `04-Briefs/` — the same two one-pagers that are in this folder
  * `05-Reference/` — roadmap and publishing map
  * `06-Design/` — Canva links
* **Notion:** the interactive hub with both projects, their maths and the status table.
* **Canva:** cover/poster designs for each project.

## Quick start (either project)

```bash
# TiltSecret
javac -d out brainstorm/tilt/*.java
java -cp out brainstorm.tilt.TiltSecret "STAY CURIOUS" --out secret.bmp

# ChirpDrop
javac ChirpDrop.java
java ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
java ChirpDrop decode recording.wav
```

No Java on the machine? Both projects ship a Python mirror (`tools/*_ref.py`) that produces the same
bytes, and the generated artifacts themselves are already in the Drive `releases/` folders.
