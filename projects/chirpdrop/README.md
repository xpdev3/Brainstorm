# ChirpDrop

**An air-gapped acoustic data modem.** Text in, sound out, text back — between two phones that share
no network, no pairing, no app, and possibly no operating system in common.

![frame spectrogram](assets/spectrogram.png)

*A real frame, 700 Hz at the bottom to 2700 Hz at the top: the 1800 Hz preamble on the left, then the
Barker sync, then the payload hopping between 1200 Hz and 2400 Hz. Every vertical seam is one symbol
(40 ms).*

## The idea

Phones all have a speaker and a microphone. ChirpDrop encodes a secret into a raw `.wav` with
continuous-phase binary FSK, plays it, records it on a second phone, and demodulates the recording
with a Goertzel filter bank plus Hamming(7,4) error correction. No `javax.sound`, no networking, no
libraries — just `java.io`, `double` maths and bits.

## Quick start

```bash
cd src
javac ChirpDrop.java
java ChirpDrop                                  # self test with a clean + noisy round trip
java ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
termux-media-player play out.wav                # Android
java ChirpDrop decode recording.wav
```

## Frame

```
PREAMBLE            BARKER          LENGTH            PAYLOAD              CHECKSUM
16 symbols          7 bits          14 bits           N x 14 bits          14 bits
1800 Hz, 640 ms     1110010         byte count        Hamming(7,4) per byte  8-bit sum
```

25 baud (40 ms per symbol), 16 kHz mono, 16-bit. A 17-byte key is 11.56 s. Capacity: 255 bytes.

## Numbers that matter

| Quantity | Value |
| :--- | :--- |
| sample rate | 16 000 Hz (safe on every phone, still far above Nyquist for 2.4 kHz) |
| symbol length | 640 samples = 40 ms = 25 baud (deliberately slow: survives room echo) |
| tones | space 1200 Hz, preamble 1800 Hz, mark 2400 Hz |
| coding | Hamming(7,4): 57 % overhead, repairs any single flipped bit per 7 |
| verified | all 16 nibbles and all 112 single-bit corruptions repaired; clean and ±4000-noise frames decode bit-exact |

## Files

| Path | What |
| :--- | :--- |
| `src/ChirpDrop.java` | modulator, demodulator, Hamming, Goertzel, WAV I/O, CLI — one file |
| `docs/DETAILED.md` | why continuous phase, why Goertzel, coding theory, limits |
| `docs/PROTOCOL.md` | bit-exact frame layout, timings, capacity maths, failure modes |
| `releases/transmission.wav` | a real frame you can play at another phone right now |
| `assets/spectrogram.png` | the same frame as a picture |

## Honest limitations

* Slow on purpose: ~2 bytes per second of audio.
* A recorder that applies noise suppression or automatic gain control wrecks FSK. Use a plain voice
  recorder, WAV/16-bit, and turn off "AI noise reduction".
* Sample-rate mismatch is handled by linear resampling; clock drift within one file is not.
* It is not encryption. It is a *courier*: sound cannot be sniffed from the next room, but it can be
  recorded by anyone in the room.

MIT licensed.
