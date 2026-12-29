package app.carhome.launcher;

import android.app.PendingIntent;
import java.util.LinkedHashSet;
import java.util.Set;

/** In-process snapshot of the active incoming/ongoing call notification. Never persisted. */
final class CallFeed {
    static final class Call {
        final String caller, status;
        final PendingIntent answer, decline, open;
        Call(String caller, String status, PendingIntent answer, PendingIntent decline, PendingIntent open) {
            this.caller = caller == null || caller.isEmpty() ? "Incoming call" : caller;
            this.status = status == null ? "" : status;
            this.answer = answer;
            this.decline = decline;
            this.open = open;
        }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Call)) return false;
            Call c = (Call) o;
            return caller.equals(c.caller) && status.equals(c.status)
                    && (answer != null) == (c.answer != null)
                    && (decline != null) == (c.decline != null);
        }
        @Override public int hashCode() { return java.util.Objects.hash(caller, status, answer != null, decline != null); }
    }

    private static Call current;
    private static final Set<Runnable> listeners = new LinkedHashSet<>();

    static Call current() { return current; }
    static void add(Runnable r) { listeners.add(r); }
    static void remove(Runnable r) { listeners.remove(r); }

    static void set(Call call) {
        if (java.util.Objects.equals(current, call)) return;
        current = call;
        for (Runnable r : new LinkedHashSet<>(listeners)) r.run();
    }

    static boolean fire(PendingIntent pi) {
        if (pi == null) return false;
        try { pi.send(); return true; }
        catch (PendingIntent.CanceledException | RuntimeException e) { return false; }
    }

    private CallFeed() {}
}
