package local.videoloop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Draws signal / display test patterns at the canvas's native pixel resolution
 * (no scaling inside the app), plus any test images supplied by the user.
 */
public class PatternView extends View {

    static final int P_BARS = 0, P_GRAY = 1, P_BLACK = 2, P_WHITE = 3, P_GRID = 4, P_OVERSCAN = 5,
            P_CHECKER = 6, P_LINES = 7, P_CHROMA = 8, P_FULL_WHITE = 9, P_FULL_BLACK = 10,
            P_RED = 11, P_GREEN = 12, P_BLUE = 13, P_MOTION = 14,
            P_FRAMESKIP = 15, P_PAN = 16, P_BLUR = 17, P_ZONE = 18, P_AVSYNC = 19,
            P_GRAY5 = 20, P_GRAY20 = 21, P_GRAY50 = 22, P_GAMMA = 23, P_SATURATION = 24,
            P_TEXT = 25, P_CYCLE = 26;

    /** A/V sync: flash length, and the estimated time from drawing a frame to it leaving HDMI. */
    static final long AV_FLASH_NS = 40_000_000L;
    private static final int AV_PIPELINE_FRAMES = 2;

    static final String[] BUILT_IN = {
            "Color bars (SMPTE-style)",
            "Grayscale steps & gradients",
            "Black level (near-black)",
            "White clipping (near-white)",
            "Crosshatch & geometry",
            "Overscan / safe areas",
            "1-pixel checkerboard",
            "1- and 2-pixel lines",
            "Chroma resolution (4:4:4 vs 4:2:0)",
            "Full field: white",
            "Full field: black",
            "Full field: red",
            "Full field: green",
            "Full field: blue",
            "Motion / dropped frames",
            "Frame-skip checker",
            "Panning bars & ticker (judder)",
            "Motion blur speeds",
            "Animated zone plate",
            "A/V sync (flash + beep)",
            "Gray field 5% (uniformity)",
            "Gray field 20% (uniformity)",
            "Gray field 50% (uniformity)",
            "Gamma check",
            "Saturation steps",
            "Small-text readability",
            "Color cycle (OLED care)",
    };

    private static final int W = Color.WHITE, B = Color.BLACK;

