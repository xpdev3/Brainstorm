# Roadmap

Work that is designed but not built. Each item names the change, the difficulty and what it buys.

## TiltSecret

| # | Upgrade | Change | Buys | Effort |
| --- | --- | --- | --- | --- |
| T1 | **Dual-tilt checkerboard** | Interleave odd/even pixel columns; half the columns computed for the port view, half for a 90° right-edge view | two different messages on one lockscreen | M |
| T2 | **Stealth theme pack** | pre-emphasise the palette per viewing angle; dither ink with the band rhythm | smaller straight-on ghost | S |
| T3 | **Glyph/matrix canvas** | accept an ASCII art file or a matrix as the canvas instead of text | signatures, badges, stego-QR | S |
| T4 | **PNG output** | add a tiny PNG writer (zlib store + CRC32) next to the BMP writer | no gallery conversion, smaller files | M |
| T5 | **Web preview** | port `Projector` to a single HTML canvas page | tune `d/h` without re-rendering a BMP | M |

## ChirpDrop

| # | Upgrade | Change | Buys | Effort |
| --- | --- | --- | --- | --- |
| C1 | **4-FSK** | four tones, 2 bits per symbol; frame layout unchanged | 2× throughput at the same robustness | S |
| C2 | **Chirp preamble** | replace the fixed 1800 Hz preamble with a linear chirp; correlate by matched filter | survives rooms with heavy echo | M |
| C3 | **Reed–Solomon outer layer** | RS(255,223) over the payload, Hamming stays inner | recovers burst errors (clap, scrape) | L |
| C4 | **Live capture** | read raw PCM from stdin so `arecord`/`termux-microphone-record` can stream in | no manual file shuffle | S |
| C5 | **Two-way handshake** | ACK tone (1500 Hz) after a valid frame, retransmit on silence | reliable transfer over a lossy channel | M |

## Cross-project

| # | Item |
| --- | --- |
| X1 | One launcher script (`brainstorm.sh`) that compiles both tools and prints a menu. |
| X2 | Shared `docs/` site generated from these markdown files. |
| X3 | CI job that runs the two Python mirrors and diffs the artifacts byte-for-byte. |
