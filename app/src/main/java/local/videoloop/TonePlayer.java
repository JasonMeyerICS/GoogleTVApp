package local.videoloop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Process;
import android.util.Log;

import java.util.Random;

/**
 * Streams an audio test signal on a background thread through an AudioTrack.
 *
 * Signals:
 *   - Sweep: repeating logarithmic sine sweep, 20 Hz to 20 kHz in 10 s, both channels.
 *   - 1 kHz: steady 1 kHz sine, both channels.
 *   - Pink noise: equal energy per octave, both channels (same RMS as the sine at that level).
 *   - Left / right check: 1 kHz beeps - one beep on the LEFT channel, then two on the RIGHT.
 *   - 5.1 / 7.1 surround check: pink noise steps around the speakers one at a time (front left,
 *     center, front right, surrounds, then a 50 Hz tone on the subwoofer / LFE channel).
 *     {@link #channelLabel()} names the speaker that should be playing, for the on-screen label.
 *     Needs a TV / receiver that accepts multichannel PCM over HDMI; otherwise Android downmixes
 *     it to stereo and every speaker is heard from the front.
 *
 * A/V sync mode ({@link #setAvSync}) overrides the chosen signal with a 1 kHz beep at every whole
 * second of System.nanoTime, measured at the audio output using AudioTrack timestamps, to match
 * the white flash drawn by PatternView.
 *
 * Sine phase is carried across blocks and frequency changes, and beeps have short fades, so there
 * are no clicks. Type and level can be changed while playing.
 */
final class TonePlayer {
    static final int TYPE_SWEEP = 0, TYPE_1K = 1, TYPE_PINK = 2, TYPE_LR = 3, TYPE_51 = 4, TYPE_71 = 5;
    static final String[] TYPE_NAMES = {"Sweep 20 Hz-20 kHz", "1 kHz sine", "Pink noise",
            "Left / right check", "5.1 surround check", "7.1 surround check"};
    /** Selectable levels in dBFS. -18 dBFS is the EBU line-up level. */
    static final int[] LEVELS = {-30, -24, -20, -18, -12, -6};
    static final int DEFAULT_LEVEL_DBFS = -18;

    private static final int START_HZ = 20;
    private static final int END_HZ = 20_000;
    private static final int SWEEP_SECONDS = 10;
    private static final String TAG = "VideoLoop";
    private static final int SAMPLE_RATE = 48_000;
    private static final int BLOCK_FRAMES = 1024;
    /** Measured RMS of the Paul Kellet pink filter below for unit-variance white noise input. */
    private static final double PINK_RMS = 2.98;
    private static final double LFE_HZ = 50;
    /** Surround check: each speaker plays for SPEAKER_ON_S, then SPEAKER_GAP_S of silence. */
    private static final double SPEAKER_ON_S = 2.0, SPEAKER_GAP_S = 0.5;

    // Android interleaves PCM in channel-mask bit order:
    //   5.1: FL FR FC LFE BL BR          7.1: FL FR FC LFE BL BR SL SR
    // Steps go clockwise around the room, subwoofer last.
    private static final int[] SEQ_51 = {0, 2, 1, 5, 4, 3};
    private static final String[] NAMES_51 = {"Front left", "Center", "Front right",
            "Surround right", "Surround left", "Subwoofer (LFE)"};
    private static final int[] SEQ_71 = {0, 2, 1, 7, 5, 4, 6, 3};
    private static final String[] NAMES_71 = {"Front left", "Center", "Front right", "Side right",
            "Rear right", "Rear left", "Side left", "Subwoofer (LFE)"};
    private static final int LFE_SLOT = 3;
    /** Internal signal used while the A/V sync pattern is on screen. */
    private static final int TYPE_AVSYNC = 100;
    /** Output latency assumed until the AudioTrack reports a real timestamp. */
    private static final long FALLBACK_LATENCY_NS = 60_000_000L;

    private volatile boolean running;
    private volatile int type = TYPE_SWEEP;
    private volatile int levelDbfs = DEFAULT_LEVEL_DBFS;
    private volatile String channelLabel = "";
    private volatile boolean avSync;
    private Thread thread;

    static int clampType(int t) { return t >= 0 && t < TYPE_NAMES.length ? t : TYPE_SWEEP; }

