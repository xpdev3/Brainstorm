# ChirpDrop — one-page brief

**What.** An air-gapped acoustic modem. Text → raw `.wav` → speaker → microphone → text. Two phones,
no network, no pairing, no shared app.

**How.** Continuous-phase binary FSK (1200 Hz space, 2400 Hz mark, 1800 Hz preamble) at 25 baud with a
7-bit Barker sync word. Every byte is nibble-split and Hamming(7,4) encoded for single-bit repair. The
receiver uses a Goertzel single-bin filter bank — O(N) per bin, no FFT — then checks a modular checksum.

**Why it stands out.** No `javax.sound.*`, no networking, no libraries: a canonical 44-byte RIFF/WAVE
header is written byte by byte and parsed with a chunk walker, and 16 kHz recordings from any other
sample rate are linearly resampled.

**Run.**

```bash
javac ChirpDrop.java
java ChirpDrop                                  # self test
java ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
java ChirpDrop decode recording.wav
```

**Numbers.** 17-byte key = 184,960 samples = 11.56 s; capacity 255 bytes; Hamming repairs all 16
nibbles / all 112 single-bit corruptions; clean and ±4000-noise frames decode bit-exact.

**Status.** v1.0 — protocol verified, playable frame and spectrogram shipped.

**Where.** `02-ChirpDrop/` in the Drive vault, `04-Briefs/` for this page, Notion hub for the index.
