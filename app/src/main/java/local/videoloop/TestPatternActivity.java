package local.videoloop;

import android.app.Activity;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Rotates through built-in test patterns, then any test images, forever.
 *
 * Test images (png/jpg/webp/bmp), shown after the built-in patterns in alphabetical order:
 *   /sdcard/Android/data/local.videoloop/files/patterns   (install.bat copies the "patterns" folder here)
 *   /sdcard/Pictures/TestPatterns
 *
 * Remote: Right / Left = next / previous, OK = pause rotation,
 *         Up = show / hide the info box, Down = show / hide the timer, Back (hold) = reset the timer.
 */
public class TestPatternActivity extends Activity {
    /** How long each pattern stays on screen. */
    private static final long INTERVAL_MS = 10_000;
    private static final List<String> IMAGE_EXT = Arrays.asList(".png", ".jpg", ".jpeg", ".webp", ".bmp");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable advance = () -> { show(index + 1); schedule(); };

    private PatternView view;
    private int index = 0;
    private boolean paused = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new PatternView(this);
        setContentView(view);
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateStatus());
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs.setMode(this, Prefs.MODE_PATTERNS);
        Util.hideSystemUi(this);
        view.setImages(scanImages());
        show(index);
        schedule();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(advance);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                show(index + 1);
                schedule();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                show(index - 1);
                schedule();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                paused = !paused;
                updateStatus();
                schedule();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                view.toggleTimer();
                return true;
            case KeyEvent.KEYCODE_BACK:
                event.startTracking();   // so a long press reaches onKeyLongPress
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                view.toggleOverlay();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            view.resetTimer();
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        // A short Back press still leaves the app as usual.
        if (keyCode == KeyEvent.KEYCODE_BACK && event.isTracking() && !event.isCanceled()
                && (event.getFlags() & KeyEvent.FLAG_CANCELED_LONG_PRESS) == 0) {
            finish();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private void show(int i) {
        int n = view.count();
        index = ((i % n) + n) % n;
        view.show(index);
        updateStatus();
    }

    private void schedule() {
        handler.removeCallbacks(advance);
        if (!paused) handler.postDelayed(advance, INTERVAL_MS);
    }

    @SuppressWarnings("deprecation")
    private void updateStatus() {
        Display d = getWindowManager().getDefaultDisplay();
        Display.Mode m = d.getMode();
        int cw = view.getWidth(), ch = view.getHeight();
        String output = String.format(Locale.US, "Output %dx%d @ %.2f Hz   App canvas %dx%d",
                m.getPhysicalWidth(), m.getPhysicalHeight(), m.getRefreshRate(), cw, ch);
        if (cw > 0 && (cw != m.getPhysicalWidth() || ch != m.getPhysicalHeight())) {
            output += "  (upscaled: 1-px patterns not pixel-exact)";
        }
        String state = paused ? "PAUSED - press OK to resume"
                : "Next in " + (INTERVAL_MS / 1000) + " s";
        view.setStatus(String.format(Locale.US, "%d/%d  %s\n%s\n%s   |   </> change  OK pause  Up info  Down timer  hold Back reset",
                index + 1, view.count(), view.name(index), output, state));
    }

    private List<File> scanImages() {
        List<File> out = new ArrayList<>();
        File appDir = getExternalFilesDir("patterns"); // created automatically
        File pictures = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "TestPatterns");
        for (File dir : new File[]{appDir, pictures}) {
            if (dir == null) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                int dot = name.lastIndexOf('.');
                if (f.isFile() && !name.startsWith(".") && dot >= 0 && IMAGE_EXT.contains(name.substring(dot))) {
                    out.add(f);
                }
            }
        }
        Collections.sort(out, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return out;
    }
}