    /** True for signals that need an on-screen speaker label. */
    static boolean hasLabel(int t) { return t == TYPE_LR || t == TYPE_51 || t == TYPE_71; }

    void setType(int t) { type = clampType(t); }

    int type() { return type; }

    void setLevel(int dbfs) { levelDbfs = Math.max(-60, Math.min(0, dbfs)); }

    int level() { return levelDbfs; }

    String describe() {
        return (avSync ? "A/V sync beep" : TYPE_NAMES[type]) + ", " + levelDbfs + " dBFS";
    }

    /** While on, play the A/V sync beep instead of the chosen signal. */
    void setAvSync(boolean on) { avSync = on; }

    private int effectiveType() { return avSync ? TYPE_AVSYNC : type; }

    /** Speaker currently playing in the channel checks ("" otherwise). */
    String channelLabel() { return isPlaying() && !avSync && hasLabel(type) ? channelLabel : ""; }

    boolean isPlaying() { return thread != null; }

    void start() {
        if (thread != null) return;
        running = true;
        thread = new Thread(this::run, "TonePlayer");
        thread.start();
    }

    void stop() {
        if (thread == null) return;
        running = false;
        try {
            thread.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        thread = null;
        channelLabel = "";
    }

    private static int channelCount(int t) {
        return t == TYPE_51 ? 6 : t == TYPE_71 ? 8 : 2;
    }

    private static int channelMask(int channels) {
        if (channels == 6) return AudioFormat.CHANNEL_OUT_5POINT1;
        if (channels == 8) return AudioFormat.CHANNEL_OUT_7POINT1_SURROUND;
        return AudioFormat.CHANNEL_OUT_STEREO;
    }

    private static AudioTrack createTrack(int channels) {
        int mask = channelMask(channels);
        int minBytes = AudioTrack.getMinBufferSize(SAMPLE_RATE, mask, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(mask)
                        .build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(Math.max(minBytes, BLOCK_FRAMES * channels * 2 * 4))
                .build();
    }

    private void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);

        final double twoPi = 2 * Math.PI;
        final long sweepFrames = (long) SWEEP_SECONDS * SAMPLE_RATE;
        final double logRatio = Math.log((double) END_HZ / START_HZ);
        final long lrCycle = 3L * SAMPLE_RATE;            // 3 s: one beep left, two beeps right
        final double beepFade = 0.005 * SAMPLE_RATE;      // 5 ms beep fade in / out
        final double noiseFade = 0.02 * SAMPLE_RATE;      // 20 ms speaker fade in / out
        final long stepFrames = Math.round((SPEAKER_ON_S + SPEAKER_GAP_S) * SAMPLE_RATE);
        final Random random = new Random();
        long n = 0;
        double phase = 0;
        double b0 = 0, b1 = 0, b2 = 0;                    // pink noise filter state
        int lastType = -1;

        // Outer loop: one AudioTrack per channel layout (stereo, 5.1, 7.1).
        final AudioTimestamp stamp = new AudioTimestamp();
        while (running) {
            final int channels = channelCount(effectiveType());
            AudioTrack track;
            try {
                track = createTrack(channels);
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot open " + channels + "-channel audio", e);
                channelLabel = channels + "-channel audio not supported on this device";
                while (running && channelCount(effectiveType()) == channels) sleep(200);
                continue;
            }
            short[] block = new short[BLOCK_FRAMES * channels];
            long written = 0;   // frames written to this track
            track.play();

            while (running && channelCount(effectiveType()) == channels) {
                int t = effectiveType();
                if (t == TYPE_AVSYNC) {
                    // When will the first frame of this block leave the device?
                    long present;
                    if (track.getTimestamp(stamp)) {
                        present = stamp.nanoTime + (long) ((written - stamp.framePosition) * 1e9 / SAMPLE_RATE);
                    } else {
                        long queued = written - (track.getPlaybackHeadPosition() & 0xFFFFFFFFL);
                        present = System.nanoTime() + (long) (queued * 1e9 / SAMPLE_RATE) + FALLBACK_LATENCY_NS;
                    }
                    double amp = Math.pow(10, levelDbfs / 20.0) * Short.MAX_VALUE;
                    for (int i = 0; i < BLOCK_FRAMES; i++) {
                        long ph = Math.floorMod(present + (long) (i * 1e9 / SAMPLE_RATE), 1_000_000_000L);
                        double gain = beep(Math.round(ph * SAMPLE_RATE / 1e9), 0,
                                PatternView.AV_FLASH_NS / 1e9, beepFade);
                        phase += twoPi * 1000 / SAMPLE_RATE;
                        if (phase >= twoPi) phase -= twoPi;
                        short v = clip(amp * gain * Math.sin(phase));
                        block[2 * i] = v;
                        block[2 * i + 1] = v;
                    }
                    if (track.write(block, 0, block.length) < 0) { running = false; break; }
                    written += BLOCK_FRAMES;
                    lastType = t;
                    continue;
                }
                if (t != lastType) { n = 0; lastType = t; }
                double amplitude = Math.pow(10, levelDbfs / 20.0) * Short.MAX_VALUE;
                int[] seq = t == TYPE_71 ? SEQ_71 : SEQ_51;
                String[] names = t == TYPE_71 ? NAMES_71 : NAMES_51;

                for (int i = 0; i < BLOCK_FRAMES; i++) {
                    int base = i * channels;
                    if (channels > 2) {
                        // Surround check: one speaker at a time.
                        for (int c = 0; c < channels; c++) block[base + c] = 0;
                        int step = (int) (n / stepFrames);
                        int slot = seq[step];
                        double gain = beep(n % stepFrames, 0, SPEAKER_ON_S, noiseFade);
                        double s;
                        if (slot == LFE_SLOT) {
                            phase += twoPi * LFE_HZ / SAMPLE_RATE;
                            if (phase >= twoPi) phase -= twoPi;
                            s = Math.sin(phase);
                        } else {
                            double white = random.nextGaussian();
                            b0 = 0.99765 * b0 + white * 0.0990460;
                            b1 = 0.96300 * b1 + white * 0.2965164;
                            b2 = 0.57000 * b2 + white * 1.0526913;
                            s = (b0 + b1 + b2 + white * 0.1848) / PINK_RMS * Math.sqrt(0.5);
                        }
                        block[base + slot] = clip(amplitude * gain * s);
                        if (i == 0) channelLabel = names[step];
                        n++;
                        if (n >= stepFrames * seq.length) n = 0;
                        continue;
                    }

                    double left, right;
                    if (t == TYPE_PINK) {
                        double white = random.nextGaussian();
                        b0 = 0.99765 * b0 + white * 0.0990460;
                        b1 = 0.96300 * b1 + white * 0.2965164;
                        b2 = 0.57000 * b2 + white * 1.0526913;
                        double pink = (b0 + b1 + b2 + white * 0.1848) / PINK_RMS;   // unit RMS
                        left = right = pink * Math.sqrt(0.5);                      // RMS of a sine at this level
                    } else {
                        double freq = t == TYPE_SWEEP ? START_HZ * Math.exp(logRatio * n / sweepFrames) : 1000;
                        phase += twoPi * freq / SAMPLE_RATE;
                        if (phase >= twoPi) phase -= twoPi;
                        double s = Math.sin(phase);
                        if (t == TYPE_LR) {
                            left = s * beep(n, 0.00, 0.50, beepFade);
                            right = s * (beep(n, 1.00, 1.25, beepFade) + beep(n, 1.40, 1.65, beepFade));
                            if (i == 0) channelLabel = n < SAMPLE_RATE ? "Left (1 beep)" : "Right (2 beeps)";
                        } else {
                            left = right = s;
                        }
                    }
                    block[base] = clip(amplitude * left);
                    block[base + 1] = clip(amplitude * right);
                    n++;
                    if (t == TYPE_SWEEP && n >= sweepFrames) n = 0;   // start the next sweep
                    if (t == TYPE_LR && n >= lrCycle) n = 0;
                }
                if (track.write(block, 0, block.length) < 0) {   // blocks while the buffer is full
                    running = false;
                    break;
                }
                written += BLOCK_FRAMES;
            }
            try {
                track.pause();
                track.flush();
            } catch (IllegalStateException ignored) {
            }
            track.release();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Gain 0..1 for a beep from start to end seconds, with linear fades. */
    private static double beep(long n, double startS, double endS, double fade) {
        double s = startS * SAMPLE_RATE, e = endS * SAMPLE_RATE;
        if (n < s || n >= e) return 0;
        return Math.min(1, Math.min((n - s) / fade, (e - n) / fade));
    }

    private static short clip(double v) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
    }
}
