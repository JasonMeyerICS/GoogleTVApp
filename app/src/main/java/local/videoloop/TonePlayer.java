package local.videoloop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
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
 *
 * Sine phase is carried across blocks and frequency changes, and beeps have short fades, so there
 * are no clicks. Type and level can be changed while playing.
 */
final class TonePlayer {
    static final int TYPE_SWEEP = 0, TYPE_1K = 1, TYPE_PINK = 2, TYPE_LR = 3;
    static final String[] TYPE_NAMES = {"Sweep 20 Hz-20 kHz", "1 kHz sine", "Pink noise", "Left / right check"};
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

    private volatile boolean running;
    private volatile int type = TYPE_SWEEP;
    private volatile int levelDbfs = DEFAULT_LEVEL_DBFS;
    private Thread thread;

    static int clampType(int t) { return t >= 0 && t < TYPE_NAMES.length ? t : TYPE_SWEEP; }

    void setType(int t) { type = clampType(t); }

    int type() { return type; }

    void setLevel(int dbfs) { levelDbfs = Math.max(-60, Math.min(0, dbfs)); }

    int level() { return levelDbfs; }

    String describe() { return TYPE_NAMES[type] + ", " + levelDbfs + " dBFS"; }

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
    }

    private void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        AudioTrack track;
        try {
            int minBytes = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(Math.max(minBytes, BLOCK_FRAMES * 4 * 4))
                    .build();
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot play test tone", e);
            return;
        }

        final double twoPi = 2 * Math.PI;
        final long sweepFrames = (long) SWEEP_SECONDS * SAMPLE_RATE;
        final double logRatio = Math.log((double) END_HZ / START_HZ);
        final long lrCycle = 3L * SAMPLE_RATE;            // 3 s: one beep left, two beeps right
        final double fade = 0.005 * SAMPLE_RATE;          // 5 ms beep fade in / out
        final Random random = new Random();
        short[] block = new short[BLOCK_FRAMES * 2];      // interleaved L/R
        long n = 0;
        double phase = 0;
        double b0 = 0, b1 = 0, b2 = 0;                    // pink noise filter state
        int lastType = -1;

        track.play();
        while (running) {
            int t = type;
            if (t != lastType) { n = 0; lastType = t; }
            double amplitude = Math.pow(10, levelDbfs / 20.0) * Short.MAX_VALUE;
            for (int i = 0; i < BLOCK_FRAMES; i++) {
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
                        left = s * beep(n, 0.00, 0.50, fade);
                        right = s * (beep(n, 1.00, 1.25, fade) + beep(n, 1.40, 1.65, fade));
                    } else {
                        left = right = s;
                    }
                }
                block[2 * i] = clip(amplitude * left);
                block[2 * i + 1] = clip(amplitude * right);
                n++;
                if (t == TYPE_SWEEP && n >= sweepFrames) n = 0;   // start the next sweep
                if (t == TYPE_LR && n >= lrCycle) n = 0;
            }
            if (track.write(block, 0, block.length) < 0) break;   // blocks while the buffer is full
        }
        try {
            track.pause();
            track.flush();
        } catch (IllegalStateException ignored) {
        }
        track.release();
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
