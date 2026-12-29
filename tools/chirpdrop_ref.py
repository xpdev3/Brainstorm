#!/usr/bin/env python3
"""
ChirpDrop reference implementation (Python mirror of ChirpDrop.java).

This is an *independent* implementation of the same wire protocol and DSP, used to:

  1. generate the playable transmission.wav shipped in releases/,
  2. prove the round trip (clean, noisy, and single-bit-corruption cases),
  3. draw a spectrogram PNG of the frame with no third-party libraries.

Usage
-----
    python3 tools/chirpdrop_ref.py                          # round-trip self test
    python3 tools/chirpdrop_ref.py --encode "HI" out.wav    # write a WAV
    python3 tools/chirpdrop_ref.py --decode out.wav         # decode a WAV
"""

import argparse
import math
import os
import random
import struct
import sys
import zlib

SAMPLE_RATE = 16000
SAMPLES_PER_BIT = 640
F_PRE, F_ZERO, F_ONE = 1800.0, 1200.0, 2400.0
PREAMBLE = 16
BARKER = [1, 1, 1, 0, 0, 1, 0]
AMPLITUDE = 12000
RAMP = 48
TWO_PI = 2.0 * math.pi


# ------------------------------------------------------------------ Hamming(7,4)

def ham_encode(nibble):
    d1, d2, d3, d4 = (nibble >> 3) & 1, (nibble >> 2) & 1, (nibble >> 1) & 1, nibble & 1
    p1, p2, p3 = d1 ^ d2 ^ d4, d1 ^ d3 ^ d4, d2 ^ d3 ^ d4
    return (p1 << 6) | (p2 << 5) | (d1 << 4) | (p3 << 3) | (d2 << 2) | (d3 << 1) | d4


def ham_decode(codeword):
    """Returns (nibble, corrected_bits)."""
    c = codeword & 0x7F
    p1, p2 = (c >> 6) & 1, (c >> 5) & 1
    d1, p3 = (c >> 4) & 1, (c >> 3) & 1
    d2, d3, d4 = (c >> 2) & 1, (c >> 1) & 1, c & 1
    s1 = p1 ^ d1 ^ d2 ^ d4
    s2 = p2 ^ d1 ^ d3 ^ d4
    s3 = p3 ^ d2 ^ d3 ^ d4
    pos = s1 + (s2 << 1) + (s3 << 2)
    fixed = 0
    if pos:
        c ^= 1 << (7 - pos)
        fixed = 1
    return (((c >> 4) & 1) << 3) | (((c >> 2) & 1) << 2) | (((c >> 1) & 1) << 1) | (c & 1), fixed


# ------------------------------------------------------------------ modulator

def envelope(i, length):
    if i < RAMP:
        return 0.5 * (1.0 - math.cos(math.pi * i / RAMP))
    if i > length - RAMP:
        return 0.5 * (1.0 - math.cos(math.pi * (length - i) / RAMP))
    return 1.0


def modulate(payload: bytes):
    bits = []                                        # (frequency, envelope?) per symbol
    n = len(payload)
    if n > 255:
        raise ValueError("payload must be <= 255 bytes")
    total_bits = PREAMBLE + len(BARKER) + 14 + 14 * n + 14
    pcm = [0.0] * (total_bits * SAMPLES_PER_BIT)
    phase = 0.0

    # continuous preamble tone
    pre_len = PREAMBLE * SAMPLES_PER_BIT
    inc = TWO_PI * F_PRE / SAMPLE_RATE
    for i in range(pre_len):
        pcm[i] = math.sin(phase) * AMPLITUDE * envelope(i, pre_len)
        phase += inc
        if phase > TWO_PI:
            phase -= TWO_PI

    symbols = list(BARKER)
    for value in [n] + list(payload) + [sum(payload) & 0xFF]:
        symbols += [(ham_encode((value >> 4) & 0xF) >> i) & 1 for i in range(6, -1, -1)]
        symbols += [(ham_encode(value & 0xF) >> i) & 1 for i in range(6, -1, -1)]

    index = pre_len
    for bit in symbols:
        inc = TWO_PI * (F_ONE if bit else F_ZERO) / SAMPLE_RATE
        for i in range(SAMPLES_PER_BIT):
            pcm[index + i] = math.sin(phase) * AMPLITUDE
            phase += inc
            if phase > TWO_PI:
                phase -= TWO_PI
        index += SAMPLES_PER_BIT
    return [int(round(v)) for v in pcm]


# ------------------------------------------------------------------ Goertzel

def goertzel(samples, offset, length, freq):
    if offset < 0 or offset + length > len(samples):
        return 0.0
    coeff = 2.0 * math.cos(TWO_PI * freq / SAMPLE_RATE)
    s1 = s2 = 0.0
    for i in range(offset, offset + length):
        s = samples[i] + coeff * s1 - s2
        s2 = s1
        s1 = s
    return s1 * s1 + s2 * s2 - coeff * s1 * s2


