package local.videoloop;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/** Re-opens whichever mode (videos or test patterns) was used last, shortly after boot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        // Give the Google TV home screen a few seconds to settle so it doesn't cover us.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Class<?> target = Prefs.MODE_PATTERNS.equals(Prefs.mode(app))
                    ? TestPatternActivity.class : MainActivity.class;
            Intent start = new Intent(app, target)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            app.startActivity(start);
            pending.finish();
        }, 6000);
    }
}
