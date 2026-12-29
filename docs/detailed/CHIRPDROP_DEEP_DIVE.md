# ChirpDrop — project deep dive

*An air-gapped acoustic data modem built from first principles.*

---

## Vision and mobile utility

Phones have speakers and microphones, yet cross-device communication without internet, Bluetooth
pairing or a matching OS is still clumsy. ChirpDrop turns sound into a physical cable: it encodes text
or credentials into an acoustic transmission, synthesises a raw uncompressed `.wav` with pure maths,
and plays it through the speaker. A second phone records the sound, and a Core Java decoder analyses
the samples with custom DSP to recover the original text without bit rot.

Zero external libraries. No `javax.sound.*`. No networking stack. No Android-specific packages. It
runs anywhere standard Java runs — Termux on Android, a laptop terminal, a Raspberry Pi.

## Maths and algorithms

```
[Raw text]
     |
     v
[Nibble split (4-bit)] --> [Hamming(7,4) encoding]
     |
     v
[WAV header + samples] <-- [Phase-continuous BFSK modulation]
```

### A. Digital modulation — binary FSK

| Bit | Tone |
| :--- | :--- |
| `0` (space) | 1200 Hz |
| `1` (mark) | 2400 Hz |
| preamble | 1800 Hz |

A naive generator restarts `sin()` every symbol, and each restart is a step discontinuity — a click.
A click is broadband, so it sprays energy into the two bins we are trying to measure and corrupts the
next symbol. ChirpDrop accumulates phase:

```
theta_n = theta_(n-1) + 2*pi*f*dt
x[n]    = A * sin(theta_n)
```

with `dt = 1/sampleRate`, so the frequency changes but the waveform never jumps.

### B. Error correction — Hamming(7,4)

Room reverberation, speaker distortion and ambient noise all flip bits. Every byte is split into two
nibbles `d1..d4`, and three parity bits are appended:

```
p1 = d1 ^ d2 ^ d4      p2 = d1 ^ d3 ^ d4      p3 = d2 ^ d3 ^ d4
```

On the receiving side the syndrome `s1,s2,s3` identifies the exact index of a flipped bit and repairs
it in place — no retransmission. Verified exhaustively: all 16 nibbles and all 112 single-bit
corruptions recover cleanly.

### C. Demodulation — the Goertzel algorithm

An FFT computes the whole spectrum in O(N log N) when we only care about three bins. Goertzel is a
single-bin IIR filter at O(N) with two registers:

```
s[n]  = x[n] + 2*cos(omega)*s[n-1] - s[n-2]
power = s[n-1]^2 + s[n-2]^2 - 2*cos(omega)*s[n-1]*s[n-2]
```

with `omega = 2*pi*f_target/sampleRate`.

## Wire protocol frame

| Segment | Length | Purpose |
| :--- | :--- | :--- |
| Preamble | 16 symbols | steady 1800 Hz tone: wakes the receiver, sets the energy baseline |
| Barker sync | 7 bits | `1110010` for sample-accurate frame alignment (autocorrelation sidelobes ≤ 1) |
| Length | 14 bits | payload length in bytes (one Hamming word-pair) |
| Payload | N × 14 bits | message bytes, nibble-split and Hamming-encoded |
| Checksum | 14 bits | `sum(payload) mod 256` for end-to-end verification |

25 baud (40 ms per symbol), 16 kHz mono, 16-bit. A 17-byte key is 11.56 s of audio; the ceiling is
255 bytes.

## How to run it on a phone

**Option A — Termux (Android)**

```bash
pkg install openjdk-17
javac ChirpDrop.java
java ChirpDrop
termux-media-player play transmission.wav
```

**Option B — air-gapped transfer between two phones**

1. Transmitter phone: `encodeToWav()` synthesises `transmission.wav`; play it at ~70 % volume.
2. Receiver phone: any plain voice recorder, uncompressed WAV, noise suppression OFF, placed near the
   speaker.
3. Feed the recording to `decodeFromWav()`. The Barker correlator finds the offset, Goertzel recovers
   the symbols, Hamming(7,4) repairs isolated flips, the checksum refuses silently wrong text.

## Why this proves technical mastery

* **Core Java purity** — no `javax.sound.*`, no `java.nio.ByteBuffer`, no DSP framework. Every byte
  and every sample is computed by hand.
* **Low-level binary architecture** — a canonical 44-byte little-endian RIFF/WAVE header assembled
  with explicit shifts and masks, both written and parsed (chunk walking, not a fixed 44-byte
  assumption).
* **Algorithmic DSP** — an O(N) Goertzel single-bin filter instead of a heavyweight FFT.
* **Information theory** — Hamming(7,4) applied to raw nibbles for self-healing transmission, plus a
  modular checksum as the last line of defence.

## Roadmap

1. 4-FSK (two bits per symbol) to double throughput without touching the frame layout.
2. A linear chirp instead of a fixed preamble, so timing recovery survives heavy room echo.
3. Reed–Solomon as an outer layer for burst errors (a hand clap, a chair scrape).