def detect_bit(pcm, start):
    return goertzel(pcm, start, SAMPLES_PER_BIT, F_ONE) > goertzel(pcm, start, SAMPLES_PER_BIT, F_ZERO)


# ------------------------------------------------------------------ demodulator

def demodulate(pcm):
    step = SAMPLES_PER_BIT // 2
    hit, best_ratio = -1, 0.0
    limit = len(pcm) - SAMPLES_PER_BIT * (PREAMBLE + len(BARKER) + 2)
    for i in range(0, max(0, limit), step):
        p_pre = goertzel(pcm, i, SAMPLES_PER_BIT, F_PRE)
        floor = goertzel(pcm, i, SAMPLES_PER_BIT, F_ZERO) + goertzel(pcm, i, SAMPLES_PER_BIT, F_ONE) + 1.0
        ratio = p_pre / floor
        if ratio > 3.0 and p_pre > 1e5 and ratio > best_ratio:
            hit, best_ratio = i, ratio
    if hit < 0:
        raise ValueError("no preamble found")

    earliest = max(0, hit - PREAMBLE * SAMPLES_PER_BIT)
    best, payload_start = -1e18, None
    for start in range(earliest, hit + 1, 8):
        barker = start + PREAMBLE * SAMPLES_PER_BIT
        if barker + len(BARKER) * SAMPLES_PER_BIT >= len(pcm):
            continue
        score = 0.0
        for k, bit in enumerate(BARKER):
            s = barker + k * SAMPLES_PER_BIT
            p0 = goertzel(pcm, s, SAMPLES_PER_BIT, F_ZERO)
            p1 = goertzel(pcm, s, SAMPLES_PER_BIT, F_ONE)
            score += (p1 - p0) if bit else (p0 - p1)
        if score > best:
            best, payload_start = score, barker + len(BARKER) * SAMPLES_PER_BIT
    if payload_start is None:
        raise ValueError("barker not found")

    cursor = payload_start
    corrected = 0

    def read_byte(pos):
        nonlocal corrected
        word_hi = word_lo = 0
        for i in range(7):
            word_hi = (word_hi << 1) | (1 if detect_bit(pcm, pos + i * SAMPLES_PER_BIT) else 0)
        for i in range(7):
            word_lo = (word_lo << 1) | (1 if detect_bit(pcm, pos + (7 + i) * SAMPLES_PER_BIT) else 0)
        hi, f1 = ham_decode(word_hi)
        lo, f2 = ham_decode(word_lo)
        corrected += f1 + f2
        return (hi << 4) | lo

    length = read_byte(cursor)
    cursor += 14 * SAMPLES_PER_BIT
    if not 0 <= length <= 255:
        raise ValueError("bad length %d" % length)
    data = bytearray()
    checksum = 0
    for _ in range(length):
        value = read_byte(cursor)
        data.append(value)
        checksum = (checksum + value) & 0xFF
        cursor += 14 * SAMPLES_PER_BIT
    received = read_byte(cursor)
    if received != checksum:
        raise ValueError("checksum mismatch: %d != %d (%d repairs)" % (received, checksum, corrected))
    return bytes(data), corrected, best, best_ratio


# ------------------------------------------------------------------ WAV I/O

def write_wav(path, pcm, sample_rate=SAMPLE_RATE):
    data_size = len(pcm) * 2
    with open(path, "wb") as f:
        f.write(b"RIFF" + struct.pack("<I", 36 + data_size) + b"WAVE")
        f.write(b"fmt " + struct.pack("<IHHIIHH", 16, 1, 1, sample_rate, sample_rate * 2, 2, 16))
        f.write(b"data" + struct.pack("<I", data_size))
        f.write(struct.pack("<%dh" % len(pcm), *pcm))


def read_wav(path):
    raw = open(path, "rb").read()
    assert raw[:4] == b"RIFF", "not a RIFF file"
    pos, channels, rate, bits, data_off, data_len = 12, 1, SAMPLE_RATE, 16, None, 0
    while pos + 8 <= len(raw):
        cid = raw[pos:pos + 4]
        size = struct.unpack_from("<I", raw, pos + 4)[0]
        body = pos + 8
        if cid == b"fmt ":
            channels, rate, bits = struct.unpack_from("<H", raw, body + 2)[0], \
                struct.unpack_from("<I", raw, body + 4)[0], struct.unpack_from("<H", raw, body + 14)[0]
        elif cid == b"data":
            data_off, data_len = body, min(size, len(raw) - body)
            break
        pos = body + size + (size & 1)
    if data_off is None:
        raise ValueError("no data chunk")
    frames = data_len // (2 * channels)
    mono = [struct.unpack_from("<h", raw, data_off + i * 2 * channels)[0] for i in range(frames)]
    if rate != SAMPLE_RATE:
        mono = resample(mono, rate, SAMPLE_RATE)
    return mono


