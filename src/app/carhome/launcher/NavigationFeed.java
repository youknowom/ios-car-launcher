package app.carhome.launcher;

import android.app.PendingIntent;
import java.util.LinkedHashSet;
import java.util.Set;

/** In-process, main-thread snapshot. No notification text is persisted. */
final class NavigationFeed {
    private static NavigationParser.State state;
    private static PendingIntent open;
    private static final Set<Runnable> listeners = new LinkedHashSet<>();
    static NavigationParser.State state() { return state; }
    static void add(Runnable r) { listeners.add(r); }
    static void remove(Runnable r) { listeners.remove(r); }
    static void set(NavigationParser.State s, PendingIntent intent) {
        boolean changed = !java.util.Objects.equals(state, s);
        state = s; open = intent;
        if (changed) for (Runnable r : new LinkedHashSet<>(listeners)) r.run();
    }
    static boolean open() {
        if (open == null) return false;
        try { open.send(); return true; } catch (PendingIntent.CanceledException | RuntimeException e) { return false; }
    }
    private NavigationFeed() {}
}
