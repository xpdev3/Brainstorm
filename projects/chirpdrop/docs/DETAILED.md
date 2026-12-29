# ChirpDrop — detailed design

The README gives the shape. This document gives the reasons: why continuous phase, why Goertzel,
why Hamming(7,4), what breaks, and what the measured numbers are.

---

## 1. Why sound at all

Every phone already has a speaker, a microphone and a speaker grille. Sound needs no pairing
handshake, no radio, no permission dialog, and works between an Android and an iPhone, or between a
phone and a laptop, or through an air gap. The channel is terrible — narrow, noisy, reverberant — so
the interesting part is making a robust link out of it with nothing but arithmetic.

## 2. Modulation: continuous-phase BFSK

Two tones, chosen because they are central in the speech band and far apart relative to the symbol
rate:

| Symbol | Frequency | Period at 16 kHz |
| :--- | :--- | :--- |
| `0` (space) | 1200 Hz | 13.3 samples |
| `1` (mark) | 2400 Hz | 6.7 samples |
| preamble | 1800 Hz | 8.9 samples |

Symbol length is 640 samples (40 ms). That is 5–10 cycles of the tone per symbol, which is enough for
a narrow Goertzel bin to resolve the frequency, and long enough that a typical 200–400 ms room
reflection lands inside the same or the next symbol instead of smearing across many.

### 2.1 The phase problem

The naive generator is `sin(2π f t)` restarted at every symbol. At a symbol boundary the waveform
jumps from wherever the previous tone was to zero-phase of the next tone. That step is a
discontinuity: a click. A click is an impulse, and an impulse is broadband — it sprays energy into
every bin, including the two we are about to measure, so a symbol right after a transition is the one
most likely to be misread.

The fix is to treat the phase as state:

```
theta = 0
for each sample:
    x[n]  = A * sin(theta) * envelope(n)
    theta = theta + 2*pi*f/SAMPLE_RATE      (mod 2*pi)
    f     = the current symbol's frequency
```

The frequency changes; the phase does not jump. On top of that, the preamble is amplitude-ramped with
a raised cosine at both ends (48 samples), so even the start and end of the transmission are smooth.

## 3. Framing: preamble + Barker

The receiver knows nothing about when the transmission started, so the frame opens with 16 symbols
(640 ms) of 1800 Hz. 1800 Hz is neither data tone, so "energy at 1800 dominates both 1200 and 2400"
is an unambiguous *here be a frame* signal, independent of message content.

Next comes the 7-bit Barker word `1110010`. A Barker code has the property that no shifted copy of it
matches itself well: the autocorrelation sidelobes are at most 1. Practically, this means the
receiver can locate the exact symbol boundary and then trust it for the next 14·N bits. Without a
sync word you would have to re-detect the boundary at every symbol, and any single bad decision would
shift the whole rest of the frame.

## 4. Error correction: Hamming(7,4)

Air is not a wire. A speaker that clips, a hand moving, a fan switching on — each can flip a symbol.

Every byte is split into two nibbles, and each nibble becomes a 7-bit codeword:

```
p1 = d1 ^ d2 ^ d4
p2 = d1 ^ d3 ^ d4
p3 = d2 ^ d3 ^ d4
codeword = p1 p2 d1 p3 d2 d3 d4      (MSB first on air)
```

Decoding recomputes the three parity checks; the syndrome `s = s1 + 2*s2 + 4*s3` is the *index* of the
flipped bit (1-based, MSB = position 1). Flipping that bit back repairs the codeword — no retransmit,
no round trip.

Cost: 7 bits carry 4, so 75 % overhead per nibble (14 bits per 8-bit byte). Benefit: the minimum
Hamming distance of 3 means *every* single-bit error is corrected, and double-bit errors are detected
(they produce a non-zero syndrome pointing at a third bit, which the checksum then catches).

`tools/chirpdrop_ref.py` brute-forces the claim: all 16 nibbles encode/decode cleanly and all 112
single-bit corruptions (16 nibbles × 7 positions) come back correct.

## 5. Demodulation: Goertzel

We need the power at exactly three frequencies. An FFT would compute hundreds of bins we throw away.
The Goertzel algorithm evaluates one bin with a two-pole IIR recursion:

```
omega = 2*pi*f/fs
coeff = 2*cos(omega)
s1 = s2 = 0
for each sample x:
    s = x + coeff*s1 - s2
    s2 = s1; s1 = s
power = s1*s1 + s2*s2 - coeff*s1*s2
```

That is O(N) with two registers per bin — three bins over a 640-sample window is ~1 900 multiply-adds
per symbol, which is nothing even in a phone terminal emulator.

### 5.1 Sync search

1. **Coarse:** step through the audio in half-symbol hops and score `P(1800) / (P(1200) + P(2400))`.
   Any window inside the preamble scores high; remember the best one.
2. **Fine:** the preamble is exactly 16 symbols long, so the frame start is somewhere in
   `[hit − 16 symbols, hit]`. Try every 8-sample candidate, and for each one score the following
   Barker symbols with `P(mark) − P(space)` (negated for the zeros). The best score wins.
3. **Decode:** from the end of the Barker word, read 7-bit codewords, repair, and check the trailing
   checksum.

Step 2 costs ~1 280 candidates × 7 windows × 2 bins ≈ 11 M operations, well under a second in Java.

## 6. WAV by hand

Both directions are written from scratch so the program never touches `javax.sound`:

* **Write:** canonical 44-byte header — `RIFF`, size, `WAVE`, `fmt ` (16, PCM=1, mono=1, rate,
  byteRate = rate×2, blockAlign 2, bits 16), `data`, size — then little-endian 16-bit samples.
* **Read:** walk the chunk list properly (`fmt ` for channels/rate/bits, `data` for samples), take the
  left channel when stereo, and linearly resample if the recorder used something other than 16 kHz.
  The 44-byte assumption breaks on real recordings (phones add `LIST`/`fact` chunks), which is exactly
  why the reader walks chunks instead.

## 7. Measured

```
payload      "SEC-KEY:77A9-F012"  (17 bytes)
frame        184 960 samples = 11.56 s @ 16 kHz mono
header       44 bytes, data 369 920 bytes (matches file length exactly)
decode       'SEC-KEY:77A9-F012', 0 repairs, barker score 1.03e14
+/-4000      'SEC-KEY:77A9-F012', 0 repairs   (noise amplitude ~1/3 of the signal)
Hamming      all 16 nibbles + all 112 single-bit errors repaired
```

## 8. Capacity and failure modes

| Question | Answer |
| --- | --- |
| How long is a frame? | `(16 + 7 + 14 + 14N + 14) * 40 ms`; N = 17 → 11.56 s |
| Max payload | 255 bytes (one length byte) |
| Throughput | ~2 bytes/s of audio, ~1.7 bytes/s wall clock once you add playback |
| What breaks it | AGC / noise suppression, recording far too hot (clipping), sample-rate conversion to 8 kHz, heavy reverb in a large room, or starting the recording after the preamble |
| What repairs it | Hamming(7,4) for isolated flips; the checksum refuses to return silently wrong text |

## 9. Roadmap (see docs/reference/ROADMAP.md)

Multi-tone (4-FSK) to double throughput, a chirp-based timing preamble for rooms with echo, and an
optional Reed–Solomon outer layer for burst errors.
