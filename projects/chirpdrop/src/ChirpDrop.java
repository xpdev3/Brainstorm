import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Random;

/**
 * ChirpDrop — an air-gapped acoustic data modem built from first principles.
 *
 * <p>Text goes in, a 16 kHz / 16-bit mono WAV comes out. A phone plays it; another phone records it;
 * this program demodulates the recording back to text. No {@code javax.sound}, no networking, no
 * third-party DSP library: only {@code java.io}, arrays, bitwise maths and trigonometry.</p>
 *
 * <h2>Wire protocol</h2>
 * <pre>
 *   Preamble   16 symbols @1800 Hz     wakes the receiver, sets the energy baseline
 *   Barker      7 bits   1110010       sample-accurate frame alignment
 *   Length     14 bits                 payload length in bytes (one Hamming(7,4) byte)
 *   Payload    N x 14 bits             each byte = two 7-bit Hamming(7,4) codewords
 *   Checksum   14 bits                 (sum of payload bytes) mod 256
 * </pre>
 *
 * <h2>Why continuous phase</h2>
 * Switching frequency mid-waveform normally steps the phase, which makes a click. A click is a
 * broadband impulse: it smears energy into the 1200/2400 Hz bins and corrupts the neighbouring
 * symbols. So the modulator carries {@code theta} across every symbol boundary and only ever
 * applies a short raised-cosine amplitude ramp, which is spectrally narrow.
 *
 * <h2>Why Goertzel instead of an FFT</h2>
 * We only need three bins (1200, 1800, 2400 Hz). The Goertzel recurrence gives one bin in O(N) with
 * two registers instead of an O(N log N) transform over the whole spectrum.
 *
 * <pre>
 * javac ChirpDrop.java
 * java ChirpDrop                                   # built-in round-trip self test
 * java ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
 * java ChirpDrop decode out.wav
 * java ChirpDrop selftest --noise 4000             # prove Hamming(7,4) repairs errors
 * </pre>
 */
public final class ChirpDrop {

    // ---------------------------------------------------------------- parameters
    public static final int SAMPLE_RATE = 16000;      // 16 kHz: safe on every phone
    public static final int SAMPLES_PER_BIT = 640;    // 40 ms per symbol = 25 baud
    public static final double FREQ_PREAMBLE = 1800.0;
    public static final double FREQ_ZERO = 1200.0;
    public static final double FREQ_ONE = 2400.0;
    public static final int PREAMBLE_SYMBOLS = 16;
    static final int[] BARKER = {1, 1, 1, 0, 0, 1, 0};
    static final int AMPLITUDE = 12000;               // ~ -8.7 dBFS, leaves headroom
    static final int RAMP_SAMPLES = 48;               // raised-cosine edge, kills clicks
    static final double TWO_PI = 2.0 * Math.PI;

    private ChirpDrop() {
    }

    // ================================================================= TRANSMITTER

    /** Modulates {@code message} into a WAV file at {@code path}. */
    public static void encodeToWav(String message, String path) throws IOException {
        byte[] payload = message.getBytes("UTF-8");
        if (payload.length > 255) {
            throw new IllegalArgumentException("Message is " + payload.length
                    + " bytes; the length field allows at most 255.");
        }
        short[] pcm = modulate(payload);
        writeWav(path, pcm);
    }

