package local.videoloop;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen player that loops every video it finds, forever.
 *
 * Video folders (both are scanned, files play in alphabetical order), see {@link Util#videoDirs}:
 *   /sdcard/Android/data/local.videoloop/files/videos   (no permission needed; install.bat uses this)
 *   /sdcard/Movies/Autoplay                             (needs the "videos" permission)
 *
 * Remote: Right / Next = next video, Left / Previous = previous video, OK / Menu = control menu,
 * Play/Pause = pause / resume.
 * The folder is re-scanned at the end of every loop, so new files are picked up automatically.
 * If there are no videos at all, it switches to Test Patterns instead.
 *
 * Playback uses Media3 ExoPlayer, which reads MKV/MP4/TS/WebM. Dolby (AC3/E-AC3) and DTS audio is
 * sent through HDMI when the TV / receiver accepts it; otherwise the bundled FFmpeg decoder turns it
 * into PCM, so it plays on any TV.
 */
public class MainActivity extends Activity {
    private static final String TAG = "VideoLoop";
    private static final long RETRY_EMPTY_MS = 10_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<File> playlist = new ArrayList<>();
    private final Runnable playNextRunnable = this::playNext;

    private ExoPlayer player;
    private MenuPanel menu;
    private TextView message;
    private TextView warning;
    private final Runnable hideWarning = () -> warning.setVisibility(View.GONE);
    private int index = -1;
    private int errorsInARow = 0;
    private boolean permissionPending = false;
    private boolean switchedToPatterns = false;

    @OptIn(markerClass = UnstableApi.class)   // setExtensionRendererMode
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        // EXTENSION_RENDERER_MODE_ON: platform decoders / HDMI passthrough first, FFmpeg as fallback.
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        player = new ExoPlayer.Builder(this, renderers).build();
        // Never show subtitles in a display loop.
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build());

        PlayerView playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setFocusable(false);
        playerView.setPlayer(player);
        root.addView(playerView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        message = new TextView(this);
        message.setTextColor(Color.WHITE);
        message.setTextSize(22);
        message.setGravity(Gravity.CENTER);
        message.setPadding(80, 80, 80, 80);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Small notice at the bottom, e.g. when a video's audio format can't be played.
        warning = new TextView(this);
        warning.setTextColor(Color.WHITE);
        warning.setBackgroundColor(Color.argb(190, 0, 0, 0));
        warning.setTextSize(16);
        warning.setPadding(24, 12, 24, 12);
        warning.setVisibility(View.GONE);
        root.addView(warning, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        menu = new MenuPanel(this, MenuSections.title(this, "Video Loop"), this::buildMenu);
        root.addView(menu, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) {
                    errorsInARow = 0;
                    playNext();
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                menu.refresh();   // keep the Play / Pause label current
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Log.w(TAG, "Cannot play " + currentName() + " (" + error.getErrorCodeName() + ")", error);
                errorsInARow++;
                // If nothing in the list plays, back off instead of spinning.
                long delay = errorsInARow >= Math.max(1, playlist.size()) ? RETRY_EMPTY_MS : 500;
                if (errorsInARow >= Math.max(1, playlist.size())) {
                    showMessage("None of the videos could be played.\nTry MP4 (H.264) files. Retrying...");
                    errorsInARow = 0;
                }
                handler.postDelayed(playNextRunnable, delay);
            }

            @Override
            public void onTracksChanged(Tracks tracks) {
                checkAudio(tracks);
            }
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
        menu.close();
        handler.removeCallbacks(playNextRunnable);
        player.stop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        player.release();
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
                next();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                previous();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MENU:
                event.startTracking();   // opens the menu on release
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) player.play();
                else if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) player.pause();
                else togglePause();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MENU:
                if (event.isTracking() && !event.isCanceled()) menu.open();
                return true;
            default:
                return super.onKeyUp(keyCode, event);
        }
    }

    // ---------------------------------------------------------------- menu

    private void buildMenu(MenuPanel.Page p) {
        p.header("Video Loop");
        p.action(player.getPlayWhenReady() ? "Pause" : "Play", this::togglePause);
        p.action("Next video", this::next);
        p.action("Previous video", this::previous);
        p.action("Restart this video", () -> player.seekTo(0));
        p.page("Jump to video", playlist.isEmpty() ? "" : (index + 1) + " of " + playlist.size(),
                this::buildVideoList);
        p.action("Reload videos folder", this::reload);

        p.header("Mode");
        p.action("Switch to Test Patterns", this::switchToPatterns);

        MenuSections.addStartupAndAbout(this, p);
    }

    private void buildVideoList(MenuPanel.Page p) {
        p.header(playlist.size() + " videos");
        for (int i = 0; i < playlist.size(); i++) {
            final int target = i;
            p.action((i == index ? "» " : "") + playlist.get(i).getName(), () -> {
                index = target - 1;
                playNext();
                menu.close();
            });
            if (i == index) p.selectLast();
        }
    }

    private void togglePause() {
        player.setPlayWhenReady(!player.getPlayWhenReady());
    }

    private void next() {
        playNext();
    }

    private void previous() {
        index -= 2;
        playNext();
    }

    private void reload() {
        playlist.clear();
        index = -1;
        playNext();
    }

    // ---------------------------------------------------------------- playback

    private void playNext() {
        handler.removeCallbacks(playNextRunnable);
        if (playlist.isEmpty() || index + 1 >= playlist.size()) {
            scan();
            if (index + 1 >= playlist.size()) index = -1;   // wrap around to the first video
        }
        if (playlist.isEmpty()) {
            player.stop();
            if (!permissionPending) {
                switchToPatterns();
                return;
            }
            // Still waiting for the storage permission: the Movies folder may hold videos.
            List<File> dirs = Util.videoDirs(this);
            showMessage("No videos found.\n\nCopy videos to:\n" + dirs.get(0).getAbsolutePath()
                    + "\nor\n" + dirs.get(1).getAbsolutePath()
                    + "\n\n(install.bat does this for you)");
            handler.postDelayed(playNextRunnable, RETRY_EMPTY_MS);
            return;
        }
        if (index < -1) index = playlist.size() - 2;        // "previous" from the first video wraps to the last
        index = (index + 1) % playlist.size();

        File f = playlist.get(index);
        Log.i(TAG, "Playing " + f);
        message.setVisibility(View.GONE);
        handler.removeCallbacks(hideWarning);
        warning.setVisibility(View.GONE);
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)));
        player.prepare();
        player.play();
        menu.refresh();
    }

    /** No videos to play (or chosen in the menu): show the test patterns. */
    private void switchToPatterns() {
        if (switchedToPatterns) return;
        switchedToPatterns = true;
        Log.i(TAG, "Switching to test patterns");
        menu.close();
        startActivity(new Intent(this, TestPatternActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void scan() {
        playlist.clear();
        playlist.addAll(Util.scanVideos(this));
        Log.i(TAG, "Found " + playlist.size() + " video(s)");
    }

    private String currentName() {
        return (index >= 0 && index < playlist.size()) ? playlist.get(index).getName() : "?";
    }

    /**
     * Warns when a video has audio but none of its audio tracks can be played (no decoder and the
     * TV / receiver doesn't accept that format over HDMI), so silence isn't a mystery.
     */
    private void checkAudio(Tracks tracks) {
        if (tracks.isEmpty() || !tracks.containsType(C.TRACK_TYPE_AUDIO)
                || tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)) {
            return;
        }
        List<String> formats = new ArrayList<>();
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                String mime = group.getTrackFormat(i).sampleMimeType;
                if (mime != null && !formats.contains(mime)) formats.add(mime);
            }
        }
        String text = "No sound: audio format " + formats + " is not supported by this device/TV."
                + " Convert the audio to AAC.";
        Log.w(TAG, currentName() + ": " + text);
        warning.setText(currentName() + "\n" + text);
        warning.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideWarning);
        handler.postDelayed(hideWarning, 15_000);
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
