package local.videoloop;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Re-opens whichever mode (videos or test patterns) was used last, shortly after boot.
 *
 * No remote needed to switch modes: power-cycle it quickly. If the Chromecast is unplugged
 * within {@link #QUICK_REPLUG_WINDOW_MS} of the app starting, the next boot opens the other mode.
 * Normal power outages (after it has been running a while) keep the current mode.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "VideoLoop";
    private static final long START_DELAY_MS = 6_000;
    static final long QUICK_REPLUG_WINDOW_MS = 2 * 60_000;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            // An update closes the running app; reopen the mode that was showing (no re-plug logic).
            Context app = context.getApplicationContext();
            boolean patterns = Prefs.MODE_PATTERNS.equals(Prefs.mode(app));
            Log.i(TAG, "App updated, reopening " + (patterns ? "patterns" : "video"));
            app.startActivity(new Intent(app, patterns ? TestPatternActivity.class : MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            return;
        }
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        final Handler handler = new Handler(Looper.getMainLooper());
        // Give the Google TV home screen a few seconds to settle so it doesn't cover us.
        handler.postDelayed(() -> {
            String bootMode = Prefs.bootMode(app);
            boolean patterns;
            if (Prefs.BOOT_LAST.equals(bootMode)) {
                patterns = Prefs.MODE_PATTERNS.equals(Prefs.mode(app));
                if (Prefs.quickReplugEnabled(app) && Prefs.quickReplugArmed(app)) {
                    patterns = !patterns;   // last run was cut short on purpose: switch modes
                    Log.i(TAG, "Quick re-plug detected, switching to " + (patterns ? "patterns" : "video"));
                }
            } else {
                patterns = Prefs.BOOT_PATTERNS.equals(bootMode);   // fixed start mode (set in the menu)
            }
            Prefs.setMode(app, patterns ? Prefs.MODE_PATTERNS : Prefs.MODE_VIDEO);
            Prefs.setQuickReplugArmed(app, true);

            Intent start = new Intent(app, patterns ? TestPatternActivity.class : MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            app.startActivity(start);
            pending.finish();

            // Still powered after the window: this was a normal boot, so don't switch next time.
            // (The process stays alive because the full-screen activity is in the foreground.)
            handler.postDelayed(() -> Prefs.setQuickReplugArmed(app, false), QUICK_REPLUG_WINDOW_MS);
        }, START_DELAY_MS);
    }
}
