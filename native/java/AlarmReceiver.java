package app.neon.clock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        try {
            JSONObject a = Scheduler.fired(c, intent.getStringExtra("id"));
            if (a == null) return;
            if (a.optBoolean("quiet")) {
                Scheduler.remind(c, a.optString("label", "Bedtime"));
                return;
            }
            ContextCompat.startForegroundService(c, new Intent(c, RingService.class)
                .putExtra("id", a.getString("id"))
                .putExtra("label", a.optString("label").isEmpty() ? "Alarm" : a.optString("label"))
                .putExtra("sound", a.optString("sound", "Neon")));
        } catch (Exception e) {
            Log.e("neonClock", "Could not ring", e);
        }
    }
}
