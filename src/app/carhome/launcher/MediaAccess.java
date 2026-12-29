package app.carhome.launcher;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Media-session permission bridge and event-driven Google Maps navigation listener. */
public class MediaAccess extends NotificationListenerService {
    static final String MAPS_PACKAGE = "com.google.android.apps.maps";
    private final Map<String, StatusBarNotification> routes = new LinkedHashMap<>();
    private final Map<String, NavigationParser.State> parsed = new LinkedHashMap<>();

    @Override public void onListenerConnected() {
        routes.clear(); parsed.clear();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) for (StatusBarNotification s : active) update(s, false);
        } catch (RuntimeException ignored) { /* Android can disconnect during the initial snapshot. */ }
        publish();
    }

    @Override public void onNotificationPosted(StatusBarNotification s) { update(s, true); }
    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (s != null && MAPS_PACKAGE.equals(s.getPackageName())) {
            routes.remove(s.getKey()); parsed.remove(s.getKey()); publish();
        }
    }
    @Override public void onListenerDisconnected() { routes.clear(); parsed.clear(); NavigationFeed.set(null, null); }

    private void update(StatusBarNotification s, boolean notify) {
        if (s == null || !MAPS_PACKAGE.equals(s.getPackageName())) return;
        String key = s.getKey();
        routes.remove(key); parsed.remove(key);
        try {
            Notification n = s.getNotification();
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
}
