package app.carhome.launcher;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Downloads an app and hands it to Android, which asks the driver before it installs.
 * The launcher and Music Hub use the hosted, checksum-verified update index. Open Headunit uses its pinned release.
 */
final class Install {
    private static final String UPDATE_INDEX = "https://raw.githubusercontent.com/youknowom/car-launcher/main/public/updates/latest.json";
    private static final String DOWNLOADS = "https://raw.githubusercontent.com/youknowom/car-launcher/main/public";
    static final String MUSIC_HUB = "app.caros.music";

    /** The app that percent is about, and the session Android has of it, else -1. */
    private static String app = "";
    private static volatile int session = -1;
    /** 0 to 100 from the tap until Android answers, else -1. Shown once a second. */
    static volatile int percent = -1;
    /** Car Home was looked up and this is the newest. */
    static boolean newest;
    private static final ConcurrentHashMap<String, String> states = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> targetVersions = new ConcurrentHashMap<>();
    /** Android's question whether to install, until the driver has seen it, and the app it is about. */
    static Intent question;
    static String asksFor;
    /** When that question was opened, else 0. A slow display takes a while to show it, and a second tap would start over. */
    static long asked;
    /** What the driver should know, until it has been shown. */
    static String message;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private Install() {}

    static int percent(String pkg) { return pkg.equals(app) ? percent : -1; }

    static String updateValue(Context c, String pkg) {
        int n = percent(pkg);
        if (n >= 0) {
            String target = targetVersions.get(pkg);
            return target == null ? "Checking" : "v" + target + " · " + n + "%";
        }
        if (running(c, pkg)) return "Installing";
        String state = states.get(pkg);
        if (state != null) return state;
        return installedCode(c, pkg) > 0 ? "Check" : "Install";
    }

    static String installedVersion(Context c, String pkg) {
        try { return "Installed v" + c.getPackageManager().getPackageInfo(pkg, 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return "Not installed on this display"; }
    }

    /** How far Android says an install is: it has the whole file at .8, and the driver has said yes at .9. The same from Android 8 to 16. */
    private static final float WHOLE = .79f, AGREED = .85f;

    /** The driver has said yes and Android is at work. */
    static boolean running(Context c, String pkg) {
        for (PackageInstaller.SessionInfo s : c.getPackageManager().getPackageInstaller().getMySessions()) if (pkg.equals(s.getAppPackageName()) && s.getProgress() > AGREED) return true;
        return false;
    }

    static void start(Context any, String pkg) {
        if (percent >= 0) {
            if (!pkg.equals(app)) { message = "Wait until the other download has finished"; Auto.changed(); }
            return;
        }
        if (asked != 0 && SystemClock.elapsedRealtime() - asked < 5000) return;
        Context c = any.getApplicationContext();
        boolean self = pkg.equals(c.getPackageName());
        states.put(pkg, "Checking");
        targetVersions.remove(pkg);
        app = pkg;
        percent = 0;
        session = -1;
        newest = false;
        Auto.changed();
        new Thread(() -> {
            boolean asked = false, same = false;
            String wrong = null;
            try {
                if (!running(c, pkg)) {
                    if (pkg.equals(Auto.APP)) {
                        if (!askAgain(c, pkg, true)) fetch(c, pkg, Auto.FILE, Auto.SIZE, Auto.SHA256);
                        asked = true;
                    } else {
                        UpdateSpec latest = latest(pkg);
                        targetVersions.put(pkg, latest.versionName);
                        same = latest.versionCode <= installedCode(c, pkg);
                        if (!same) {
                            askAgain(c, pkg, false);
                            fetch(c, pkg, latest.url, latest.size, latest.sha256);
                            asked = true;
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                asked = false;
                wrong = self ? "Couldn't get the update. Check the internet, the date and the free space" : "Couldn't download it. Check the internet, the date and the free space";
            }
            boolean wait = asked, done = same;
            String said = wrong;
            main.post(() -> {
                if (!wait) percent = -1;
                if (said != null) message = said;
                String target = targetVersions.get(pkg);
                states.put(pkg, said != null ? "Unavailable" : done ? "Up to date · v" + target : wait ? "Confirm install" : "Ready");
                if (self) newest = done;
                Auto.changed();
            });
        }).start();
    }

    private static final class UpdateSpec {
        final long versionCode;
        final String versionName, url, sha256;
        final int size;
        UpdateSpec(long code, String name, String url, int size, String sha) {
            versionCode = code; versionName = name; this.url = url; this.size = size; sha256 = sha;
        }
    }

    private static UpdateSpec latest(String pkg) throws IOException {
        HttpURLConnection h = open(UPDATE_INDEX);
        try (InputStream in = h.getInputStream()) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (bytes.size() + n > 32768) throw new IOException("Update list is too large");
                bytes.write(buffer, 0, n);
            }
            JSONObject app = new JSONObject(bytes.toString(StandardCharsets.UTF_8.name()))
                    .getJSONObject("apps").getJSONObject(pkg);
            long code = app.getLong("versionCode");
            String name = app.getString("versionName");
            String file = app.getString("file");
            int size = app.getInt("sizeBytes");
            String sha = app.getString("sha256").toLowerCase(java.util.Locale.ROOT);
            if (code < 1 || size < 1 || !file.matches("/downloads/[A-Za-z0-9._-]+\\.apk") || !sha.matches("[0-9a-f]{64}"))
                throw new IOException("Invalid update details");
            return new UpdateSpec(code, name, DOWNLOADS + file, size, sha);
        } catch (JSONException e) {
            throw new IOException("Invalid update list", e);
        } finally {
            h.disconnect();
        }
    }

    private static long installedCode(Context c, String pkg) {
        try {
            android.content.pm.PackageInfo info = c.getPackageManager().getPackageInfo(pkg, 0);
            return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (PackageManager.NameNotFoundException e) { return 0; }
    }

    static String version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return ""; }
    }

    /** Where a page leads in the end. GitHub sends "latest" on to the newest release, whose name is in its address. */
    private static String address(String page) throws IOException {
        HttpURLConnection h = open(page);
        try {
            h.setRequestMethod("HEAD");
            int code = h.getResponseCode();
            if (code != 200) throw new IOException("GitHub answered " + code);
            return h.getURL().getPath();
        } finally {
            h.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "CarHome"); // Else Android sends the display's model.
        h.setRequestProperty("Accept-Encoding", "identity"); // Else the size may be missing.
        return h;
    }

    /** True if Android has the whole file already, because its question was closed: it asks again, and nothing is downloaded twice. Anything else left over is thrown away. */
    private static boolean askAgain(Context c, String pkg, boolean keep) {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) {
            if (!pkg.equals(old.getAppPackageName())) continue;
            try {
                if (keep && old.getProgress() > WHOLE) {
                    try (PackageInstaller.Session s = installer.openSession(old.getSessionId())) { commit(c, s, old.getSessionId(), pkg); }
                    return true;
                }
                installer.abandonSession(old.getSessionId()); // It still takes up space.
            } catch (IOException | RuntimeException e) { /* Already gone. */ }
        }
        return false;
    }

