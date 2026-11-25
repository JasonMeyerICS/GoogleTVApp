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
import android.widget.Toast;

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
 * An audio test sweep (20 Hz to 20 kHz, repeating) plays while this screen is open (on by default; the choice is remembered).
 *
 * Remote: Right / Left = next / previous, OK = pause rotation, OK (hold) = tone on / off,
 *         Up / Down = more / less time per pattern, Up (hold) = info box on / off,
 *         Down (hold) = timer on / off, Back = restart at the first pattern and reset the timer.
 *         (Home leaves the app.)
 */
public class TestPatternActivity extends Activity {
    /** Choices for how long each pattern stays on screen, in seconds. */
    private static final int[] SECONDS_STEPS = {3, 5, 10, 15, 30, 60, 120};
    private static final List<String> IMAGE_EXT = Arrays.asList(".png", ".jpg", ".jpeg", ".webp", ".bmp");

    private PatternView view;
    private int index = 0;
    private boolean paused = false;
    private int seconds = 10;
    private Toast toast;
    private final TonePlayer tone = new TonePlayer();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable advance = () -> { show(index + 1); schedule(); };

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
        seconds = Prefs.patternSeconds(this);
        if (Prefs.toneEnabled(this)) tone.start();
        show(index);
        schedule();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(advance);
        tone.stop();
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
                event.startTracking();   // short press = pause (onKeyUp), hold = tone (onKeyLongPress)
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                togglePause();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                event.startTracking();   // short press = time (onKeyUp), hold = info / timer (onKeyLongPress)
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (event.getRepeatCount() == 0) restart();
                return true;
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
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            view.toggleOverlay();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            view.toggleTimer();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            toggleTone();
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        boolean shortPress = event.isTracking() && !event.isCanceled()
                && (event.getFlags() & KeyEvent.FLAG_CANCELED_LONG_PRESS) == 0;
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
                return true;   // handled on key down; don't let the system close the app
            case KeyEvent.KEYCODE_DPAD_UP:
                if (shortPress) changeSeconds(+1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (shortPress) changeSeconds(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (shortPress) togglePause();
                return true;
            default:
                return super.onKeyUp(keyCode, event);
        }
    }

    /** Back: start over at the first pattern, with the sync timer at zero. */
    private void restart() {
        paused = false;
        view.resetTimer();
        show(0);
        schedule();
        flash("Restarted at pattern 1");
    }

    /** Step the time per pattern up (+1) or down (-1) through SECONDS_STEPS. */
    private void changeSeconds(int direction) {
        int pos = 0;
        while (pos < SECONDS_STEPS.length - 1 && SECONDS_STEPS[pos] < seconds) pos++;
        pos = Math.max(0, Math.min(SECONDS_STEPS.length - 1, pos + direction));
        seconds = SECONDS_STEPS[pos];
        Prefs.setPatternSeconds(this, seconds);
        updateStatus();
        schedule();   // restart the countdown with the new time
        flash("Each pattern: " + seconds + " s");
    }

    /** Short on-screen confirmation, visible even when the info box is hidden. */
    private void flash(String text) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, text, Toast.LENGTH_SHORT);
        toast.show();
    }

    private void togglePause() {
        paused = !paused;
        updateStatus();
        schedule();
    }

    private void toggleTone() {
        boolean on = !tone.isPlaying();
        if (on) tone.start(); else tone.stop();
        Prefs.setToneEnabled(this, on);
        updateStatus();
    }

    private void show(int i) {
        int n = view.count();
        index = ((i % n) + n) % n;
        view.show(index);
        updateStatus();
    }

    private void schedule() {
        handler.removeCallbacks(advance);
        if (!paused) handler.postDelayed(advance, seconds * 1000L);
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
                : "Each pattern " + seconds + " s (Up/Down to change)";
        String audio = tone.isPlaying() ? TonePlayer.describe() + " ON" : "Tone OFF";
        view.setStatus(String.format(Locale.US,
                "%d/%d  %s\n%s\n%s   %s\n</> change  Up/Dn time  OK pause  hold OK tone  hold Up info  hold Dn timer  Back restart",
                index + 1, view.count(), view.name(index), output, state, audio));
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
