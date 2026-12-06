package app.neon.clock;

import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.os.Bundle;
import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private OnBackPressedCallback predictiveBack;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NeonClockPlugin.class);
        super.onCreate(savedInstanceState);
        // Phones stay upright; tablets rotate freely.
        if (getResources().getConfiguration().smallestScreenWidthDp < 600) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        // Draw behind the status and navigation bars.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        // The keyboard still has to push the page up.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (view, insets) -> {
            view.setPadding(0, 0, 0, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            return insets;
        });
    }

    // Predictive back. Registered after Capacitor's own handler so it is asked first. Android 14+
    // reports the swipe as it happens and the page animates along with the finger; Android 13 only
    // reports the final back. The page does what its back button always did (see index.html).
    @Override
    protected void onResume() {
        super.onResume();
        if (predictiveBack == null) {
            predictiveBack = new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackStarted(@NonNull BackEventCompat event) {
                    page("window.neonBackStart&&neonBackStart(" + event.getSwipeEdge() + ")", null);
                }

                @Override
                public void handleOnBackProgressed(@NonNull BackEventCompat event) {
                    page("window.neonBackProgress&&neonBackProgress(" + event.getProgress() + ")", null);
                }

                @Override
                public void handleOnBackCancelled() {
                    page("window.neonBackCancel&&neonBackCancel()", null);
                }

                @Override
                public void handleOnBackPressed() {
                    // If the page cannot take the back, leave the app as before.
                    page("window.neonBackCommit?(window.neonBackCommit(),true):false", handled -> {
                        if (!"true".equals(handled)) {
                            moveTaskToBack(true);
                        }
                    });
                }
            };
            getOnBackPressedDispatcher().addCallback(this, predictiveBack);
        }
    }

    private void page(String code, android.webkit.ValueCallback<String> done) {
        if (getBridge() == null || getBridge().getWebView() == null) {
            if (done != null) {
                done.onReceiveValue("false");
            }
            return;
        }
        getBridge().getWebView().evaluateJavascript(code, done);
    }
}
