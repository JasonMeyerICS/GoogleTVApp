package local.videoloop;

import android.content.Context;
import android.content.SharedPreferences;

/** Remembers which mode was used last, so the Chromecast boots back into it. */
final class Prefs {
    static final String MODE_VIDEO = "video";
    static final String MODE_PATTERNS = "patterns";

    private static final String KEY_MODE = "mode";
    private static final String KEY_QUICK_REPLUG = "quickReplugArmed";
    private static final String KEY_TONE = "toneEnabled";
    private static final String KEY_PATTERN_SECONDS = "patternSeconds";
    private static final String KEY_BOOT_MODE = "bootMode";
    private static final String KEY_REPLUG_ENABLED = "quickReplugEnabled";
    private static final String KEY_TONE_TYPE = "toneType";
    private static final String KEY_TONE_LEVEL = "toneLevel";

    /** What to open at boot. */
    static final String BOOT_LAST = "last";
    static final String BOOT_VIDEO = "video";
    static final String BOOT_PATTERNS = "patterns";

    private Prefs() {}

    static String bootMode(Context c) {
        return prefs(c).getString(KEY_BOOT_MODE, BOOT_LAST);
    }

    static void setBootMode(Context c, String mode) {
        prefs(c).edit().putString(KEY_BOOT_MODE, mode).commit();
    }

    /** Quick re-plug mode switching (only used when booting into the last-used mode). */
    static boolean quickReplugEnabled(Context c) {
        return prefs(c).getBoolean(KEY_REPLUG_ENABLED, true);
    }

    static void setQuickReplugEnabled(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(KEY_REPLUG_ENABLED, enabled).commit();
    }

    /** One of the TonePlayer.TYPE_* constants. */
    static int toneType(Context c) {
        return prefs(c).getInt(KEY_TONE_TYPE, TonePlayer.TYPE_SWEEP);
    }

    static void setToneType(Context c, int type) {
        prefs(c).edit().putInt(KEY_TONE_TYPE, type).commit();
    }

    /** Test tone level in dBFS. */
    static int toneLevel(Context c) {
        return prefs(c).getInt(KEY_TONE_LEVEL, TonePlayer.DEFAULT_LEVEL_DBFS);
    }

    static void setToneLevel(Context c, int dbfs) {
        prefs(c).edit().putInt(KEY_TONE_LEVEL, dbfs).commit();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("videoloop", Context.MODE_PRIVATE);
    }

    static void setMode(Context c, String mode) {
        // commit, not apply: the power may be pulled right after a mode change.
        prefs(c).edit().putString(KEY_MODE, mode).commit();
    }

    static String mode(Context c) {
        return prefs(c).getString(KEY_MODE, MODE_VIDEO);
    }

    /** Seconds each test pattern stays on screen. */
    static int patternSeconds(Context c) {
        return prefs(c).getInt(KEY_PATTERN_SECONDS, 10);
    }

    static void setPatternSeconds(Context c, int seconds) {
        prefs(c).edit().putInt(KEY_PATTERN_SECONDS, seconds).commit();
    }

    /** Test-pattern audio tone on/off. On by default, since the device usually has no remote. */
    static boolean toneEnabled(Context c) {
        return prefs(c).getBoolean(KEY_TONE, true);
    }

    static void setToneEnabled(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(KEY_TONE, enabled).commit();
    }

    /**
     * True while a boot is "fresh". Set at boot and cleared after the device has stayed on for a
     * while, so if it is still set at the next boot, the power was cut shortly after starting.
     * Written synchronously (commit) because the power may be pulled at any moment.
     */
    static boolean quickReplugArmed(Context c) {
        return prefs(c).getBoolean(KEY_QUICK_REPLUG, false);
    }

    static void setQuickReplugArmed(Context c, boolean armed) {
        prefs(c).edit().putBoolean(KEY_QUICK_REPLUG, armed).commit();
    }
}