    /** Builds the full PCM waveform (preamble, sync, header, payload, checksum). */
    public static short[] modulate(byte[] payload) {
        // 16 preamble symbols + 7 Barker + 14 length + 14*N payload + 14 checksum
        int totalSymbols = PREAMBLE_SYMBOLS + BARKER.length + 14 + payload.length * 14 + 14;
        short[] pcm = new short[totalSymbols * SAMPLES_PER_BIT];
        double phase = 0.0;

        // A. steady preamble tone (one continuous 1800 Hz burst, ramped only at the edges)
        int preambleSamples = PREAMBLE_SYMBOLS * SAMPLES_PER_BIT;
        double inc = TWO_PI * FREQ_PREAMBLE / SAMPLE_RATE;
        for (int i = 0; i < preambleSamples; i++) {
            double env = envelope(i, preambleSamples);
            pcm[i] = (short) (Math.sin(phase) * AMPLITUDE * env);
            phase += inc;
            if (phase > TWO_PI) {
                phase -= TWO_PI;
            }
        }

        // B. Barker sync word, C. length byte, D. payload, E. checksum
        int index = preambleSamples;
        for (int i = 0; i < BARKER.length; i++) {
            phase = emitBit(pcm, index, BARKER[i], phase);
            index += SAMPLES_PER_BIT;
        }

        int checksum = 0;
        phase = emitHammingByte(pcm, index, payload.length, phase);
        index += 14 * SAMPLES_PER_BIT;
        for (int i = 0; i < payload.length; i++) {
            phase = emitHammingByte(pcm, index, payload[i] & 0xFF, phase);
            index += 14 * SAMPLES_PER_BIT;
            checksum = (checksum + (payload[i] & 0xFF)) & 0xFF;
        }
        emitHammingByte(pcm, index, checksum, phase);

        return pcm;
    }

    /** Raised-cosine fade-in/out so symbol edges never click. */
    private static double envelope(int i, int length) {
        if (i < RAMP_SAMPLES) {
            return 0.5 * (1.0 - Math.cos(Math.PI * i / RAMP_SAMPLES));
        }
        if (i > length - RAMP_SAMPLES) {
            return 0.5 * (1.0 - Math.cos(Math.PI * (length - i) / RAMP_SAMPLES));
        }
        return 1.0;
    }

    /** Emits one FSK symbol, carrying the phase forward. Returns the new phase. */
    private static double emitBit(short[] pcm, int start, int bit, double startPhase) {
        double freq = (bit == 1) ? FREQ_ONE : FREQ_ZERO;
        double inc = TWO_PI * freq / SAMPLE_RATE;
        double phase = startPhase;
        for (int i = 0; i < SAMPLES_PER_BIT; i++) {
            pcm[start + i] = (short) (Math.sin(phase) * AMPLITUDE);
            phase += inc;
            if (phase > TWO_PI) {
                phase -= TWO_PI;
            }
        }
        return phase;
    }

    private static double emitHammingByte(short[] pcm, int start, int value, double phase) {
        int high = (value >> 4) & 0x0F;
        int low = value & 0x0F;
        phase = emitCodeword(pcm, start, encodeHamming74(high), phase);
        phase = emitCodeword(pcm, start + 7 * SAMPLES_PER_BIT, encodeHamming74(low), phase);
        return phase;
    }

    private static double emitCodeword(short[] pcm, int start, int codeword, double phase) {
        double p = phase;
        for (int i = 6; i >= 0; i--) {              // MSB first
            int bit = (codeword >> i) & 1;
            p = emitBit(pcm, start, bit, p);
            start += SAMPLES_PER_BIT;
        }
        return p;
    }

    // ================================================================= RECEIVER

    /** Demodulates a recorded WAV back into text. */
    public static String decodeFromWav(String path) throws IOException {
        short[] pcm = readWav(path);
        DecodeResult result = demodulate(pcm);
        return result.text;
    }

