# Where everything lives

One project set, five surfaces. This page is the map — if a link dies, the folder names still work.

## 1. Google Drive — the full vault

**`Brainstorm — Project Vault`**
<https://drive.google.com/drive/folders/1k0p0k1Cl3TwS7v8Zinb_FBaP7aRV05uS>

```
Brainstorm — Project Vault/
├── INDEX.md                        <-- add by hand if you move things around
├── 01-TiltSecret/                  https://drive.google.com/drive/folders/1TLqaqjVLs33skQA_nhCW9q-q6BubHJcT
│   ├── README.md
│   ├── src/                        7 .java files (GlyphFont, Canvas, DistanceField,
│   │                               Projector, Theme, BmpWriter, TiltSecret)
│   ├── docs/                       DETAILED.md (full maths) + USAGE.md
│   ├── sql/                        device_vault.sql
│   ├── releases/                   tiltsecret_1080x2400_staycurious.bmp
│   │                               tiltsecret_calibration_540x1200.bmp
│   └── assets/                     preview_compare.png, preview_tilt_graze_view.png,
│                                   preview_flat_straight_on.png
├── 02-ChirpDrop/                   https://drive.google.com/drive/folders/1c0Xbj-lzx7XPY367W5TsaNuj9rhUDEEr
│   ├── README.md
│   ├── src/                        ChirpDrop.java
│   ├── docs/                       DETAILED.md + PROTOCOL.md
│   ├── releases/                   transmission.wav (playable frame)
│   └── assets/                     spectrogram.png
├── 03-Detailed/                    long-form briefs for both projects
├── 04-Briefs/                      the two one-pagers (same files as OneDrive)
├── 05-Reference/                   ROADMAP.md, this page, VERIFICATION.md (raw evidence)
└── 06-Design/                      CANVA_LINKS.md
```

Key artifacts:

| Item | Link |
| :--- | :--- |
| TiltSecret wallpaper (.bmp, 7.7 MB) | https://drive.google.com/file/d/1YQfdHlRLe-b_08nuhxqOglHpI57WhLja/view |
| TiltSecret calibration target (.bmp) | https://drive.google.com/file/d/1O3Zc1HcVxFmsI23BAq8-43hlSKS02I8G/view |
| Graze-view render (.png) | https://drive.google.com/file/d/1z2Zr_NluaUUovihgVo18nvitM9e8knJ3/view |
| Flat / tilted comparison (.png) | https://drive.google.com/file/d/1FfTrIV-erZHdsBzkUuTFxh--X5E86Duk/view |
| ChirpDrop frame (.wav) | https://drive.google.com/file/d/1R0T-63HBkJCoUeIIuCjnm_8-p4xZFac_/view |
| ChirpDrop spectrogram (.png) | https://drive.google.com/file/d/1MoHMXWOPkwsjNGBABquxXhPb8osReujn/view |

## 2. OneDrive — the minimum-info copy

**`Brainstorm — Briefs (minimal)`** — three files, nothing else:

* `00-START-HERE.md` — one-screen overview plus the Drive links
* `TiltSecret — Brief.md`
* `ChirpDrop — Brief.md`

Folder: <https://onedrive.live.com?cid=C341C32155B16CE6&id=C341C32155B16CE6!s7853421a729149f7a5c39cdda2b65c37>

Why a *second, smaller* copy: Drive is the working vault (markdown renders, images preview, previews
are clickable); OneDrive is the "just tell me what it is" copy that opens on any device without a
Google account.

## 3. Notion — the interactive hub

* **Brainstorm — Project Vault** —
  https://app.notion.com/p/Brainstorm-Project-Vault-445845579bb48131b79fce2a35e827b7
* Child pages: **TiltSecret — anamorphic lockscreen engine**,
  **ChirpDrop — acoustic data modem**

The hub holds the status table, the run commands and the open questions (roadmap items as to-dos).

## 4. Canva — visuals

* Folder **Brainstorm — Concept Visuals**
* `TiltSecret — lockscreen poster (1080×1920)` (design `DAHfGoZ9vDA`)
* `ChirpDrop — cover (1080×1080)` (design `DAHfGs4qMHg`)

Canva's API can create and export designs but cannot fill text into a normal design, so these are
correctly sized canvases ready for a human to finish: drop in `preview_tilt_graze_view.png` or
`spectrogram.png` from Drive as the background and add type on top.

## 5. Repository

The same tree lives in git (`xpdev3/Brainstorm`, branch `arena/2d6fc56b-brainstorm`), including
`tools/tiltsecret_ref.py` and `tools/chirpdrop_ref.py` — the independent Python mirrors that produced
every binary artifact here and verified the maths.

## Reproducing any artifact

```bash
# wallpaper + previews
python3 tools/tiltsecret_ref.py --wpx 1080 --hpx 2400 --cw 900 \
  --text "STAY CURIOUS" --out out.bmp --png flat.png --tilt-png tilt.png

# frame + spectrogram (and full self-test)
python3 tools/chirpdrop_ref.py --out transmission.wav --spectrogram spec.png
```

Both scripts are self-verifying: they assert the BMP header, the projection round trip, the Hamming
code and the noisy round trip before they exit 0.
