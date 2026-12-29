# Brainstorm — index

Start here. One page that says what exists, where it lives, and what is actually verified.

## The two projects

| | **TiltSecret** | **ChirpDrop** |
| :--- | :--- | :--- |
| What | Hides a message in a phone wallpaper in 3D perspective | Sends text between phones through sound |
| Output | 24-bit `.bmp` wallpaper | 16 kHz `.wav` frame + decoder |
| Magic moment | Flat = stripes; eye at the charging port = floating text | Play → record → decode, no network |
| Core Java only | ✅ no AWT / ImageIO / Swing | ✅ no `javax.sound` / networking |
| Signature algorithms | multi-source BFS, inverse ray-plane projection, bit-packed font | BFSK with continuous phase, Hamming(7,4), Goertzel |
| Verified | 2076/2076 ink samples project correctly (100 %) | all 112 single-bit errors repaired; ±4000-noise frame bit-exact |
| Version | v1.1 | v1.0 |

## This Drive vault

| Folder | Contents |
| :--- | :--- |
| `01-TiltSecret/` | `README.md`, `src/` (7 Java files), `docs/` (DETAILED, USAGE), `sql/` (`device_vault.sql`), `releases/` (2 `.bmp`), `assets/` (3 preview PNGs) |
| `02-ChirpDrop/` | `README.md`, `src/ChirpDrop.java`, `docs/` (DETAILED, PROTOCOL), `releases/` (`transmission.wav`), `assets/` (`spectrogram.png`) |
| `03-Detailed/` | `TiltSecret — Deep Dive.md`, `ChirpDrop — Deep Dive.md` — the long-form briefs |
| `04-Briefs/` | `TiltSecret — Brief.md`, `ChirpDrop — Brief.md` — one page each (same files as the OneDrive copy) |
| `05-Reference/` | `ROADMAP.md`, `CONNECTORS.md` (every link), `VERIFICATION.md` (the raw evidence) |
| `06-Design/` | `CANVA_LINKS.md` — the two Canva canvases and how to finish them |

## Elsewhere

* **OneDrive** → `Brainstorm — Briefs (minimal)`: `00-START-HERE.md` + the two briefs. Nothing else.
* **Notion** → *Brainstorm — Project Vault*, with a child page per project (status, run commands, open questions).
* **Canva** → *Brainstorm — Concept Visuals*: a 1080×1920 TiltSecret poster canvas and a 1080×1080 ChirpDrop cover.
* **Git** → `xpdev3/Brainstorm`, plus `tools/*_ref.py`, the two Python mirrors that generated every
  binary here and assert the maths before exiting.

## First five minutes

1. Open `01-TiltSecret/releases/tiltsecret_1080x2400_staycurious.bmp`, send it to your phone, set it as
   the lockscreen with **Original / do not crop**.
2. Lie the phone flat, then bring your eye down to the charging port (~12 cm back, ~3.5 cm up).
3. Then play `02-ChirpDrop/releases/transmission.wav` at another phone that is running
   `java ChirpDrop decode <recording>.wav`.

## What is *not* claimed

TiltSecret leaves a faint compressed ghost of the message when viewed straight down; the camouflage
reduces it, geometry does not remove it. ChirpDrop is ~2 bytes per second and is a credential courier,
not a file transfer, and it is not encryption. Both limits are documented in the project DETAILED
docs rather than papered over.