def resample(pcm, from_rate, to_rate):
    out_len = int(len(pcm) * to_rate / from_rate)
    ratio = from_rate / to_rate
    out = []
    for i in range(out_len):
        src = i * ratio
        i0 = int(src)
        i1 = min(len(pcm) - 1, i0 + 1)
        frac = src - i0
        out.append(int(pcm[min(i0, len(pcm) - 1)] * (1 - frac) + pcm[i1] * frac))
    return out


def add_noise(pcm, amplitude, seed=20261229):
    rnd = random.Random(seed)
    return [max(-32768, min(32767, v + rnd.randint(-amplitude, amplitude))) for v in pcm]


# ------------------------------------------------------------------ PNG + spectrogram

def write_png(path, rows):
    h, w = len(rows), len(rows[0])
    raw = bytearray()
    for row in rows:
        raw.append(0)
        for px in row:
            raw += bytes(((px >> 16) & 0xFF, (px >> 8) & 0xFF, px & 0xFF))

    def chunk(tag, payload):
        return struct.pack(">I", len(payload)) + tag + payload + \
            struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    open(path, "wb").write(png)


def spectrogram(pcm, out_w=900, out_h=300, f_lo=700, f_hi=2700, bins=100):
    """Goertzel filter bank sweep: time on x, frequency on y."""
    win = SAMPLES_PER_BIT // 2
    cols = out_w
    hop = max(1, (len(pcm) - win) // cols)
    grid = []
    for b in range(bins):
        freq = f_lo + (f_hi - f_lo) * b / (bins - 1)
        row = []
        for c in range(cols):
            p = goertzel(pcm, c * hop, win, freq)
            row.append(p)
        grid.append(row)
    peak = max(max(r) for r in grid) or 1.0
    rows = []
    for b in range(out_h):
        src = grid[min(bins - 1, int((out_h - 1 - b) * bins / out_h))]   # low freq at the bottom
        row = []
        for c in range(cols):
            v = (src[c] / peak) ** 0.45
            # slate palette ramp
            r = int(16 + v * 220)
            g = int(20 + v * 214)
            gg = int(26 + v * 219)
            row.append((min(255, r) << 16) | (min(255, g) << 8) | min(255, gg))
        rows.append(row)
    return rows


# ------------------------------------------------------------------ tests

def test_hamming():
    for nibble in range(16):
        word = ham_encode(nibble)
        got, fixed = ham_decode(word)
        assert got == nibble and fixed == 0, (nibble, got, fixed)
        for bit in range(7):
            got2, fixed2 = ham_decode(word ^ (1 << bit))
            assert got2 == nibble and fixed2 == 1, ("bit", bit, nibble, got2)
    print("[test] Hamming(7,4): all 16 nibbles + all 112 single-bit errors repaired")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--encode")
    ap.add_argument("--decode")
    ap.add_argument("--out", default="transmission.wav")
    ap.add_argument("--spectrogram")
    ap.add_argument("--noise", type=int, default=4000)
    args = ap.parse_args()

    if args.encode:
        pcm = modulate(args.encode.encode("utf-8"))
        write_wav(args.out, pcm)
        print(f"encoded {args.encode!r} -> {args.out}  ({len(pcm)} samples, "
              f"{len(pcm)/SAMPLE_RATE:.2f} s)")
        return 0
    if args.decode:
        data, fixed, score, ratio = demodulate(read_wav(args.decode))
        print(f"decoded {data.decode('utf-8')!r}  ({fixed} repairs, score {score:.3g})")
        return 0

    # self test
    print("ChirpDrop reference self test")
    test_hamming()

    payload = b"SEC-KEY:77A9-F012"
    pcm = modulate(payload)
    write_wav(args.out, pcm)
    secs = len(pcm) / SAMPLE_RATE
    print(f"[frame]  {len(pcm)} samples, {secs:.2f} s, {len(payload)} byte payload")

    data, fixed, score, ratio = demodulate(pcm)
    print(f"[clean]  {data.decode()!r}  repairs={fixed}  barker_score={score:.3g}  "
          f"preamble_ratio={ratio:.1f}")
    assert data == payload

    noisy = add_noise(pcm, args.noise)
    npath = os.path.join(os.path.dirname(args.out) or ".", "transmission_noisy.wav")
    write_wav(npath, noisy)
    data2, fixed2, _, _ = demodulate(noisy)
    print(f"[noise]  +-{args.noise} white noise -> {data2.decode()!r}  repairs={fixed2}")
    assert data2 == payload

    if args.spectrogram:
        write_png(args.spectrogram, spectrogram(pcm))
        print(f"[png]    {args.spectrogram}")

    print("\nRESULT: protocol verified — clean and noisy round trips are bit-exact.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
