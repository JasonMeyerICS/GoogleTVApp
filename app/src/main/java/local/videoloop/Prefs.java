package local.videoloop;

import android.content.Context;

/** Remembers which mode was used last, so the Chromecast boots back into it. */
final class Prefs {
    static final String MODE_VIDEO = "video";
    static final String MODE_PATTERNS = "patterns";

    private Prefs() {}

    static void setMode(Context c, String mode) {
        c.getSharedPreferences("videoloop", Context.MODE_PRIVATE).edit().putString("mode", mode).apply();
    }

    static String mode(Context c) {
        return c.getSharedPreferences("videoloop", Context.MODE_PRIVATE).getString("mode", MODE_VIDEO);
    }
}
