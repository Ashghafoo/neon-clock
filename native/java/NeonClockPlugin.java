package app.neon.clock;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Window;
import android.view.WindowManager;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONException;

@CapacitorPlugin(name = "NeonClock")
public class NeonClockPlugin extends Plugin {

    @PluginMethod
    public void sync(PluginCall call) {
        try {
            Scheduler.sync(getContext(), call.getString("data", "{}"));
            call.resolve();
        } catch (JSONException | SecurityException e) {
            call.reject(e.getMessage());
        }
    }

    @PluginMethod
    public void pull(PluginCall call) {
        try {
            JSObject out = new JSObject();
            out.put("snoozes", Scheduler.takeSnoozes(getContext()));
            call.resolve(out);
        } catch (JSONException e) {
            call.reject(e.getMessage());
        }
    }

    @PluginMethod
    public void status(PluginCall call) {
        Context c = getContext();
        AlarmManager am = c.getSystemService(AlarmManager.class);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        PowerManager pm = c.getSystemService(PowerManager.class);
        JSObject out = new JSObject();
        out.put("notifications", NotificationManagerCompat.from(c).areNotificationsEnabled());
        out.put("exact", Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms());
        out.put("fullScreen", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent());
        out.put("battery", pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        call.resolve(out);
    }

    @PluginMethod
    public void request(PluginCall call) {
        String name = call.getString("name", "");
        Context c = getContext();
        Uri pkg = Uri.parse("package:" + c.getPackageName());
        Intent i = null;
        if ("notifications".equals(name)) {
            if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) {
                boolean asked = c.getSharedPreferences("neon", 0).getBoolean("askedNotifications", false);
                if (Build.VERSION.SDK_INT >= 33 && !asked) {
                    c.getSharedPreferences("neon", 0).edit().putBoolean("askedNotifications", true).apply();
                    ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.POST_NOTIFICATIONS }, 1);
                } else {
                    i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
                }
            }
        } else if ("exact".equals(name) && Build.VERSION.SDK_INT >= 31) {
            i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
        } else if ("fullScreen".equals(name) && Build.VERSION.SDK_INT >= 34) {
            i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg);
        } else if ("battery".equals(name)) {
            i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        }
        // The settings screen returns to the app, which refreshes the permission list on resume.
        if (i != null) getActivity().startActivity(i);
        call.resolve();
    }

    /** Status and navigation bar heights in CSS pixels, for edge-to-edge layout. */
    @PluginMethod
    public void insets(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            JSObject out = new JSObject();
            WindowInsetsCompat all = ViewCompat.getRootWindowInsets(getActivity().getWindow().getDecorView());
            float density = getContext().getResources().getDisplayMetrics().density;
            Insets bars = all == null ? Insets.NONE
                : all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            out.put("top", (double) (bars.top / density));
            out.put("bottom", (double) (bars.bottom / density));
            call.resolve(out);
        });
    }

    /** The system (wallpaper) palette. Empty before Android 12. */
    @PluginMethod
    public void palette(PluginCall call) {
        JSObject out = new JSObject();
        if (Build.VERSION.SDK_INT >= 31) {
            color(out, "a1_100", android.R.color.system_accent1_100);
            color(out, "a1_300", android.R.color.system_accent1_300);
            color(out, "a1_600", android.R.color.system_accent1_600);
            color(out, "a1_900", android.R.color.system_accent1_900);
            color(out, "a2_100", android.R.color.system_accent2_100);
            color(out, "a2_300", android.R.color.system_accent2_300);
            color(out, "a2_500", android.R.color.system_accent2_500);
            color(out, "a2_600", android.R.color.system_accent2_600);
            color(out, "a2_700", android.R.color.system_accent2_700);
            color(out, "a2_800", android.R.color.system_accent2_800);
            color(out, "n1_10", android.R.color.system_neutral1_10);
            color(out, "n1_50", android.R.color.system_neutral1_50);
            color(out, "n1_900", android.R.color.system_neutral1_900);
            color(out, "n2_400", android.R.color.system_neutral2_400);
            color(out, "n2_600", android.R.color.system_neutral2_600);
            color(out, "n2_800", android.R.color.system_neutral2_800);
        }
        call.resolve(out);
    }

    private void color(JSObject out, String name, int id) {
        out.put(name, String.format("#%06X", 0xFFFFFF & ContextCompat.getColor(getContext(), id)));
    }

    @PluginMethod
    public void keepAwake(PluginCall call) {
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", false));
        getActivity().runOnUiThread(() -> {
            if (on) getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            call.resolve();
        });
    }

    @PluginMethod
    public void bars(PluginCall call) {
        String color = call.getString("color", "#000000");
        boolean light = Boolean.TRUE.equals(call.getBoolean("light", false));
        getActivity().runOnUiThread(() -> {
            try {
                Window w = getActivity().getWindow();
                int value = Color.parseColor(color);
                w.getDecorView().setBackgroundColor(value);
                w.setStatusBarColor(Color.TRANSPARENT);
                w.setNavigationBarColor(Color.TRANSPARENT);
                if (Build.VERSION.SDK_INT >= 29) {
                    w.setStatusBarContrastEnforced(false);
                    w.setNavigationBarContrastEnforced(false);
                }
                WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(w, w.getDecorView());
                bars.setAppearanceLightStatusBars(light);
                bars.setAppearanceLightNavigationBars(light);
            } catch (IllegalArgumentException ignored) {
                // keep the previous colour
            }
            call.resolve();
        });
    }
}
