package local.videoloop;

import android.app.Activity;
import android.content.Context;
import android.os.Environment;
import android.view.View;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class Util {
    static final List<String> VIDEO_EXT = Arrays.asList(
            ".mp4", ".m4v", ".mkv", ".webm", ".mov", ".3gp", ".ts", ".avi");
    static final List<String> IMAGE_EXT = Arrays.asList(".png", ".jpg", ".jpeg", ".webp", ".bmp");

    private Util() {}

    @SuppressWarnings("deprecation")
    static void hideSystemUi(Activity a) {
        a.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /**
     * Video folders: /sdcard/Android/data/local.videoloop/files/videos (install.bat copies here,
     * no permission needed) and /sdcard/Movies/Autoplay (needs the "videos" permission).
     */
    static List<File> videoDirs(Context c) {
        File appDir = c.getExternalFilesDir("videos"); // created automatically
        if (appDir == null) appDir = new File(c.getFilesDir(), "videos");
        File movies = new File(Environment.getExternalStorageDirectory(), "Movies/Autoplay");
        return Arrays.asList(appDir, movies);
    }

    /** Test image folders: .../files/patterns (install.bat) and /sdcard/Pictures/TestPatterns. */
    static List<File> imageDirs(Context c) {
        List<File> dirs = new ArrayList<>();
        File appDir = c.getExternalFilesDir("patterns"); // created automatically
        if (appDir != null) dirs.add(appDir);
        dirs.add(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "TestPatterns"));
        return dirs;
    }

    static List<File> scanVideos(Context c) { return scan(videoDirs(c), VIDEO_EXT); }

    static List<File> scanImages(Context c) { return scan(imageDirs(c), IMAGE_EXT); }

    /** Files with one of the given extensions in the folders, sorted by name (case-insensitive). */
    static List<File> scan(List<File> dirs, List<String> extensions) {
        List<File> out = new ArrayList<>();
        for (File dir : dirs) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                int dot = name.lastIndexOf('.');
                if (f.isFile() && !name.startsWith(".") && dot >= 0 && extensions.contains(name.substring(dot))) {
                    out.add(f);
                }
            }
        }
        Collections.sort(out, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return out;
    }
}