    /** Android's answers come to the receiver below, which reads the app from the action. */
    private static void commit(Context c, PackageInstaller.Session s, int id, String pkg) {
        session = id;
        if (pkg.equals(c.getPackageName())) Store.prefs(c).edit().putBoolean("updating", true).commit(); // Android stops this app without warning.
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0); // Android writes its answer into it.
        s.commit(PendingIntent.getBroadcast(c, 0, new Intent(c, Answer.class).setAction(pkg), flags).getIntentSender());
    }

    /** With a sum, only that exact file goes to Android. A size of 0 means the one GitHub gives. */
    private static void fetch(Context c, String pkg, String url, int size, String sha256) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        HttpURLConnection h = open(url);
        int id = -1;
        try (InputStream in = h.getInputStream()) {
            int all = size > 0 ? size : h.getContentLength();
            if (all <= 0) throw new IOException("No size");
            PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(pkg);
            p.setSize(all);
            id = installer.createSession(p);
            try (PackageInstaller.Session s = installer.openSession(id)) {
                try (OutputStream out = s.openWrite("app", 0, all)) {
                    Logic.copyExactly(in, out, all, sha256, n -> percent = n);
                    s.fsync(out);
                }
                commit(c, s, id, pkg);
                id = -1;
            }
        } finally {
            h.disconnect();
            if (id >= 0) installer.abandonSession(id);
        }
    }

    /** Android's answers while installing, and its notice after an update of Car Home. Not exported, so no other app can send one. */
    public static final class Answer extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) { updated(c); return; }
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String pkg = i.getAction();
            boolean now = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) == session; // Else it is about the other app, or a leftover that was thrown away.
            if (now) { percent = -1; asked = 0; }
            boolean self = c.getPackageName().equals(i.getAction());
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                question = i.getParcelableExtra(Intent.EXTRA_INTENT);
                asksFor = i.getAction();
                states.put(pkg, "Confirm on display");
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                states.put(pkg, "Installed");
                if (!self && MUSIC_HUB.equals(pkg)) message = "Music Hub installed";
            } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                states.put(pkg, "Install failed");
                message = status == PackageInstaller.STATUS_FAILURE_STORAGE ? "Not enough free space. Remove an app or some files and try again" : "Android couldn't install it. Check install permission and whether this APK matches the app's signing key.";
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                states.put(pkg, "Cancelled");
            }
            Auto.changed();
        }

        /** Runs in the new version. Up to Android 9 another home screen may have come up while this one was being replaced. */
        private static void updated(Context c) {
            message = "Sarthi is now version " + version(c);
            states.put(c.getPackageName(), "Up to date · v" + version(c));
            boolean asked = Store.prefs(c).getBoolean("updating", false);
            Store.prefs(c).edit().remove("updating").apply();
            if (asked && Build.VERSION.SDK_INT < 29) {
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ResolveInfo r = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
                // Android opens a named screen as an ordinary app. As the home screen it must stay unnamed, or there would be two of it.
                if (r == null || !r.activityInfo.packageName.equals(c.getPackageName())) home.setClass(c, HomeActivity.class);
                c.startActivity(home);
            }
            Auto.changed();
        }
    }
}
