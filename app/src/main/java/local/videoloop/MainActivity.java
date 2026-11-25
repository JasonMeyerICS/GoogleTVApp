package local.videoloop;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Full-screen player that loops every video it finds, forever.
 *
 * Video folders (both are scanned, files play in alphabetical order):
 *   /sdcard/Android/data/local.videoloop/files/videos   (no permission needed; install.bat uses this)
 *   /sdcard/Movies/Autoplay                             (needs the "videos" permission)
 *
 * Remote: Right / Next = next video, Left / Previous = previous video, OK = pause / resume.
 * The folder is re-scanned at the end of every loop, so new files are picked up automatically.
 * If there are no videos at all, it switches to Test Patterns instead.
 */
public class MainActivity extends Activity {
    private static final String TAG = "VideoLoop";
    private static final List<String> EXTENSIONS = Arrays.asList(
            ".mp4", ".m4v", ".mkv", ".webm", ".mov", ".3gp", ".ts", ".avi");
    private static final long RETRY_EMPTY_MS = 10_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<File> playlist = new ArrayList<>();
    private final Runnable playNextRunnable = this::playNext;

    private VideoView video;
    private TextView message;
    private int index = -1;
    private int errorsInARow = 0;
    private boolean permissionPending = false;
    private boolean switchedToPatterns = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        message = new TextView(this);
        message.setTextColor(Color.WHITE);
        message.setTextSize(22);
        message.setGravity(Gravity.CENTER);
        message.setPadding(80, 80, 80, 80);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);

        video.setOnCompletionListener(mp -> {
            errorsInARow = 0;
            playNext();
        });
        video.setOnErrorListener((mp, what, extra) -> {
            Log.w(TAG, "Cannot play " + currentName() + " (" + what + "/" + extra + ")");
            errorsInARow++;
            // If nothing in the list plays, back off instead of spinning.
            long delay = errorsInARow >= Math.max(1, playlist.size()) ? RETRY_EMPTY_MS : 500;
            if (errorsInARow >= Math.max(1, playlist.size())) {
                showMessage("None of the videos could be played.\nTry MP4 (H.264) files. Retrying...");
                errorsInARow = 0;
            }
            handler.postDelayed(playNextRunnable, delay);
            return true; // handled: don't show the system error dialog
        });

        requestVideoPermissionIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs.setMode(this, Prefs.MODE_VIDEO);
        Util.hideSystemUi(this);
        if (index >= 0) index--;   // replay the video that was interrupted
        playNext();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(playNextRunnable);
        video.stopPlayback();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        permissionPending = false;
        playlist.clear();   // rescan now that the Movies folder may be readable
        index = -1;
        playNext();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                playNext();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                index -= 2;
                playNext();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (video.isPlaying()) video.pause(); else video.start();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    private void playNext() {
        handler.removeCallbacks(playNextRunnable);
        if (playlist.isEmpty() || index + 1 >= playlist.size()) {
            scan();
            if (index + 1 >= playlist.size()) index = -1;   // wrap around to the first video
        }
        if (playlist.isEmpty()) {
            video.stopPlayback();
            if (!permissionPending) {
                switchToPatterns();
                return;
            }
            // Still waiting for the storage permission: the Movies folder may hold videos.
            showMessage("No videos found.\n\nCopy videos to:\n" + videoDirs().get(0).getAbsolutePath()
                    + "\nor\n" + videoDirs().get(1).getAbsolutePath()
                    + "\n\n(install.bat does this for you)");
            handler.postDelayed(playNextRunnable, RETRY_EMPTY_MS);
            return;
        }
        if (index < -1) index = playlist.size() - 2;        // "previous" from the first video wraps to the last
        index = (index + 1) % playlist.size();

        File f = playlist.get(index);
        Log.i(TAG, "Playing " + f);
        message.setVisibility(View.GONE);
        video.setVideoPath(f.getAbsolutePath());
        video.start();
    }

    /** No videos to play: show the test patterns instead of an empty screen. */
    private void switchToPatterns() {
        if (switchedToPatterns) return;
        switchedToPatterns = true;
        Log.i(TAG, "No videos found, switching to test patterns");
        startActivity(new Intent(this, TestPatternActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void scan() {
        playlist.clear();
        for (File dir : videoDirs()) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                int dot = name.lastIndexOf('.');
                if (f.isFile() && !name.startsWith(".") && dot >= 0 && EXTENSIONS.contains(name.substring(dot))) {
                    playlist.add(f);
                }
            }
        }
        Collections.sort(playlist, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        Log.i(TAG, "Found " + playlist.size() + " video(s)");
    }

    private List<File> videoDirs() {
        File appDir = getExternalFilesDir("videos"); // created automatically
        if (appDir == null) appDir = new File(getFilesDir(), "videos");
        File movies = new File(Environment.getExternalStorageDirectory(), "Movies/Autoplay");
        return Arrays.asList(appDir, movies);
    }

    private String currentName() {
        return (index >= 0 && index < playlist.size()) ? playlist.get(index).getName() : "?";
    }

    private void showMessage(String text) {
        message.setText(text);
        message.setVisibility(View.VISIBLE);
    }

    private void requestVideoPermissionIfNeeded() {
        String perm = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
            permissionPending = true;
            requestPermissions(new String[]{perm}, 1);
        }
    }

}
