package app.carhome.launcher;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;

/** Makes Car Home the display's home screen. Android always asks the driver itself, and how it asks depends on its version. */
final class Home {
    /** Android's own question (10 and newer), its list of home screens with "Always" (8 and 9), or a page in its settings. */
    static final int QUESTION = 0, LIST = 1, PAGE = 2;

    private static Intent home() { return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME); }

    private static ResolveInfo now(Context c) { return c.getPackageManager().resolveActivity(home(), PackageManager.MATCH_DEFAULT_ONLY); }

    static boolean on(Context c) {
        ResolveInfo r = now(c);
        return r != null && r.activityInfo.packageName.equals(c.getPackageName());
    }

    static int way(Context c) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager m = c.getSystemService(RoleManager.class);
            return m != null && m.isRoleAvailable(RoleManager.ROLE_HOME) ? QUESTION : PAGE;
        }
        // With no choice made yet, Android answers with its own list, which is not a home screen itself.
        ResolveInfo r = now(c);
        if (r == null) return PAGE;
        for (ResolveInfo i : c.getPackageManager().queryIntentActivities(home(), PackageManager.MATCH_DEFAULT_ONLY)) if (i.activityInfo.packageName.equals(r.activityInfo.packageName)) return PAGE;
        return LIST;
    }

    /** The answer to QUESTION comes back under this code. False when the display has no such page. */
    static boolean ask(Activity a, int code) {
        int way = way(a);
        try {
            if (Build.VERSION.SDK_INT >= 29 && way == QUESTION) { a.startActivityForResult(a.getSystemService(RoleManager.class).createRequestRoleIntent(RoleManager.ROLE_HOME), code); return true; }
            if (way == LIST) { a.startActivity(home().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        } catch (RuntimeException e) { /* Left out by the display's maker: use the page. */ }
        return page(a);
    }

    static boolean page(Activity a) {
        for (String s : new String[] {Settings.ACTION_HOME_SETTINGS, Settings.ACTION_SETTINGS}) {
            try { a.startActivity(new Intent(s).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; } catch (RuntimeException e) { /* Try the next. */ }
        }
        return false;
    }
}
