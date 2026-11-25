package local.videoloop;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.util.Log;

import java.util.Locale;

/**
 * Plays a repeating logarithmic sine sweep (20 Hz to 20 kHz) on both stereo channels.
 *
 * Samples are generated on a background thread and streamed to an AudioTrack. The phase is
 * carried across sample blocks and across the jump back to the start frequency, so the waveform
 * never has a discontinuity (no clicks).
 */
final class TonePlayer {
    static final int START_HZ = 20;
    static final int END_HZ = 20_000;
    static final int SWEEP_SECONDS = 10;
    /** -18 dBFS: EBU line-up level. */
    static final int LEVEL_DBFS = -18;

    private static final String TAG = "VideoLoop";
    private static final int SAMPLE_RATE = 48_000;
    private static final int BLOCK_FRAMES = 1024;

    private volatile boolean running;
    private Thread thread;

    static String describe() {
        return String.format(Locale.US, "Sweep %d Hz-%d kHz / %d s, %d dBFS",
                START_HZ, END_HZ / 1000, SWEEP_SECONDS, LEVEL_DBFS);
    }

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

        double amplitude = Math.pow(10, LEVEL_DBFS / 20.0) * Short.MAX_VALUE;
        long sweepFrames = (long) SWEEP_SECONDS * SAMPLE_RATE;
        double logRatio = Math.log((double) END_HZ / START_HZ);
        double twoPi = 2 * Math.PI;
        short[] block = new short[BLOCK_FRAMES * 2];   // interleaved L/R
        long n = 0;
        double phase = 0;

        track.play();
        while (running) {
            for (int i = 0; i < BLOCK_FRAMES; i++) {
                double freq = START_HZ * Math.exp(logRatio * n / sweepFrames);
                phase += twoPi * freq / SAMPLE_RATE;
                if (phase >= twoPi) phase -= twoPi;
                short s = (short) Math.round(amplitude * Math.sin(phase));
                block[2 * i] = s;
                block[2 * i + 1] = s;
                if (++n >= sweepFrames) n = 0;   // start the next sweep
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
}
