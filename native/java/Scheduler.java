package app.neon.clock;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Owns the schedule so alarms and timers work while the web view is closed. */
final class Scheduler {
    static final String TIMER_ID = "timer";
    private static final String STATUS_CHANNEL = "status";
    private static final int TIMER_NOTE = 2;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("neon", 0);
    }

    static JSONObject data(Context c) throws JSONException {
        return new JSONObject(prefs(c).getString("data", "{\"alarms\":[],\"timer\":{},\"prefs\":{}}"));
    }

    private static void store(Context c, JSONObject d) {
        prefs(c).edit().putString("data", d.toString()).commit();
    }

    private static JSONObject snoozes(Context c) throws JSONException {
        return new JSONObject(prefs(c).getString("snoozes", "{}"));
    }

    static synchronized JSONObject takeSnoozes(Context c) throws JSONException {
        JSONObject s = snoozes(c);
        prefs(c).edit().remove("snoozes").commit();
        return s;
    }

    static synchronized void sync(Context c, String json) throws JSONException {
        JSONObject next = new JSONObject(json);
        // A snooze made on the ringing screen wins until the web app has collected it.
        JSONObject pending = snoozes(c);
        JSONArray alarms = next.getJSONArray("alarms");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.getJSONObject(i);
            ids.add(a.getString("id"));
            if (pending.has(a.getString("id"))) a.put("snooze", pending.getLong(a.getString("id"))).put("on", true);
        }
        JSONArray old = data(c).getJSONArray("alarms");
        for (int i = 0; i < old.length(); i++) {
            String id = old.getJSONObject(i).getString("id");
            if (!ids.contains(id)) cancel(c, id);
        }
        store(c, next);
        scheduleAll(c);
    }

    static synchronized void scheduleAll(Context c) throws JSONException {
        long now = System.currentTimeMillis();
        JSONObject d = data(c);
        JSONArray alarms = d.getJSONArray("alarms");
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.getJSONObject(i);
            String id = a.getString("id");
            if (!a.optBoolean("on")) {
                cancel(c, id);
                continue;
            }
            long at = a.optLong("snooze") > 0 ? a.optLong("snooze") : a.optLong("next");
            // Leave an alarm that is due right now so that it can still be delivered.
            if (at <= now && now - at < 10000) continue;
            if (at <= now) {
                if (a.getJSONArray("days").length() == 0) {
                    cancel(c, id);
                    continue;
                }
                at = nextAt(a, now);
                a.put("next", at).put("snooze", 0);
            }
            set(c, id, at);
        }
        store(c, d);

        JSONObject t = d.optJSONObject("timer");
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (t != null && "run".equals(t.optString("state")) && t.optLong("end") > now) {
            set(c, TIMER_ID, t.getLong("end"));
            showTimer(c, t.getLong("end"));
        } else {
            if (t == null || !"run".equals(t.optString("state")) || now - t.optLong("end") >= 10000) cancel(c, TIMER_ID);
            nm.cancel(TIMER_NOTE);
        }
    }

    /** Called when an alarm is delivered. Returns the alarm, or null if it no longer applies. */
    static synchronized JSONObject fired(Context c, String id) throws JSONException {
        JSONObject d = data(c);
        long now = System.currentTimeMillis();
        if (TIMER_ID.equals(id)) {
            JSONObject t = d.getJSONObject("timer");
            if (!"run".equals(t.optString("state"))) return null;
            t.put("state", "idle");
            store(c, d);
            c.getSystemService(NotificationManager.class).cancel(TIMER_NOTE);
            return new JSONObject().put("id", TIMER_ID).put("label", "Time’s up")
                .put("sound", d.getJSONObject("prefs").optString("tsound", "Chime"));
        }
        JSONArray alarms = d.getJSONArray("alarms");
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.getJSONObject(i);
            if (!id.equals(a.getString("id")) || !a.optBoolean("on")) continue;
            a.put("snooze", 0);
            if (a.getJSONArray("days").length() > 0) {
                long at = nextAt(a, now);
                a.put("next", at);
                set(c, id, at);
            } else {
                a.put("on", false);
            }
            store(c, d);
            JSONObject s = snoozes(c);
            s.remove(id);
            prefs(c).edit().putString("snoozes", s.toString()).commit();
            return a;
        }
        return null;
    }

    static synchronized void snooze(Context c, String id) throws JSONException {
        JSONObject d = data(c);
        long at = System.currentTimeMillis() + d.getJSONObject("prefs").optInt("snooze", 9) * 60000L;
        JSONArray alarms = d.getJSONArray("alarms");
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.getJSONObject(i);
            if (!id.equals(a.getString("id"))) continue;
            a.put("snooze", at).put("on", true);
            store(c, d);
            prefs(c).edit().putString("snoozes", snoozes(c).put(id, at).toString()).commit();
            set(c, id, at);
        }
    }

    /** A quiet reminder, used for bedtime: a notification without the ringing screen. */
    static void remind(Context c, String title) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("bedtime", "Bedtime reminder", NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(4, new NotificationCompat.Builder(c, "bedtime")
            .setSmallIcon(R.drawable.ic_stat_neon)
            .setContentTitle(title)
            .setContentText("Time to wind down")
            .setAutoCancel(true)
            .setContentIntent(open(c))
            .build());
    }

    static long nextAt(JSONObject a, long from) throws JSONException {
        String[] time = a.getString("time").split(":");
        Set<Integer> days = new HashSet<>();
        JSONArray list = a.getJSONArray("days");
        for (int i = 0; i < list.length(); i++) days.add(list.getInt(i));
        for (int i = 0; i < 9; i++) {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(from);
            k.add(Calendar.DAY_OF_MONTH, i);
            k.set(Calendar.HOUR_OF_DAY, Integer.parseInt(time[0]));
            k.set(Calendar.MINUTE, Integer.parseInt(time[1]));
            k.set(Calendar.SECOND, 0);
            k.set(Calendar.MILLISECOND, 0);
            if (k.getTimeInMillis() > from && (days.isEmpty() || days.contains(k.get(Calendar.DAY_OF_WEEK) - 1)))
                return k.getTimeInMillis();
        }
        return from + 86400000L;
    }

    /** One-shot alarms keep their wall-clock time when the clock or time zone changes. */
    static synchronized void retime(Context c) throws JSONException {
        JSONObject d = data(c);
        JSONArray alarms = d.getJSONArray("alarms");
        long now = System.currentTimeMillis();
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.getJSONObject(i);
            if (a.optBoolean("on")) a.put("next", nextAt(a, now));
        }
        store(c, d);
        scheduleAll(c);
    }

    private static PendingIntent operation(Context c, String id) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction("app.neon.clock.FIRE." + id).putExtra("id", id);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent open(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    private static void set(Context c, String id, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation(c, id));
            return;
        }
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, open(c)), operation(c, id));
    }

    private static void cancel(Context c, String id) {
        c.getSystemService(AlarmManager.class).cancel(operation(c, id));
    }

    private static void showTimer(Context c, long end) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(STATUS_CHANNEL, "Running timer", NotificationManager.IMPORTANCE_LOW));
        Notification n = new NotificationCompat.Builder(c, STATUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_neon)
            .setContentTitle("Timer running")
            .setWhen(end)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(c))
            .build();
        nm.notify(TIMER_NOTE, n);
    }
}
