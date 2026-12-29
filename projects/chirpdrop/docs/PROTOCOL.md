# ChirpDrop wire protocol (v1)

Bit-exact specification. Everything here is on the air; nothing is implicit.

## 1. Physical layer

| Parameter | Value |
| :--- | :--- |
| Sample rate | 16 000 Hz, mono, 16-bit signed |
| Symbol | 640 samples = 40 ms |
| Symbol rate | 25 baud |
| Mark (bit 1) | 2400 Hz |
| Space (bit 0) | 1200 Hz |
| Preamble tone | 1800 Hz |
| Amplitude | ±12 000 (≈ −8.7 dBFS), raised-cosine ramp of 48 samples at the frame edges |
| Phase | continuous across all symbols; the modulator never restarts `sin()` |

All bits are transmitted MSB-first inside their codeword.

## 2. Frame

```
 offset   segment    symbols   bits     encoding
 ------   ---------  -------   ------   --------------------------------------------
      0   preamble        16       –    steady 1800 Hz
     16   Barker           7       7    constant 1110010
     23   length           2      14    Hamming(7,4) byte, high nibble first
     37   payload         2N      14N   Hamming(7,4) per byte, high nibble first
   37+2N  checksum         2      14    Hamming(7,4) byte = (sum of payload bytes) mod 256
```

Total symbols `S = 16 + 7 + 14 + 14N + 14`; total samples `= 640 * S`.

Example, `N = 17`: `S = 289`, `184 960 samples`, `11.56 s`.

## 3. Codeword layout

```
 bit index (MSB → LSB):   1  2  3  4  5  6  7
 meaning:                 p1 p2 d1 p3 d2 d3 d4
```

with `d1..d4` the nibble MSB→LSB and

```
p1 = d1 ⊕ d2 ⊕ d4
p2 = d1 ⊕ d3 ⊕ d4
p3 = d2 ⊕ d3 ⊕ d4
```

Decoding: `s1 = p1⊕d1⊕d2⊕d4`, `s2 = p2⊕d1⊕d3⊕d4`, `s3 = p3⊕d2⊕d3⊕d4`, error position
`e = s1 + 2s2 + 4s3`, then `bit_e` is flipped (position 1 = MSB). `e = 0` means no error.

## 4. Receiver state machine

```
1  scan half-symbol hops for max P(1800) / (P(1200)+P(2400)+1)      -> "preamble hit"
   accept if ratio > 3 and P(1800) > 1e5
2  for frame_start in [hit - 16 symbols .. hit] step 8:
       score = Σ over 7 Barker bits of (P(mark) - P(space)) * sign(bit)
   keep the frame_start with the highest score
3  payload_start = frame_start + 23 symbols
4  read length byte; if > 255 -> reject
5  read N payload bytes, sum them mod 256
6  read checksum byte; reject the frame on mismatch
7  decode payload as UTF-8
```

Every read is `P(mark) > P(space) ? 1 : 0`, evaluated with a 640-sample Goertzel window.

## 5. Interoperability notes

* A recorder may use 44.1 kHz or 48 kHz. The reader linearly resamples to 16 kHz first; a recording
  whose rate is not a multiple of 16 kHz still decodes because symbols are long relative to the
  resampling error.
* Clipping is fatal near a symbol transition: keep playback at ~70 % volume.
* Recording must start *before* the preamble; the receiver tolerates arbitrary leading silence.
* Trailing silence and other chunks (`LIST`, `fact`, `ID3`) are ignored — the reader walks the chunk
  list instead of assuming a 44-byte header.

## 6. Reference vectors

Worked example for the shipped frame (`releases/transmission.wav`):

```
message       "SEC-KEY:77A9-F012"
length byte   17 = 0x11  -> nibble 0001 -> p1=p2=p3=1 -> codeword 1 1 0 1 0 0 1 (twice)
checksum      sum of the 17 byte values = 1049 = 0x419  ->  0x19
first byte    'S' = 0x53
                high nibble 0101 -> p1=0 p2=1 p3=0 -> codeword 0 1 0 0 1 0 1 = 0x25
                low  nibble 0011 -> p1=1 p2=0 p3=0 -> codeword 1 0 0 0 0 1 1 = 0x43
on air        preamble (16 symbols of 1800 Hz) | 1110010 | 1110101 1110101 | ...
frame length  289 symbols = 184 960 samples = 11.56 s
```

Regenerate and diff at any time — the Python mirror shares no code with the Java:

```bash
python3 tools/chirpdrop_ref.py --encode "SEC-KEY:77A9-F012" /tmp/a.wav
cmp /tmp/a.wav projects/chirpdrop/releases/transmission.wav   # identical bytes
```
