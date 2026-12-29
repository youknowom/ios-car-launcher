package app.carhome.launcher;

import android.app.PendingIntent;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In-process, main-thread snapshot. Tracks initial distance for the live trip progress bar. */
final class NavigationFeed {
    private static final Pattern DIST_NUM = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(km|kilometres|kilometers|mi|miles|m|ft|feet|yd|yards)");
    private static NavigationParser.State state;
    private static PendingIntent open;
    private static String routeKey = "";
    private static double initialKm = -1, currentKm = -1;
    private static final Set<Runnable> listeners = new LinkedHashSet<>();

    static NavigationParser.State state() { return state; }
    static void add(Runnable r) { listeners.add(r); }
    static void remove(Runnable r) { listeners.remove(r); }

    /** Returns 0..1 progress along the current route, or -1 if remaining distance is unavailable. */
    static float progress() {
        if (state == null || initialKm <= 0.05 || currentKm < 0) return -1f;
        return (float) Math.max(0.03, Math.min(1.0, 1.0 - currentKm / initialKm));
    }

    private static double parseKm(String text) {
        if (text == null || text.isEmpty()) return -1;
        Matcher m = DIST_NUM.matcher(text);
        if (!m.find()) return -1;
        try {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            String u = m.group(2).toLowerCase(Locale.ROOT);
            if (u.startsWith("km") || u.startsWith("kilom")) return v;
            if (u.startsWith("mi")) return v * 1.60934;
            if (u.equals("m")) return v / 1000.0;
            if (u.startsWith("ft") || u.startsWith("feet")) return v * 0.0003048;
            if (u.startsWith("yd") || u.startsWith("yard")) return v * 0.0009144;
            return v;
        } catch (NumberFormatException e) { return -1; }
    }

    static void set(NavigationParser.State s, PendingIntent intent) {
        if (s == null) {
            routeKey = "";
            initialKm = -1;
            currentKm = -1;
        } else {
            double km = parseKm(s.remaining);
            String key = s.destination == null ? "" : s.destination.trim().toLowerCase(Locale.ROOT);
            if (!key.equals(routeKey) || (km > 0 && initialKm <= 0)) {
                routeKey = key;
                initialKm = km;
            } else if (km > initialKm) {
                // Reroute increased distance: expand baseline cleanly so bar stays monotonic.
                initialKm = km;
            }
            currentKm = km;
        }
        boolean changed = !java.util.Objects.equals(state, s);
        state = s;
        open = intent;
        if (changed) for (Runnable r : new LinkedHashSet<>(listeners)) r.run();
    }

    static boolean open() {
        if (open == null) return false;
        try { open.send(); return true; } catch (PendingIntent.CanceledException | RuntimeException e) { return false; }
    }
    private NavigationFeed() {}
}