    /** Full decode with diagnostics. */
    public static DecodeResult demodulate(short[] pcm) throws IOException {
        // 1. find a window where 1800 Hz clearly dominates: that is somewhere in the preamble
        int scanStep = SAMPLES_PER_BIT / 2;
        int preambleHit = -1;
        double bestRatio = 0.0;
        for (int i = 0; i + SAMPLES_PER_BIT * (PREAMBLE_SYMBOLS + BARKER.length + 2) < pcm.length; i += scanStep) {
            double pPre = goertzelPower(pcm, i, SAMPLES_PER_BIT, FREQ_PREAMBLE);
            double pZero = goertzelPower(pcm, i, SAMPLES_PER_BIT, FREQ_ZERO);
            double pOne = goertzelPower(pcm, i, SAMPLES_PER_BIT, FREQ_ONE);
            double floor = pZero + pOne + 1.0;
            double ratio = pPre / floor;
            if (ratio > 3.0 && pPre > 1.0e5 && ratio > bestRatio) {
                bestRatio = ratio;
                preambleHit = i;
            }
        }
        if (preambleHit < 0) {
            throw new IOException("Signal not found: no 1800 Hz preamble above the noise floor.");
        }

        // 2. the preamble is exactly PREAMBLE_SYMBOLS long, so the frame start is somewhere in
        //    [hit - 16 symbols, hit]. Score every candidate against the Barker word.
        int earliest = Math.max(0, preambleHit - PREAMBLE_SYMBOLS * SAMPLES_PER_BIT);
        int payloadStart = -1;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int start = earliest; start <= preambleHit; start += 8) {
            int barkerStart = start + PREAMBLE_SYMBOLS * SAMPLES_PER_BIT;
            int end = barkerStart + BARKER.length * SAMPLES_PER_BIT;
            if (end >= pcm.length) {
                continue;
            }
            double score = 0.0;
            for (int k = 0; k < BARKER.length; k++) {
                int s = barkerStart + k * SAMPLES_PER_BIT;
                double pZero = goertzelPower(pcm, s, SAMPLES_PER_BIT, FREQ_ZERO);
                double pOne = goertzelPower(pcm, s, SAMPLES_PER_BIT, FREQ_ONE);
                score += (BARKER[k] == 1) ? (pOne - pZero) : (pZero - pOne);
            }
            if (score > bestScore) {
                bestScore = score;
                payloadStart = barkerStart + BARKER.length * SAMPLES_PER_BIT;
            }
        }
        if (payloadStart < 0) {
            throw new IOException("Framing error: Barker sync 1110010 not found.");
        }

        // 3. payload length (one Hamming byte = 14 bits)
        int cursor = payloadStart;
        int corrected = 0;
        int lengthByte = decodeHammingByte(pcm, cursor);
        corrected += lastCorrections;
        cursor += 14 * SAMPLES_PER_BIT;
        if (lengthByte < 0 || lengthByte > 255) {
            throw new IOException("Corrupt header: impossible length " + lengthByte);
        }

        // 4. payload, with single-bit repair per codeword
        byte[] data = new byte[lengthByte];
        int checksum = 0;
        for (int i = 0; i < lengthByte; i++) {
            int value = decodeHammingByte(pcm, cursor);
            corrected += lastCorrections;
            data[i] = (byte) value;
            checksum = (checksum + (value & 0xFF)) & 0xFF;
            cursor += 14 * SAMPLES_PER_BIT;
        }