    private final Paint fill = new Paint();
    private final Paint pattern = new Paint();
    private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint imagePaint = new Paint();
    private final Paint sans = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] hsv = {0, 1, 1};

    /** When the current pattern appeared; animations run on elapsed time, not frame counts. */
    private long shownAt = System.nanoTime();
    private float refreshHz = 60f;

    private final BitmapShader checker1, vLines1, hLines1, vLines2, hLines2, chromaRB, chromaRG, chromaMG;

    private final List<File> images = new ArrayList<>();
    private Bitmap image;
    private int imageIndex = -1;

    private int index = 0;
    private String status = "";
    private boolean overlay = true;

    // Count-up timer for stream sync / latency checks. Runs continuously, not reset by pattern changes.
    private boolean timer = true;
    private long timerStartNanos = System.nanoTime();
    private long timerFrames = 0;
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    private final Date clockDate = new Date();

    private long frame = 0;
    private final long[] frameTimes = new long[61];
    private int ftCount = 0, ftPos = 0;

    public PatternView(Context context) {
        super(context);
        fill.setStyle(Paint.Style.FILL);
        fill.setAntiAlias(false);
        pattern.setStyle(Paint.Style.FILL);
        pattern.setAntiAlias(false);
        pattern.setFilterBitmap(false);
        circle.setStyle(Paint.Style.STROKE);
        circle.setColor(W);
        text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        sans.setTypeface(Typeface.SANS_SERIF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(B);

        checker1 = shader(2, 2, new int[]{W, B, B, W});
        vLines1 = shader(2, 1, new int[]{W, B});
        hLines1 = shader(1, 2, new int[]{W, B});
        vLines2 = shader(4, 1, new int[]{W, W, B, B});
        hLines2 = shader(1, 4, new int[]{W, W, B, B});
        chromaRB = shader(2, 1, new int[]{Color.RED, Color.BLUE});
        chromaRG = shader(2, 1, new int[]{Color.RED, Color.GREEN});
        chromaMG = shader(2, 1, new int[]{Color.MAGENTA, Color.GREEN});
    }

    // ---------------------------------------------------------------- public API

    int count() { return BUILT_IN.length + images.size(); }

    String name(int i) {
        return i < BUILT_IN.length ? BUILT_IN[i] : "Image: " + images.get(i - BUILT_IN.length).getName();
    }

    void setImages(List<File> files) {
        images.clear();
        images.addAll(files);
        if (image != null) { image.recycle(); image = null; }
        imageIndex = -1;
        invalidate();
    }

    void show(int i) {
        index = i;
        shownAt = System.nanoTime();
        frame = 0;
        ftCount = 0;
        invalidate();
    }

    void setStatus(String s) { status = s; invalidate(); }

    void toggleOverlay() { overlay = !overlay; invalidate(); }

    void toggleTimer() { timer = !timer; invalidate(); }

    boolean overlayVisible() { return overlay; }

    boolean timerVisible() { return timer; }

    void resetTimer() { timerStartNanos = System.nanoTime(); timerFrames = 0; invalidate(); }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        android.view.Display display = getDisplay();
        if (display != null && display.getRefreshRate() > 1) refreshHz = display.getRefreshRate();
        switch (index) {
            case P_BARS: drawBars(c, w, h); break;
            case P_GRAY: drawGray(c, w, h); break;
            case P_BLACK: drawLevels(c, w, h, true); break;
            case P_WHITE: drawLevels(c, w, h, false); break;
            case P_GRID: drawGrid(c, w, h); break;
            case P_OVERSCAN: drawOverscan(c, w, h); break;
            case P_CHECKER: drawChecker(c, w, h); break;
            case P_LINES: drawLines(c, w, h); break;
            case P_CHROMA: drawChroma(c, w, h); break;
            case P_FULL_WHITE: rect(c, 0, 0, w, h, W); break;
            case P_FULL_BLACK: rect(c, 0, 0, w, h, B); break;
            case P_RED: rect(c, 0, 0, w, h, Color.RED); break;
            case P_GREEN: rect(c, 0, 0, w, h, Color.GREEN); break;
            case P_BLUE: rect(c, 0, 0, w, h, Color.BLUE); break;
            case P_MOTION: drawMotion(c, w, h); break;
            case P_FRAMESKIP: drawFrameSkip(c, w, h); break;
            case P_PAN: drawPan(c, w, h); break;
            case P_BLUR: drawBlur(c, w, h); break;
            case P_ZONE: drawZonePlate(c, w, h); break;
            case P_AVSYNC: drawAvSync(c, w, h); break;
            case P_GRAY5: rect(c, 0, 0, w, h, rgb(13, 13, 13)); break;
            case P_GRAY20: rect(c, 0, 0, w, h, rgb(51, 51, 51)); break;
            case P_GRAY50: rect(c, 0, 0, w, h, rgb(128, 128, 128)); break;
            case P_GAMMA: drawGamma(c, w, h); break;
            case P_SATURATION: drawSaturation(c, w, h); break;
            case P_TEXT: drawTextSizes(c, w, h); break;
            case P_CYCLE: drawColorCycle(c, w, h); break;
            default: drawImage(c, w, h); break;
        }
        if (timer) drawTimer(c, w, h);
        if (overlay) drawOverlay(c, w, h);
        // Redraw every display frame while something on screen is moving.
        if (timer || animated()) postInvalidateOnAnimation();
    }

    private boolean animated() {
        switch (index) {
            case P_MOTION: case P_FRAMESKIP: case P_PAN: case P_BLUR: case P_ZONE: case P_AVSYNC: case P_CYCLE:
                return true;
            default:
                return false;
        }
    }

    private double elapsedSeconds() { return (System.nanoTime() - shownAt) / 1e9; }

    // ---------------------------------------------------------------- motion / timing patterns

    /**
     * One box lights per display refresh, chosen from elapsed time. In a photo (1/15 s or slower) the
     * lit boxes form an unbroken run; a gap is a dropped frame, a brighter box a repeated frame.
     */
    private void drawFrameSkip(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, B);
        int cols = 15, rows = 4, n = cols * rows;
        long f = Math.round((System.nanoTime() - shownAt) * refreshHz / 1e9);
        int lit = (int) (f % n);
        float cell = Math.min(w * 0.86f / cols, h * 0.5f / rows);
        float x0 = (w - cols * cell) / 2f, y0 = h * 0.3f, inset = cell * 0.08f;
        sans.setTextAlign(Paint.Align.CENTER);
        sans.setTextSize(cell * 0.28f);
        for (int i = 0; i < n; i++) {
            float l = x0 + (i % cols) * cell + inset, t = y0 + (i / cols) * cell + inset;
            fill.setShader(null);
            fill.setColor(i == lit ? W : rgb(45, 45, 45));
            c.drawRect(l, t, l + cell - 2 * inset, t + cell - 2 * inset, fill);
            sans.setColor(i == lit ? B : rgb(110, 110, 110));
            c.drawText(String.valueOf(i + 1), l + (cell - 2 * inset) / 2f, t + (cell - 2 * inset) / 2f + cell * 0.1f, sans);
        }
        text.setColor(W);
        text.setTextSize(h / 30f);
        label(c, String.format(Locale.US, "%.2f Hz  -  one box per refresh", refreshHz), w / 2f, h * 0.25f, true);
        text.setTextSize(h / 48f);
        label(c, "Photograph at 1/15 s or slower: lit boxes should form an unbroken run.", w / 2f, y0 + rows * cell + h / 22f, true);
        label(c, "A gap = dropped frame. A brighter box = repeated frame.", w / 2f, y0 + rows * cell + h / 22f + h / 34f, true);
    }

    /** Bars and text panning at constant speed: shows judder, stutter and frame-rate mismatch. */
    private void drawPan(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, rgb(20, 20, 20));
        double t = elapsedSeconds();
        float barSpeed = w / 4f, textSpeed = w / 8f;

        int top = Math.round(h * 0.27f), bottom = Math.round(h * 0.55f);
        int barW = Math.max(4, w / 48), period = barW * 3;
        float off = (float) ((t * barSpeed) % period);
        fill.setShader(null);
        fill.setColor(W);
        for (float x = off - period; x < w; x += period) c.drawRect(x, top, x + barW, bottom, fill);

        String ticker = "   THE QUICK BROWN FOX JUMPS OVER THE LAZY DOG  0123456789  •";
        sans.setTextSize(h / 12f);
        sans.setColor(W);
        sans.setTextAlign(Paint.Align.LEFT);
        float tw = sans.measureText(ticker);
        float tOff = (float) ((t * textSpeed) % tw);
        float ty = h * 0.72f;
        rect(c, 0, Math.round(ty - h / 12f), w, Math.round(ty + h / 40f), rgb(0, 40, 90));
        for (float x = -tOff; x < w; x += tw) c.drawText(ticker, x, ty, sans);

        text.setTextSize(h / 40f);
        tag(c, String.format(Locale.US, "Bars %.0f px/s", barSpeed), w / 2f, top - h / 50f);
        tag(c, String.format(Locale.US, "Ticker %.0f px/s", textSpeed), w / 2f, ty + h / 14f);
        text.setColor(W);
        text.setTextSize(h / 48f);
        label(c, "Movement should be perfectly even. Regular stutter = judder / frame-rate mismatch.",
                w / 2f, h * 0.24f, true);
    }

    /** The same object at three speeds on mid-gray: shows motion blur and ghosting / overdrive halos. */
    private void drawBlur(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, rgb(128, 128, 128));
        double t = elapsedSeconds();
        float[] speeds = {w / 8f, w / 4f, w / 2f};
        float laneH = h * 0.15f, firstTop = h * 0.26f, s = laneH * 0.7f;
        text.setTextSize(h / 42f);
        for (int i = 0; i < speeds.length; i++) {
            float top = firstTop + i * (laneH + h * 0.02f);
            rect(c, 0, Math.round(top), w, Math.round(top + laneH), rgb(110, 110, 110));
            float x = (float) ((t * speeds[i]) % (w + s)) - s;
            drawMover(c, x, top + (laneH - s) / 2f, s);
            text.setColor(W);
            label(c, String.format(Locale.US, "%.0f px/s", speeds[i]), w * 0.01f, top + h / 34f, false);
        }
        text.setColor(W);
        text.setTextSize(h / 48f);
        label(c, "Sharp edges = little motion blur. Trails or bright/dark halos behind it = ghosting / overdrive.",
                w / 2f, firstTop + 3 * (laneH + h * 0.02f) + h / 40f, true);
    }

    /** Test object: black-edged white square with a 2x2 checker and a red dot. */
    private void drawMover(Canvas c, float x, float y, float s) {
        fill.setShader(null);
        fill.setColor(B);
        c.drawRect(x, y, x + s, y + s, fill);
        float e = s * 0.08f, in = s - 2 * e, half = in / 2f;
        fill.setColor(W);
        c.drawRect(x + e, y + e, x + e + half, y + e + half, fill);
        c.drawRect(x + e + half, y + e + half, x + s - e, y + s - e, fill);
        fill.setColor(rgb(20, 20, 20));
        c.drawRect(x + e + half, y + e, x + s - e, y + e + half, fill);
        c.drawRect(x + e, y + e + half, x + e + half, y + s - e, fill);
        circle.setStyle(Paint.Style.FILL);
        circle.setColor(Color.RED);
        c.drawCircle(x + s / 2f, y + s / 2f, s * 0.12f, circle);
        circle.setStyle(Paint.Style.STROKE);
        circle.setColor(W);
    }

    /** Fresnel zone plate whose scale breathes slowly; rings get finer towards the edge. */
    private void drawZonePlate(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, W);
        double scale = 1 + 0.35 * Math.sin(elapsedSeconds() * 2 * Math.PI / 8);
        double r1 = h * 0.045 * scale;
        float cx = w / 2f, cy = h / 2f;
        double rMax = Math.hypot(cx, cy);
        for (int n = 1; ; n += 2) {
            double ri = r1 * Math.sqrt(n), ro = r1 * Math.sqrt(n + 1);
            if (ri > rMax || ro - ri < 0.5) break;
            ring.setStrokeWidth((float) (ro - ri));
            c.drawCircle(cx, cy, (float) ((ri + ro) / 2), ring);
        }
        caption(c, w, h, "Rings should fade smoothly to gray at the edges. Extra ring patterns (moire) = scaling or sharpening.");
    }

    /**
     * White flash every second, in step with the beep from TonePlayer (both aligned to whole seconds
     * of System.nanoTime at the output). The moving marker shows the offset: film the screen with
     * sound and read where the marker is when the beep is heard.
     */
    private void drawAvSync(Canvas c, int w, int h) {
        long present = System.nanoTime() + (long) (AV_PIPELINE_FRAMES * 1e9 / refreshHz);
        long phase = Math.floorMod(present, 1_000_000_000L);
        boolean flash = phase < AV_FLASH_NS;
        rect(c, 0, 0, w, h, flash ? W : B);

        double ms = phase / 1e6;
        if (ms >= 500) ms -= 1000;   // -500 .. +500 ms around the flash
        float cx = w / 2f, span = w * 0.42f, y = h * 0.6f;
        int lineCol = flash ? B : W;
        text.setTextSize(h / 46f);
        text.setColor(flash ? B : rgb(200, 200, 200));
        for (int m = -500; m <= 500; m += 50) {
            float x = cx + span * m / 500f;
            boolean major = m % 100 == 0;
            int len = Math.round(h * (m == 0 ? 0.08f : major ? 0.04f : 0.02f));
            rect(c, Math.round(x) - 1, Math.round(y) - len, Math.round(x) + 2, Math.round(y), lineCol);
            if (major) label(c, (m > 0 ? "+" : "") + m, x, y + h / 28f, true);
        }
        rect(c, Math.round(cx - span), Math.round(y), Math.round(cx + span), Math.round(y) + 3, lineCol);
        float mx = cx + (float) (span * ms / 500);
        rect(c, Math.round(mx) - 6, Math.round(y - h * 0.12f), Math.round(mx) + 6, Math.round(y), Color.RED);

        text.setColor(flash ? B : W);
        text.setTextSize(h / 26f);
        label(c, "Flash + beep every second", cx, h * 0.3f, true);
        text.setTextSize(h / 48f);
        label(c, "Film the screen with sound (slow motion if possible). Where is the red marker when you hear the beep?",
                cx, h * 0.72f, true);
        label(c, "Right of 0 = sound is late by that many ms.  Left of 0 = sound is early.", cx, h * 0.72f + h / 32f, true);
    }

    private void drawColorCycle(Canvas c, int w, int h) {
        hsv[0] = (float) ((elapsedSeconds() * 24) % 360);   // one full cycle every 15 s
        rect(c, 0, 0, w, h, Color.HSVToColor(hsv));
    }

    // ---------------------------------------------------------------- static patterns (new)

    /** Solid gray patches inside 50% line patterns, one per gamma; the matching patch blends in. */
    private void drawGamma(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, B);
        double[] gammas = {1.8, 2.0, 2.2, 2.4, 2.6};
        float colW = w / (float) gammas.length, gap = colW * 0.04f;
        float top = h * 0.27f, bottom = h * 0.72f;
        pattern.setShader(hLines1);
        text.setTextSize(h / 32f);
        for (int i = 0; i < gammas.length; i++) {
            float l = i * colW + gap, r = (i + 1) * colW - gap;
            c.drawRect(l, top, r, bottom, pattern);
            int v = (int) Math.round(255 * Math.pow(0.5, 1 / gammas[i]));
            float size = (r - l) * 0.5f, mx = (l + r) / 2f, my = (top + bottom) / 2f;
            fill.setShader(null);
            fill.setColor(rgb(v, v, v));
            c.drawRect(mx - size / 2, my - size / 2, mx + size / 2, my + size / 2, fill);
            text.setColor(W);
            label(c, String.format(Locale.US, "%.1f", gammas[i]), mx, bottom + h / 18f, true);
        }
        caption(c, w, h, "Step back or squint: the patch that blends into its stripes is the TV's gamma (2.2-2.4 is typical).");
    }

    /** Each primary / secondary color from white (0%) to full saturation (100%) in 10% steps. */
    private void drawSaturation(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, B);
        int[][] mix = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0, 1, 1}, {1, 0, 1}, {1, 1, 0}};
        String[] names = {"Red", "Green", "Blue", "Cyan", "Magenta", "Yellow"};
        int steps = 11;
        float x0 = w * 0.1f, cellW = w * 0.86f / steps, y0 = h * 0.3f, cellH = h * 0.5f / mix.length;
        text.setTextSize(h / 44f);
        text.setColor(W);
        for (int s = 0; s < steps; s++) label(c, (s * 10) + "%", x0 + (s + 0.5f) * cellW, y0 - h / 80f, true);
        for (int r = 0; r < mix.length; r++) {
            float t = y0 + r * cellH;
            text.setColor(W);
            label(c, names[r], w * 0.015f, t + cellH * 0.62f, false);
            for (int s = 0; s < steps; s++) {
                int off = Math.round(255 * (1 - s / 10f));
                int col = rgb(mix[r][0] == 1 ? 255 : off, mix[r][1] == 1 ? 255 : off, mix[r][2] == 1 ? 255 : off);
                fill.setShader(null);
                fill.setColor(col);
                c.drawRect(x0 + s * cellW + 1, t + 1, x0 + (s + 1) * cellW - 1, t + cellH - 1, fill);
            }
        }
        caption(c, w, h, "Every step should look different. Steps merging near 100% = color clipping / over-saturated picture mode.");
    }

    /** Text from 8 to 32 px in four color pairs: scaler sharpness and readability for signage. */
    private void drawTextSizes(Canvas c, int w, int h) {
        int[][] pairs = {{W, B}, {B, W}, {Color.YELLOW, rgb(0, 0, 150)}, {W, rgb(170, 0, 0)}};
        int[] sizes = {8, 10, 12, 14, 16, 20, 24, 32};
        float scale = h / 1080f;
        String sample = "The quick brown fox jumps 0123456789";
        sans.setTextAlign(Paint.Align.LEFT);
        for (int q = 0; q < 4; q++) {
            int l = (q % 2) * w / 2, t = (q / 2) * h / 2;
            rect(c, l, t, l + w / 2, t + h / 2, pairs[q][1]);
            sans.setColor(pairs[q][0]);
            float y = t + (q < 2 ? h * 0.2f : h * 0.04f);
            for (int sz : sizes) {
                sans.setTextSize(sz * scale);
                y += sz * scale * 1.35f;
                c.drawText(sz + " px  " + sample, l + w * 0.02f, y, sans);
            }
        }
    }

    private void drawBars(Canvas c, int w, int h) {
        int[] top = {rgb(191, 191, 191), rgb(191, 191, 0), rgb(0, 191, 191), rgb(0, 191, 0),
                rgb(191, 0, 191), rgb(191, 0, 0), rgb(0, 0, 191)};
        int[] mid = {rgb(0, 0, 191), B, rgb(191, 0, 191), B, rgb(0, 191, 191), B, rgb(191, 191, 191)};
        int y1 = Math.round(h * 0.67f), y2 = Math.round(h * 0.75f);
        for (int i = 0; i < 7; i++) {
            int l = w * i / 7, r = w * (i + 1) / 7;
            rect(c, l, 0, r, y1, top[i]);
            rect(c, l, y1, r, y2, mid[i]);
        }
        // Bottom row: -I, 100% white, +Q, black, near-black PLUGE strips, black
        int s1 = w * 5 / 28, s2 = w * 10 / 28, s3 = w * 15 / 28, s4 = w * 5 / 7, s5 = w * 6 / 7;
        rect(c, 0, y2, s1, h, rgb(0, 33, 76));
        rect(c, s1, y2, s2, h, W);
        rect(c, s2, y2, s3, h, rgb(50, 0, 106));
        rect(c, s3, y2, s4, h, B);
        int p = (s5 - s4) / 3;
        rect(c, s4, y2, s4 + p, h, B);
        rect(c, s4 + p, y2, s4 + 2 * p, h, rgb(5, 5, 5));
        rect(c, s4 + 2 * p, y2, s5, h, rgb(10, 10, 10));
        rect(c, s5, y2, w, h, B);
    }

    private void drawGray(Canvas c, int w, int h) {
        int half = h / 2;
        text.setTextSize(h / 36f);
        for (int i = 0; i <= 10; i++) {
            int v = Math.round(255f * i / 10);
            int l = w * i / 11, r = w * (i + 1) / 11;
            rect(c, l, 0, r, half, rgb(v, v, v));
            text.setColor(v > 128 ? B : W);
            label(c, (i * 10) + "%", (l + r) / 2f, half - h / 30f, true);
        }
        int[] cols = {W, Color.RED, Color.GREEN, Color.BLUE};
        for (int k = 0; k < 4; k++) {
            int t = half + (h - half) * k / 4, b = half + (h - half) * (k + 1) / 4;
            fill.setShader(new LinearGradient(0, 0, w, 0, B, cols[k], Shader.TileMode.CLAMP));
            c.drawRect(0, t, w, b, fill);
            fill.setShader(null);
        }
        text.setColor(W);
        label(c, "Smooth ramps should show no visible bands or steps", w / 2f, half + h / 20f, true);
    }

    private void drawLevels(Canvas c, int w, int h, boolean black) {
        int[] lv = {1, 2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 25};
        rect(c, 0, 0, w, h, black ? B : W);
        int box = Math.min(w / 8, h / 5);
        int gap = box / 4;
        int gridW = 6 * box + 5 * gap, gridH = 2 * box + gap + box / 2;
        int x0 = (w - gridW) / 2, y0 = (h - gridH) / 2;
        text.setTextSize(h / 36f);
        text.setColor(black ? rgb(110, 110, 110) : rgb(150, 150, 150));
        for (int i = 0; i < lv.length; i++) {
            int col = i % 6, row = i / 6;
            int x = x0 + col * (box + gap), y = y0 + row * (box + gap + box / 4);
            int v = black ? lv[i] : 255 - lv[i];
            rect(c, x, y, x + box, y + box, rgb(v, v, v));
            label(c, black ? String.valueOf(v) : String.valueOf(v), x + box / 2f, y + box + h / 32f, true);
        }
        label(c, black
                ? "Black level: background is 0. Ideally you can just see the 2-4 squares; 1 may vanish."
                : "White clipping: background is 255. Ideally you can see 250-253 apart from the background.",
                w / 2f, h * 0.205f, true);
    }

    private void drawGrid(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, B);
        int step = Math.max(8, h / 9);
        int cx = w / 2, cy = h / 2;
        for (int x = cx % step; x < w; x += step) rect(c, x, 0, x + 1, h, W);
        for (int y = cy % step; y < h; y += step) rect(c, 0, y, w, y + 1, W);
        // 1-pixel frame at the very edge
        outline(c, 0, 0, w, h, 1, W);
        // centre cross, thicker
        rect(c, cx - 1, 0, cx + 2, h, W);
        rect(c, 0, cy - 1, w, cy + 2, W);
        circle.setStrokeWidth(Math.max(2, h / 360f));
        c.drawCircle(cx, cy, h * 0.45f, circle);
        float r = step * 0.9f;
        c.drawCircle(step * 1.5f, step * 1.5f, r, circle);
        c.drawCircle(w - step * 1.5f, step * 1.5f, r, circle);
        c.drawCircle(step * 1.5f, h - step * 1.5f, r, circle);
        c.drawCircle(w - step * 1.5f, h - step * 1.5f, r, circle);
        text.setColor(W);
        text.setTextSize(h / 36f);
        label(c, "Circles should be round, lines straight and evenly spaced", cx, cy - h * 0.2f, true);
    }

    private void drawOverscan(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, rgb(40, 40, 40));
        float[] pct = {0f, 0.025f, 0.05f, 0.10f};
        int[] col = {W, Color.YELLOW, Color.GREEN, Color.CYAN};
        String[] lab = {"0% (1-px edge)", "2.5%", "5% action safe", "10% title safe"};
        text.setTextSize(h / 40f);
        for (int i = 0; i < pct.length; i++) {
            int mx = Math.round(w * pct[i]), my = Math.round(h * pct[i]);
            outline(c, mx, my, w - mx, h - my, i == 0 ? 1 : Math.max(2, h / 540), col[i]);
            if (i > 0) {
                text.setColor(col[i]);
                label(c, lab[i], mx + h / 80f, my + h / 30f, false);
            }
        }
        text.setColor(W);
        text.setTextSize(h / 32f);
        label(c, "You should see the thin white border on all four edges.", w / 2f, h / 2f - h / 40f, true);
        label(c, "If not, the TV is overscanning: set it to Just Scan / Screen Fit / 1:1.", w / 2f, h / 2f + h / 40f, true);
    }

    private void drawChecker(Canvas c, int w, int h) {
        pattern.setShader(checker1);
        c.drawRect(0, 0, w, h, pattern);
        caption(c, w, h, "1-px checkerboard: should look like even, flat gray. Moire or shimmer = scaling or a weak signal.");
    }

    private void drawLines(Canvas c, int w, int h) {
        int hw = w / 2, hh = h / 2;
        pattern.setShader(vLines1); c.drawRect(0, 0, hw, hh, pattern);
        pattern.setShader(hLines1); c.drawRect(hw, 0, w, hh, pattern);
        pattern.setShader(vLines2); c.drawRect(0, hh, hw, h, pattern);
        pattern.setShader(hLines2); c.drawRect(hw, hh, w, h, pattern);
        text.setTextSize(h / 40f);
        tag(c, "1-px vertical", hw / 2f, hh / 2f);
        tag(c, "1-px horizontal", hw + hw / 2f, hh / 2f);
        tag(c, "2-px vertical", hw / 2f, hh + hh / 2f);
        tag(c, "2-px horizontal", hw + hw / 2f, hh + hh / 2f);
    }

    private void drawChroma(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, B);
        int band = h / 4;
        BitmapShader[] s = {chromaRB, chromaRG, chromaMG};
        String[] n = {"1-px red / blue", "1-px red / green", "1-px magenta / green"};
        text.setTextSize(h / 40f);
        for (int i = 0; i < 3; i++) {
            pattern.setShader(s[i]);
            c.drawRect(0, i * band, w, (i + 1) * band - 2, pattern);
            tag(c, n[i], w / 2f, i * band + band / 2f);
        }
        int y = 3 * band;
        rect(c, 0, y, w / 2, h, Color.BLUE);
        rect(c, w / 2, y, w, h, Color.RED);
        text.setTextSize(h / 28f);
        text.setColor(Color.RED);
        label(c, "Chroma 4:4:4 text", w / 4f, y + band / 2f, true);
        text.setColor(Color.BLUE);
        label(c, "Chroma 4:4:4 text", w * 3 / 4f, y + band / 2f, true);
        text.setTextSize(h / 50f);
        text.setColor(W);
        label(c, "Sharp, distinct stripes and crisp text = full color resolution (4:4:4). Blurry or purple/brown mush = 4:2:0 / 4:2:2.",
                w / 2f, y - h / 60f, true);
    }

    private void drawMotion(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, rgb(30, 30, 30));
        long f = frame++;
        int barW = Math.max(4, w / 60);
        int speed = Math.max(1, w / 240);
        int x = (int) ((f * speed) % (w + barW)) - barW;
        rect(c, x, Math.round(h * 0.27f), x + barW, h * 3 / 4, W);

        int n = 60;
        int top = Math.round(h * 0.80f), bottom = Math.round(h * 0.86f);
        for (int i = 0; i < n; i++) {
            int l = w * i / n + 1, r = w * (i + 1) / n - 1;
            rect(c, l, top, r, bottom, i == (int) (f % n) ? W : rgb(70, 70, 70));
        }

        long now = System.nanoTime();
        frameTimes[ftPos] = now;
        ftPos = (ftPos + 1) % frameTimes.length;
        if (ftCount < frameTimes.length) ftCount++;
        double fps = 0;
        if (ftCount > 1) {
            long oldest = frameTimes[(ftPos - ftCount + frameTimes.length) % frameTimes.length];
            fps = (ftCount - 1) * 1e9 / Math.max(1, now - oldest);
        }
        text.setColor(W);
        text.setTextSize(h / 30f);
        label(c, String.format(Locale.US, "%.1f fps", fps), w / 2f, h * 0.24f, true);
        text.setTextSize(h / 45f);
        label(c, "The bar should glide smoothly and one box should light at a time. Jumps or skipped boxes = dropped frames.",
                w / 2f, h * 0.93f, true);
    }

    private void drawImage(Canvas c, int w, int h) {
        rect(c, 0, 0, w, h, B);
        int i = index - BUILT_IN.length;
        if (i < 0 || i >= images.size()) return;
        if (imageIndex != i) {
            if (image != null) image.recycle();
            image = decode(images.get(i), w, h);
            imageIndex = i;
        }
        if (image == null) {
            text.setColor(W);
            text.setTextSize(h / 30f);
            label(c, "Cannot open " + images.get(i).getName(), w / 2f, h / 2f, true);
            return;
        }
        float s = Math.min(w / (float) image.getWidth(), h / (float) image.getHeight());
        int dw = Math.round(image.getWidth() * s), dh = Math.round(image.getHeight() * s);
        int l = (w - dw) / 2, t = (h - dh) / 2;
        imagePaint.setFilterBitmap(dw != image.getWidth() || dh != image.getHeight());
        c.drawBitmap(image, null, new Rect(l, t, l + dw, t + dh), imagePaint);
    }

    /**
     * Large count-up timer, top centre. Every frame shows a unique time + frame number, so a photo
     * of two screens (or a capture of the stream next to the source) shows the exact offset.
     */
    private void drawTimer(Canvas c, int w, int h) {
        long ms = (System.nanoTime() - timerStartNanos) / 1_000_000L;
        String main = String.format(Locale.US, "%02d:%02d:%02d.%03d",
                ms / 3_600_000L, (ms / 60_000L) % 60, (ms / 1000L) % 60, ms % 1000);
        clockDate.setTime(System.currentTimeMillis());
        String sub = String.format(Locale.US, "frame %07d   clock %s", timerFrames++, clockFormat.format(clockDate));

        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(h / 16f);
        float mainW = text.measureText(main), mainH = text.getFontSpacing();
        text.setTextSize(h / 40f);
        float subW = text.measureText(sub), subH = text.getFontSpacing();

        float pad = h / 90f;
        float boxW = Math.max(mainW, subW) + 4 * pad;
        float top = h * 0.06f, bottom = top + mainH + subH + 2 * pad;
        fill.setShader(null);
        fill.setColor(B);
        c.drawRect(w / 2f - boxW / 2, top, w / 2f + boxW / 2, bottom, fill);

        text.setTextSize(h / 16f);
        text.setColor(W);
        c.drawText(main, w / 2f, top + pad + mainH - text.descent(), text);
        text.setTextSize(h / 40f);
        text.setColor(rgb(200, 200, 200));
        c.drawText(sub, w / 2f, bottom - pad - text.descent(), text);
    }

    private void drawOverlay(Canvas c, int w, int h) {
        if (status.isEmpty()) return;
        String[] lines = status.split("\n");
        text.setTextSize(Math.max(14f, h / 42f));
        float lineH = text.getFontSpacing();
        float maxW = 0;
        for (String l : lines) maxW = Math.max(maxW, text.measureText(l));
        float pad = lineH * 0.5f;
        float left = w * 0.06f, bottom = h * 0.94f;
        float top = bottom - lines.length * lineH - 2 * pad;
        fill.setColor(Color.argb(190, 0, 0, 0));
        c.drawRect(left, top, left + maxW + 2 * pad, bottom, fill);
        text.setColor(W);
        text.setTextAlign(Paint.Align.LEFT);
        for (int k = 0; k < lines.length; k++) {
            c.drawText(lines[k], left + pad, top + pad + (k + 1) * lineH - text.descent(), text);
        }
    }

    // ---------------------------------------------------------------- helpers

    private void rect(Canvas c, int l, int t, int r, int b, int color) {
        fill.setShader(null);
        fill.setColor(color);
        c.drawRect(l, t, r, b, fill);
    }

    private void outline(Canvas c, int l, int t, int r, int b, int th, int color) {
        rect(c, l, t, r, t + th, color);
        rect(c, l, b - th, r, b, color);
        rect(c, l, t, l + th, b, color);
        rect(c, r - th, t, r, b, color);
    }

    private void label(Canvas c, String s, float x, float y, boolean centered) {
        text.setTextAlign(centered ? Paint.Align.CENTER : Paint.Align.LEFT);
        c.drawText(s, x, y, text);
    }

    /** Text on a small black box, so it stays readable over busy patterns. */
    private void tag(Canvas c, String s, float cx, float cy) {
        float tw = text.measureText(s), pad = text.getTextSize() * 0.5f;
        fill.setShader(null);
        fill.setColor(B);
        c.drawRect(cx - tw / 2 - pad, cy - text.getTextSize() - pad / 2, cx + tw / 2 + pad, cy + pad, fill);
        text.setColor(W);
        label(c, s, cx, cy, true);
    }

    private void caption(Canvas c, int w, int h, String s) {
        text.setTextSize(h / 42f);
        tag(c, s, w / 2f, h * 0.22f);
    }

    private static int rgb(int r, int g, int b) { return Color.rgb(r, g, b); }

    private static BitmapShader shader(int w, int h, int[] px) {
        Bitmap b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        return new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    private static Bitmap decode(File f, int w, int h) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            int sample = 1;
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                // Only downsample images far larger than the screen (keeps 1:1 test images exact).
                while (bounds.outWidth / (sample * 2) >= w * 2 || bounds.outHeight / (sample * 2) >= h * 2) {
                    sample *= 2;
                }
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inScaled = false;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
