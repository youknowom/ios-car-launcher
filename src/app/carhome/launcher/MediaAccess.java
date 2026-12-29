package app.carhome.launcher;

import android.app.Notification;
import android.app.PendingIntent;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Media-session permission bridge, Google Maps navigation listener, and incoming call banner feed. */
public class MediaAccess extends NotificationListenerService {
    static final String MAPS_PACKAGE = "com.google.android.apps.maps";
    private final Map<String, StatusBarNotification> routes = new LinkedHashMap<>();
    private final Map<String, NavigationParser.State> parsed = new LinkedHashMap<>();
    private final Map<String, CallFeed.Call> calls = new LinkedHashMap<>();

    @Override public void onListenerConnected() {
        routes.clear(); parsed.clear(); calls.clear();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) for (StatusBarNotification s : active) update(s, false);
        } catch (RuntimeException ignored) { /* Android can disconnect during the initial snapshot. */ }
        publish();
        publishCall();
    }

    @Override public void onNotificationPosted(StatusBarNotification s) { update(s, true); }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (s == null) return;
        String key = s.getKey();
        if (MAPS_PACKAGE.equals(s.getPackageName())) {
            routes.remove(key); parsed.remove(key); publish();
        }
        if (calls.remove(key) != null) publishCall();
    }

    @Override public void onListenerDisconnected() {
        routes.clear(); parsed.clear(); calls.clear();
        NavigationFeed.set(null, null);
        CallFeed.set(null);
    }

    private void update(StatusBarNotification s, boolean notify) {
        if (s == null) return;
        String key = s.getKey();
        Notification n = s.getNotification();
        if (n == null) return;

        // Incoming / ongoing call notifications (any dialer/WhatsApp/BT call).
        if (Notification.CATEGORY_CALL.equals(n.category)) {
            calls.remove(key);
            try {
                Bundle extras = n.extras;
                String caller = extras != null && extras.getCharSequence(Notification.EXTRA_TITLE) != null
                        ? extras.getCharSequence(Notification.EXTRA_TITLE).toString() : "Incoming call";
                String status = extras != null && extras.getCharSequence(Notification.EXTRA_TEXT) != null
                        ? extras.getCharSequence(Notification.EXTRA_TEXT).toString() : "";
                PendingIntent answer = null, decline = null;
                if (n.actions != null) {
                    for (Notification.Action a : n.actions) {
                        if (a == null || a.title == null) continue;
                        String t = a.title.toString().toLowerCase(Locale.ROOT);
                        if (answer == null && (t.contains("answer") || t.contains("accept") || t.contains("pick up")))
                            answer = a.actionIntent;
                        else if (decline == null && (t.contains("decline") || t.contains("reject") || t.contains("hang up") || t.contains("end")))
                            decline = a.actionIntent;
                    }
                }
                if (answer != null || decline != null || n.fullScreenIntent != null) {
                    calls.put(key, new CallFeed.Call(caller, status, answer, decline, n.contentIntent));
                }
            } catch (RuntimeException ignored) {}
            if (notify) publishCall();
        }

        if (!MAPS_PACKAGE.equals(s.getPackageName())) return;
        routes.remove(key); parsed.remove(key);
        try {
            boolean category = "navigation".equals(n.category);
            boolean ongoing = s.isOngoing() || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            if (category || ongoing) {
                List<String> fields = new ArrayList<>();
                Bundle extras = n.extras;
                if (extras != null) {
                    for (String k : new String[] {Notification.EXTRA_TITLE, Notification.EXTRA_TEXT,
                            Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT}) {
                        CharSequence v = extras.getCharSequence(k);
                        if (v != null) for (String line : v.toString().split("[\\r\\n]+")) fields.add(line);
                    }
                    CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                    if (lines != null) for (CharSequence v : lines) if (v != null) fields.add(v.toString());
                }
                NavigationParser.State state = NavigationParser.parse(category, ongoing, fields.toArray(new String[0]));
                if (state != null) { routes.put(key, s); parsed.put(key, state); }
            }
        } catch (RuntimeException ignored) { /* Malformed or unavailable extras must not crash the launcher. */ }
        if (notify) publish();
    }

    private void publish() {
        String latest = null;
        for (String key : routes.keySet()) latest = key;
        NavigationFeed.set(latest == null ? null : parsed.get(latest),
                latest == null ? null : routes.get(latest).getNotification().contentIntent);
    }

    private void publishCall() {
        CallFeed.Call latest = null;
        for (CallFeed.Call c : calls.values()) latest = c;
        CallFeed.set(latest);
    }
}
