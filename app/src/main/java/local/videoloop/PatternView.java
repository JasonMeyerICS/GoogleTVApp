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
            P_RED = 11, P_GREEN = 12, P_BLUE = 13, P_MOTION = 14;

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
    };

    private static final int W = Color.WHITE, B = Color.BLACK;

    private final Paint fill = new Paint();
    private final Paint pattern = new Paint();
    private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint imagePaint = new Paint();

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
            default: drawImage(c, w, h); break;
        }
        if (timer) drawTimer(c, w, h);
        if (overlay) drawOverlay(c, w, h);
        // Redraw every display frame while something on screen is moving.
        if (timer || index == P_MOTION) postInvalidateOnAnimation();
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
