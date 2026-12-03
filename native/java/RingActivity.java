package app.neon.clock;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import androidx.core.content.ContextCompat;

/** AuraUI ringing screen, shown over the lock screen. */
public class RingActivity extends Activity {
    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ContextCompat.registerReceiver(this, done, new IntentFilter(RingService.DONE), ContextCompat.RECEIVER_NOT_EXPORTED);
        build();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        build();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.BLACK);

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm");
        clock.setTextSize(64);
        clock.setTextColor(Color.WHITE);
        clock.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(10), Color.rgb(56, 85, 93));
        clock.setBackground(ring);
        root.addView(clock, new LinearLayout.LayoutParams(dp(250), dp(250)));

        TextView label = new TextView(this);
        label.setText(getIntent().getStringExtra("label"));
        label.setTextSize(22);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Color.WHITE);
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.addView(label);

        boolean timer = getIntent().getBooleanExtra("timer", false);
        root.addView(pill(timer ? "Done" : "Stop", RingService.STOP), pillParams());
        if (!timer) root.addView(pill("Snooze", RingService.SNOOZE), pillParams());
        setContentView(root);
    }

    private View pill(String text, String action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(19);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(29, 44, 49));
        bg.setCornerRadius(dp(99));
        bg.setStroke(dp(1), Color.argb(70, 255, 255, 255));
        b.setBackground(bg);
        b.setOnClickListener(v -> startService(new Intent(this, RingService.class).setAction(action)));
        return b;
    }

    private LinearLayout.LayoutParams pillParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(210), dp(58));
        p.topMargin = dp(14);
        return p;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(done);
        super.onDestroy();
    }
}
