package app.carhome.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/** Debug-only visual preview. Every state is labelled as simulated. No actions are executed. */
public final class SarthiPreviewReceiver extends BroadcastReceiver {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static int sequence;
    @Override public void onReceive(Context c, Intent i) {
        SarthiService.Host h = SarthiService.currentHost();
        if (h == null) return;
        String hold = i.getStringExtra("hold");
        if (hold != null) {
            ++sequence;
            h.sarthiState(hold, "Preview: Nashik cha map lavto");
            h.sarthiState("level", "9");
            return;
        }
        String scenario = i.getStringExtra("scenario");
        int token = ++sequence;
        if ("hide".equals(scenario)) { h.sarthiState("hidden", ""); return; }
        if ("greeting".equals(scenario)) {
            h.sarthiState("speaking", "Preview: Welcome to i20! Have a good day.");
            MAIN.postDelayed(() -> {
                if (token == sequence) h.sarthiState("speaking", "Preview: Good morning Omkar");
            }, 2200);
            MAIN.postDelayed(() -> {
                if (token == sequence) h.sarthiState("hidden", "");
            }, 4500);
            return;
        }
        String phrase = "music".equals(scenario) ? "Play a song" :
                "unknown".equals(scenario) ? "Unrecognized phrase" :
                "greeting".equals(scenario) ? "Welcome to i20!" : "Nashik cha map lavto...";
        h.sarthiState("speaking", "Preview: Ha, sanga?");
        for (int n = 0; n < 45; n++) {
            final int frame = n;
            MAIN.postDelayed(() -> {
                if (token != sequence) return;
                SarthiService.Host host = SarthiService.currentHost();
                if (host == null) return;
                if (frame == 5) host.sarthiState("listening", "Preview: " + phrase);
                if (frame >= 5 && frame < 24)
                    host.sarthiState("level", Float.toString(2 + 8 * (float)Math.abs(Math.sin(frame * .7))));
                if (frame == 24) host.sarthiState("speaking", "Preview: " +
                        ("unknown".equals(scenario) ? "Samajla nahi, parat sanga na" :
                         "music".equals(scenario) ? "Gaana lavat aahe" :
                         "greeting".equals(scenario) ? "Good morning Omkar" : "Map lavat aahe"));
                if (frame == 33 && !"unknown".equals(scenario)) host.sarthiState("done", "Preview: " + phrase);
                if (frame == 44) host.sarthiState("hidden", "");
            }, 100 + n * 100L);
        }
    }
}
