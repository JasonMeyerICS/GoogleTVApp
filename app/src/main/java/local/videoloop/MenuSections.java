package local.videoloop;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

/** Menu sections shared by Video Loop and Test Patterns: Startup and About. */
final class MenuSections {
    private static final String[] BOOT_VALUES = {Prefs.BOOT_LAST, Prefs.BOOT_VIDEO, Prefs.BOOT_PATTERNS};
    private static final String[] BOOT_NAMES = {"Last used", "Video Loop", "Test Patterns"};

    private MenuSections() {}

    /** Menu title, e.g. "Video Loop  v2.0". */
    static String title(Context c, String name) {
        return name + "   v" + versionName(c);
    }

    static void addStartupAndAbout(Activity a, MenuPanel.Page p) {
        p.header("Startup");
        int boot = 0;
        String current = Prefs.bootMode(a);
        for (int i = 0; i < BOOT_VALUES.length; i++) if (BOOT_VALUES[i].equals(current)) boot = i;
        final int b = boot;
        p.choice("Start in", BOOT_NAMES[b],
                d -> Prefs.setBootMode(a, BOOT_VALUES[wrap(b + d, BOOT_VALUES.length)]));

        final boolean lastUsed = b == 0;
        final boolean replug = Prefs.quickReplugEnabled(a);
        p.choice("Quick re-plug switch", lastUsed ? (replug ? "On" : "Off") : "Not used",
                d -> { if (lastUsed) Prefs.setQuickReplugEnabled(a, !replug); });

        p.header("About");
        p.page("App & device info", "v" + versionName(a), page -> AboutInfo.build(a, page));
    }

    static int wrap(int i, int n) { return ((i % n) + n) % n; }

    static String versionName(Context c) {
        PackageInfo pi = packageInfo(c);
        return pi != null && pi.versionName != null ? pi.versionName : "?";
    }

    static PackageInfo packageInfo(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }
}
