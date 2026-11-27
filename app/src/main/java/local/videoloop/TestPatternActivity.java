package local.videoloop;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Rotates through built-in test patterns, then any test images, forever.
 *
 * Test images (png/jpg/webp/bmp), shown after the built-in patterns in alphabetical order, see
 * {@link Util#imageDirs}:
 *   /sdcard/Android/data/local.videoloop/files/patterns   (install.bat copies the "patterns" folder here)
 *   /sdcard/Pictures/TestPatterns
 *
 * An audio test signal (sweep by default) plays while this screen is open (on by default; the
 * choice is remembered).
 *
 * Remote: Right / Left = next / previous, OK / Menu = control menu, OK (hold) = tone on / off,
 *         Up / Down = more / less time per pattern, Up (hold) = info box on / off,
 *         Down (hold) = timer on / off, Back = restart at the first pattern and reset the timer,
 *         Play/Pause = pause rotation. (Home leaves the app.)
 */
public class TestPatternActivity extends Activity {
    /** Choices for how long each pattern stays on screen, in seconds. */
    private static final int[] SECONDS_STEPS = {3, 5, 10, 15, 30, 60, 120};

    private PatternView view;
    private MenuPanel menu;
    /** Big label naming the speaker that should be playing during the channel checks. */
    private TextView speaker;
    private int index = 0;
    private boolean paused = false;
    private int seconds = 10;
    private Toast toast;
    private final TonePlayer tone = new TonePlayer();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable advance = () -> { show(index + 1); schedule(); };
    private final Runnable speakerTick = new Runnable() {
        @Override
        public void run() {
            String label = tone.channelLabel();
            if (label.isEmpty()) {
                speaker.setVisibility(View.GONE);
            } else {
                if (!label.contentEquals(speaker.getText())) speaker.setText(label);
                speaker.setVisibility(View.VISIBLE);
            }
            handler.postDelayed(this, 100);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        view = new PatternView(this);
        root.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        speaker = new TextView(this);
        speaker.setTextColor(Color.WHITE);
        speaker.setTextSize(44);
        speaker.setTypeface(Typeface.DEFAULT_BOLD);
        speaker.setGravity(Gravity.CENTER);
        speaker.setBackgroundColor(Color.argb(200, 0, 0, 0));
        speaker.setPadding(64, 24, 64, 24);
        speaker.setVisibility(View.GONE);
        FrameLayout.LayoutParams speakerLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        speakerLp.bottomMargin = 160;
        root.addView(speaker, speakerLp);
        menu = new MenuPanel(this, MenuSections.title(this, "Test Patterns"), this::buildMenu);
        root.addView(menu, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateStatus());
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs.setMode(this, Prefs.MODE_PATTERNS);
        Util.hideSystemUi(this);
        view.setImages(Util.scanImages(this));
        seconds = Prefs.patternSeconds(this);
        tone.setType(Prefs.toneType(this));
        tone.setLevel(Prefs.toneLevel(this));
        show(index);
        schedule();
        handler.post(speakerTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        menu.close();
        handler.removeCallbacks(advance);
        handler.removeCallbacks(speakerTick);
        tone.stop();
        speaker.setVisibility(View.GONE);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (menu.onKey(event)) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN) menu.poke();   // show the faint menu icon
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                step(+1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                step(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                event.startTracking();   // short press = menu (onKeyUp), hold = tone (onKeyLongPress)
                return true;
            case KeyEvent.KEYCODE_MENU:
                event.startTracking();   // menu on release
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
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            toggleTone();
            flash(Prefs.toneEnabled(this) ? "Tone on" : "Tone off");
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
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MENU:
                if (shortPress) menu.open();
                return true;
            default:
                return super.onKeyUp(keyCode, event);
        }
    }

    // ---------------------------------------------------------------- menu

    private void buildMenu(MenuPanel.Page p) {
        p.header("Test Patterns");
        p.action(paused ? "Resume rotation" : "Pause on this pattern", this::togglePause);
        p.action("Next pattern", () -> step(+1));
        p.action("Previous pattern", () -> step(-1));
        p.page("Jump to pattern", (index + 1) + " of " + view.count(), this::buildPatternList);
        p.choice("Time per pattern", seconds + " s", this::changeSecondsQuiet);
        p.action("Restart at pattern 1", () -> { restart(); menu.close(); });
        p.choice("Info box", view.overlayVisible() ? "On" : "Off", d -> view.toggleOverlay());
        p.choice("Sync timer", view.timerVisible() ? "On" : "Off", d -> view.toggleTimer());
        p.action("Reset sync timer", view::resetTimer);

        p.header("Audio test");
        p.choice("Tone", Prefs.toneEnabled(this) ? "On" : "Off", d -> toggleTone());
        p.choice("Signal", TonePlayer.TYPE_NAMES[tone.type()], d -> {
            int t = MenuSections.wrap(tone.type() + d, TonePlayer.TYPE_NAMES.length);
            tone.setType(t);
            Prefs.setToneType(this, t);
            updateStatus();
        });
        p.choice("Level", tone.level() + " dBFS", d -> {
            int pos = 0;
            for (int i = 0; i < TonePlayer.LEVELS.length; i++) if (TonePlayer.LEVELS[i] <= tone.level()) pos = i;
            pos = Math.max(0, Math.min(TonePlayer.LEVELS.length - 1, pos + d));
            tone.setLevel(TonePlayer.LEVELS[pos]);
            Prefs.setToneLevel(this, TonePlayer.LEVELS[pos]);
            updateStatus();
        });

        p.header("Mode");
        int videos = Util.scanVideos(this).size();
        p.action("Switch to Video Loop", videos == 0 ? "no videos" : videos + " videos", this::switchToVideo);

        MenuSections.addStartupAndAbout(this, p);
    }

    private void buildPatternList(MenuPanel.Page p) {
        p.header(view.count() + " patterns");
        for (int i = 0; i < view.count(); i++) {
            final int target = i;
            p.action((i == index ? "» " : "") + (i + 1) + ". " + view.name(i), () -> {
                show(target);
                schedule();
                menu.close();
            });
            if (i == index) p.selectLast();
        }
    }

    private void switchToVideo() {
        if (Util.scanVideos(this).isEmpty()) {
            flash("No videos on this device. Copy videos with install.bat first.");
            return;
        }
        menu.close();
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    // ---------------------------------------------------------------- patterns

    private void step(int direction) {
        show(index + direction);
        schedule();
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
        changeSecondsQuiet(direction);
        flash("Each pattern: " + seconds + " s");
    }

    private void changeSecondsQuiet(int direction) {
        int pos = 0;
        while (pos < SECONDS_STEPS.length - 1 && SECONDS_STEPS[pos] < seconds) pos++;
        pos = Math.max(0, Math.min(SECONDS_STEPS.length - 1, pos + direction));
        seconds = SECONDS_STEPS[pos];
        Prefs.setPatternSeconds(this, seconds);
        updateStatus();
        schedule();   // restart the countdown with the new time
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
        Prefs.setToneEnabled(this, !Prefs.toneEnabled(this));
        updateAudio();
        updateStatus();
    }

    /**
     * Plays the chosen tone if it is switched on. The A/V sync pattern always plays its beep (the
     * test needs it), then the previous setting comes back on the next pattern.
     */
    private void updateAudio() {
        boolean av = index == PatternView.P_AVSYNC;
        tone.setAvSync(av);
        boolean want = av || Prefs.toneEnabled(this);
        if (want && !tone.isPlaying()) tone.start();
        else if (!want && tone.isPlaying()) tone.stop();
    }

    private void show(int i) {
        int n = view.count();
        index = ((i % n) + n) % n;
        view.show(index);
        updateAudio();
        updateStatus();
        menu.refresh();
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
        String state = paused ? "PAUSED (resume in the menu)"
                : "Each pattern " + seconds + " s (Up/Down to change)";
        String audio = tone.isPlaying() ? tone.describe() + " ON" : "Tone OFF";
        view.setStatus(String.format(Locale.US,
                "%d/%d  %s\n%s\n%s   %s\n</> change  Up/Dn time  OK menu  hold OK tone  hold Up info  hold Dn timer  Back restart",
                index + 1, view.count(), view.name(index), output, state, audio));
    }
}
