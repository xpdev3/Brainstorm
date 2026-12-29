# Canva — visuals

Folder: **Brainstorm — Concept Visuals** (Canva projects folder)

| Design | Size | Purpose | Design ID |
| :--- | :--- | :--- | :--- |
| TiltSecret — lockscreen poster | 1080 × 1920 | phone-shaped poster; drop `preview_tilt_graze_view.png` in as the background and set "STAY CURIOUS" in a pixel or grotesk face | `DAHfGoZ9vDA` |
| ChirpDrop — cover | 1080 × 1080 | square cover for a repo card or post; background `spectrogram.png`, overlay the frame diagram from `docs/PROTOCOL.md` | `DAHfGs4qMHg` |

## How to finish them in two minutes

1. Open the design in Canva.
2. Upload → pick the matching PNG from the Drive `assets/` folder:
   * TiltSecret → `preview_tilt_graze_view.png` (the render that shows the illusion working)
   * ChirpDrop → `spectrogram.png` (the frame, 700 Hz bottom → 2700 Hz top)
3. Send it to the back, then add type:
   * TiltSecret: title `TiltSecret`, subtitle `the anamorphic lockscreen illusion engine`,
     caption `look along the glass from the charging port`.
   * ChirpDrop: title `ChirpDrop`, subtitle `an air-gapped acoustic modem`,
     caption `1200 / 1800 / 2400 Hz · Hamming(7,4) · 25 baud`.
4. Palette: slate `#10141A`, panel `#1E2633`, band `#243247`, ink `#EAEFF5` (the same four colours the
   wallpaper engine uses, so the marketing matches the artifact).

## Export

PNG for posts, PDF for print. Canva's API can start an export job (`create_export_job`), but the
designs above are intentionally left as editable canvases rather than flattened images — the artwork
already exists in Drive, the Canva file is where it gets composed.