        // 5. checksum
        int transmitted = decodeHammingByte(pcm, cursor);
        corrected += lastCorrections;
        if (transmitted != checksum) {
            throw new IOException("Checksum mismatch: computed " + checksum + ", received " + transmitted
                    + " (" + corrected + " bit(s) repaired).");
        }
        return new DecodeResult(new String(data, "UTF-8"), lengthByte, corrected, bestScore, bestRatio);
    }

    /** Number of single-bit repairs performed by the last {@link #decodeHammingByte} call. */
    private static int lastCorrections = 0;

    private static int decodeHammingByte(short[] pcm, int start) {
        int high = readCodeword(pcm, start);
        int low = readCodeword(pcm, start + 7 * SAMPLES_PER_BIT);
        lastCorrections = 0;
        int h = decodeHamming74Tracked(high);
        int l = decodeHamming74Tracked(low);
        return ((h & 0x0F) << 4) | (l & 0x0F);
    }

    private static int readCodeword(short[] pcm, int start) {
        int word = 0;
        for (int i = 0; i < 7; i++) {
            int bit = detectBit(pcm, start + i * SAMPLES_PER_BIT) ? 1 : 0;
            word = (word << 1) | bit;
        }
        return word;
    }

    /** Maximum-likelihood bit decision for one symbol window. */
    private static boolean detectBit(short[] pcm, int start) {
        double pZero = goertzelPower(pcm, start, SAMPLES_PER_BIT, FREQ_ZERO);
        double pOne = goertzelPower(pcm, start, SAMPLES_PER_BIT, FREQ_ONE);
        return pOne > pZero;
    }

    // ================================================================= DSP + CODING

    /**
     * Goertzel single-bin filter: power of {@code freq} inside one window, in O(length).
     * The recurrence is a two-pole IIR filter evaluated at the target bin.
     */
    public static double goertzelPower(short[] samples, int offset, int length, double freq) {
        if (offset < 0 || offset + length > samples.length) {
            return 0.0;
        }
        double omega = TWO_PI * freq / SAMPLE_RATE;
        double coeff = 2.0 * Math.cos(omega);
        double s1 = 0.0;
        double s2 = 0.0;
        for (int i = 0; i < length; i++) {
            double s = samples[offset + i] + coeff * s1 - s2;
            s2 = s1;
            s1 = s;
        }
        return s1 * s1 + s2 * s2 - coeff * s1 * s2;
    }

    /** Hamming(7,4): 4 data bits -> 7-bit codeword, layout p1 p2 d1 p3 d2 d3 d4. */
    public static int encodeHamming74(int nibble) {
        int d1 = (nibble >> 3) & 1;
        int d2 = (nibble >> 2) & 1;
        int d3 = (nibble >> 1) & 1;
        int d4 = nibble & 1;
        int p1 = d1 ^ d2 ^ d4;
        int p2 = d1 ^ d3 ^ d4;
        int p3 = d2 ^ d3 ^ d4;
        return (p1 << 6) | (p2 << 5) | (d1 << 4) | (p3 << 3) | (d2 << 2) | (d3 << 1) | d4;
    }

    /** Hamming(7,4) decoder: computes the syndrome, repairs one flipped bit, returns the nibble. */
    public static int decodeHamming74(int codeword) {
        lastCorrections = 0;
        return decodeHamming74Tracked(codeword);
    }

    private static int decodeHamming74Tracked(int codeword) {
        int c = codeword & 0x7F;
        int p1 = (c >> 6) & 1;
        int p2 = (c >> 5) & 1;
        int d1 = (c >> 4) & 1;
        int p3 = (c >> 3) & 1;
        int d2 = (c >> 2) & 1;
        int d3 = (c >> 1) & 1;
        int d4 = c & 1;

        int s1 = p1 ^ d1 ^ d2 ^ d4;
        int s2 = p2 ^ d1 ^ d3 ^ d4;
        int s3 = p3 ^ d2 ^ d3 ^ d4;
        int errorPosition = s1 + (s2 << 1) + (s3 << 2);
        if (errorPosition != 0) {
            c ^= (1 << (7 - errorPosition));
            lastCorrections++;
        }
        return (((c >> 4) & 1) << 3) | (((c >> 2) & 1) << 2) | (((c >> 1) & 1) << 1) | (c & 1);
    }

    // ================================================================= WAV I/O

    /** Writes a canonical 44-byte little-endian RIFF/WAVE file, 16-bit mono PCM. */
    public static void writeWav(String path, short[] pcm) throws IOException {
        int dataSize = pcm.length * 2;
        OutputStream out = new FileOutputStream(path);
        try {
            out.write(new byte[]{'R', 'I', 'F', 'F'});
            writeIntLE(out, 36 + dataSize);
            out.write(new byte[]{'W', 'A', 'V', 'E'});
            out.write(new byte[]{'f', 'm', 't', ' '});
            writeIntLE(out, 16);
            writeShortLE(out, 1);                 // PCM
            writeShortLE(out, 1);                 // mono
            writeIntLE(out, SAMPLE_RATE);
            writeIntLE(out, SAMPLE_RATE * 2);     // byte rate
            writeShortLE(out, 2);                 // block align
            writeShortLE(out, 16);                // bits per sample
            out.write(new byte[]{'d', 'a', 't', 'a'});
            writeIntLE(out, dataSize);
            byte[] buf = new byte[dataSize];
            for (int i = 0; i < pcm.length; i++) {
                buf[i * 2] = (byte) (pcm[i] & 0xFF);
                buf[i * 2 + 1] = (byte) ((pcm[i] >> 8) & 0xFF);
            }
            out.write(buf);
        } finally {
            out.close();
        }
    }

    /**
     * Reads a RIFF/WAVE file and returns 16 kHz mono PCM, resampling (linear interpolation) when the
     * recorder wrote a different rate and down-mixing stereo by taking the left channel.
     */
    public static short[] readWav(String path) throws IOException {
        byte[] raw = readAll(path);
        if (raw.length < 44 || raw[0] != 'R' || raw[1] != 'I' || raw[2] != 'F' || raw[3] != 'F') {
            throw new IOException("Not a RIFF file: " + path);
        }
        int pos = 12;
        int channels = 1;
        int sampleRate = SAMPLE_RATE;
        int bits = 16;
        int dataOffset = -1;
        int dataSize = 0;
        while (pos + 8 <= raw.length) {
            String id = "" + (char) raw[pos] + (char) raw[pos + 1] + (char) raw[pos + 2] + (char) raw[pos + 3];
            int size = le32(raw, pos + 4);
            int body = pos + 8;
            if ("fmt ".equals(id)) {
                channels = le16(raw, body + 2);
                sampleRate = le32(raw, body + 4);
                bits = le16(raw, body + 14);
            } else if ("data".equals(id)) {
                dataOffset = body;
                dataSize = Math.min(size, raw.length - body);
                break;
            }
            pos = body + size + (size & 1);
        }
        if (dataOffset < 0) {
            throw new IOException("No data chunk in " + path);
        }
        if (bits != 16) {
            throw new IOException("Only 16-bit PCM is supported (got " + bits + " bit).");
        }

        int frames = dataSize / (2 * Math.max(1, channels));
        short[] mono = new short[frames];
        for (int i = 0; i < frames; i++) {
            int base = dataOffset + i * 2 * channels;
            mono[i] = (short) (le16(raw, base) & 0xFFFF);
        }
        if (sampleRate != SAMPLE_RATE) {
            mono = resample(mono, sampleRate, SAMPLE_RATE);
        }
        return mono;
    }

    /** Linear-interpolation resampler, good enough for 25 baud FSK. */
    public static short[] resample(short[] input, int fromRate, int toRate) {
        int outLength = (int) ((long) input.length * toRate / fromRate);
        short[] out = new short[outLength];
        double ratio = (double) fromRate / toRate;
        for (int i = 0; i < outLength; i++) {
            double src = i * ratio;
            int i0 = (int) src;
            int i1 = Math.min(input.length - 1, i0 + 1);
            double frac = src - i0;
            out[i] = (short) (input[Math.min(i0, input.length - 1)] * (1.0 - frac) + input[i1] * frac);
        }
        return out;
    }

    private static byte[] readAll(String path) throws IOException {
        InputStream in = new FileInputStream(path);
        try {
            byte[] everything = new byte[(int) new java.io.File(path).length()];
            int read = 0;
            while (read < everything.length) {
                int n = in.read(everything, read, everything.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            return everything;
        } finally {
            in.close();
        }
    }

    private static int le16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static int le32(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    private static void writeIntLE(OutputStream out, int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 24) & 0xFF);
    }

    private static void writeShortLE(OutputStream out, int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    // ================================================================= DIAGNOSTICS

    /** Everything the decoder learned about one transmission. */
    public static final class DecodeResult {
        public final String text;
        public final int lengthBytes;
        public final int correctedBits;
        public final double barkerScore;
        public final double preambleRatio;

        DecodeResult(String text, int lengthBytes, int correctedBits, double barkerScore,
                     double preambleRatio) {
            this.text = text;
            this.lengthBytes = lengthBytes;
            this.correctedBits = correctedBits;
            this.barkerScore = barkerScore;
            this.preambleRatio = preambleRatio;
        }

    }

    /** Adds white noise of the given peak amplitude to a copy of the waveform. */
    public static short[] addNoise(short[] pcm, int amplitude, long seed) {
        Random rnd = new Random(seed);
        short[] copy = new short[pcm.length];
        for (int i = 0; i < pcm.length; i++) {
            int v = pcm[i] + rnd.nextInt(2 * amplitude + 1) - amplitude;
            if (v > 32767) {
                v = 32767;
            }
            if (v < -32768) {
                v = -32768;
            }
            copy[i] = (short) v;
        }
        return copy;
    }

    // ================================================================= CLI

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "selftest";
        Banner.print();

        if ("encode".equals(mode)) {
            if (args.length < 3) {
                System.out.println("usage: java ChirpDrop encode \"message\" out.wav");
                return;
            }
            short[] pcm = modulate(args[1].getBytes("UTF-8"));
            writeWav(args[2], pcm);
            System.out.println("  encoded \"" + args[1] + "\" -> " + args[2]);
            System.out.println("  " + pcm.length + " samples, "
                    + (pcm.length / (double) SAMPLE_RATE) + " s, 16 kHz mono");
            return;
        }

        if ("decode".equals(mode)) {
            if (args.length < 2) {
                System.out.println("usage: java ChirpDrop decode recording.wav");
                return;
            }
            DecodeResult r = demodulate(readWav(args[1]));
            System.out.println("  decoded  \"" + r.text + "\"");
            System.out.println("  payload  " + r.lengthBytes + " bytes, "
                    + r.correctedBits + " bit(s) repaired by Hamming(7,4)");
            return;
        }

        // default: end-to-end self test, optionally with noise
        int noise = 0;
        for (int i = 1; i < args.length - 1; i++) {
            if ("--noise".equals(args[i])) {
                noise = Integer.parseInt(args[i + 1]);
            }
        }
        String payload = "SEC-KEY:77A9-F012";
        String file = "transmission.wav";
        System.out.println("  payload   \"" + payload + "\"");
        short[] pcm = modulate(payload.getBytes("UTF-8"));
        writeWav(file, pcm);
        System.out.println("  waveform  " + file + "  " + pcm.length + " samples  "
                + (pcm.length / (double) SAMPLE_RATE) + " s");

        DecodeResult clean = demodulate(readWav(file));
        System.out.println("  clean     \"" + clean.text + "\"  ("
                + clean.correctedBits + " repairs, preamble SNR ratio "
                + round(clean.preambleRatio) + ")");

        if (noise > 0) {
            short[] noisy = addNoise(pcm, noise, 20261229L);
            writeWav("transmission_noisy.wav", noisy);
            DecodeResult r = demodulate(readWav("transmission_noisy.wav"));
            System.out.println("  +noise" + noise + "  \"" + r.text + "\"  ("
                    + r.correctedBits + " repairs)");
        }

        boolean ok = payload.equals(clean.text);
        System.out.println();
        System.out.println(ok ? "  SUCCESS: bit-exact round trip, zero data loss."
                : "  FAILURE: decoded text diverged.");
    }

    private static String round(double v) {
        long x = Math.round(v * 100.0);
        return String.valueOf(x / 100.0);
    }

    /** Console banner. */
    static final class Banner {
        private Banner() {
        }

        static void print() {
            System.out.println("  #####  #     #                             ");
            System.out.println("  #    # #     #  ####  #####  #####  #####  ");
            System.out.println("  #      #     # #    # #    # #    # #    # ");
            System.out.println("  #      ####### #      #    # #    # #    # ");
            System.out.println("  #    # #     # #    # #####  #####  #####  ");
            System.out.println("  #####  #     #  ####  #    # #      #      ");
            System.out.println("  air-gapped acoustic modem  |  " + SAMPLE_RATE / 1000 + " kHz  |  "
                    + SAMPLES_PER_BIT + " samples/bit  |  Hamming(7,4)");
            System.out.println();
        }
    }
}
