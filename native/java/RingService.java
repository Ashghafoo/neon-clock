package app.neon.clock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import java.util.ArrayDeque;
import org.json.JSONObject;

/** Plays the alarm in the foreground until Stop or Snooze, for at most ten minutes. */
public class RingService extends Service {
    static final String STOP = "app.neon.clock.STOP";
    static final String SNOOZE = "app.neon.clock.SNOOZE";
    static final String DONE = "app.neon.clock.DONE";
    private static final String CHANNEL = "ringing";
    private static final int NOTE = 1;

    private final ArrayDeque<Intent> queue = new ArrayDeque<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Intent current;
    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock lock;
    private float target = 0.7f;
    private float level = 1f;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (STOP.equals(action) || SNOOZE.equals(action)) {
            if (SNOOZE.equals(action) && current != null) {
                try {
                    Scheduler.snooze(this, current.getStringExtra("id"));
                } catch (Exception e) {
                    Log.e("neonClock", "Could not snooze", e);
                }
            }
            next();
        } else if (intent != null) {
            if (current == null) {
                current = intent;
                begin();
            } else {
                queue.add(intent);
                foreground();
            }
        }
        return START_NOT_STICKY;
    }

    private void foreground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Alarms and timers", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);

        String id = current.getStringExtra("id");
        String label = current.getStringExtra("label");
        PendingIntent screen = PendingIntent.getActivity(this, 0,
            new Intent(this, RingActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("label", label)
                .putExtra("timer", Scheduler.TIMER_ID.equals(id)),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_neon)
            .setContentTitle(label)
            .setContentText("neon Clock")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .addAction(0, "Stop", button(STOP));
        if (!Scheduler.TIMER_ID.equals(id)) b.addAction(0, "Snooze", button(SNOOZE));
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTE, n);
    }

    private PendingIntent button(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, RingService.class).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void begin() {
        foreground();
        quiet();
        JSONObject p = new JSONObject();
        try {
            p = Scheduler.data(this).getJSONObject("prefs");
        } catch (Exception ignored) {
            // defaults apply
        }
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "neonClock:ring");
        lock.acquire(11 * 60000L);

        String name = current.getStringExtra("sound");
        int res = "Tide".equals(name) ? R.raw.tide : "Chime".equals(name) ? R.raw.chime : "Pulse".equals(name) ? R.raw.pulse : R.raw.neon;
        AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        player = MediaPlayer.create(this, res, attrs, getSystemService(AudioManager.class).generateAudioSessionId());
        target = p.optInt("volume", 70) / 100f;
        boolean gradual = p.optBoolean("gradual", true) && !Scheduler.TIMER_ID.equals(current.getStringExtra("id"));
        level = gradual ? 0.2f : 1f;
        if (player != null) {
            player.setLooping(true);
            player.setVolume(target * level, target * level);
            player.start();
        }
        if (p.optBoolean("vibrate", true)) {
            vibrator = getSystemService(Vibrator.class);
            vibrator.vibrate(VibrationEffect.createWaveform(new long[] { 0, 300, 150, 300, 850 }, 0), attrs);
        }
        handler.postDelayed(rise, 1600);
        handler.postDelayed(this::timeOut, 10 * 60000L);
    }

    private final Runnable rise = new Runnable() {
        @Override
        public void run() {
            if (player == null || level >= 1f) return;
            level = Math.min(1f, level + 0.12f);
            player.setVolume(target * level, target * level);
            handler.postDelayed(this, 1600);
        }
    };

    private void timeOut() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(3, new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_neon)
            .setContentTitle("Missed: " + current.getStringExtra("label"))
            .setAutoCancel(true)
            .build());
        next();
    }

    private void next() {
        quiet();
        sendBroadcast(new Intent(DONE).setPackage(getPackageName()));
        current = queue.poll();
        if (current != null) {
            begin();
            return;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void quiet() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
        if (lock != null && lock.isHeld()) lock.release();
    }

    @Override
    public void onDestroy() {
        quiet();
        super.onDestroy();
    }
}
