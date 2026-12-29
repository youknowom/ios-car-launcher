package app.carhome.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The home screen. All positions are in the units of {@link Logic.Grid}, which fits them to any display. */
public class HomeActivity extends Activity implements SarthiService.Host {
    private static final int LOCATION = 1, PICTURE = 2, SOUND = 3, HOME = 4;
    private static final String NO_PAGE = "Press the home button and choose Sarthi";
    private static final int[] LIMITS_KMH = {0, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130};
    private static final int[] LIMITS_MPH = {0, 25, 30, 35, 40, 45, 50, 55, 60, 65, 70, 75, 80};
    private static final int[] IDLE_OPTS = {1, 2, 5, 10, 0};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private Palette p;
    private AuroraBg auroraBg;
    private Typeface figures, bold, medium;
    /** Fills the window; root is drawn again inside it whenever the size changes. */
    private FrameLayout frame;
    private FrameLayout root;
    private Logic.Grid grid = new Logic.Grid(1280, 660);
    private float layoutScale = 1f;
    private CarClock gauge;
    private Pager pager;
    private final View[] pages = new View[2];
    private View pageIndicator, sheetBackdrop;
    private final View[] pageDots = new View[2];
    private TextView dockTime, dockDate;
    private TextView range, rangeText, song, songState, songEyebrow, aqi, aqiWord, wxTitle, wxText, muteText, muteText2;
    private final TextView[] stat = new TextView[3], statText = new TextView[3];
    private ImageView prev, play, next, musicArt, musicBgArt, muteIcon, muteIcon2, appsIcon;
    private FrameLayout musicArtWrap;
    private String lastSplitKey = "";
    private WeatherGlyph wxIcon;
    private final WeatherGlyph[] hourIcon = new WeatherGlyph[5];
    private final TextView[] hourTime = new TextView[5], hourTemp = new TextView[5];
    private final View[] hourDividers = new View[5];
    private TextView wxEmptyHint;
    private TextView wxLocation, wxDetails, wxHighLow, elapsed, remaining, parkingTime, parkingAction, parkingNote;
    private View musicFill, musicKnob, appsGlow, musicGlow, musicHeader, parkingStart;
    private GradientDrawable musicBg, wxBg, aqiBarFill;
    private View aqiBar, muteTile2;
    private String lastArtKey = "";
    private int lastArtColor;
    private TextView appsText, autoText, autoValue, launcherUpdateValue, musicUpdateValue, installPermissionValue;
    private TextView mapTitle, mapSub, mapTurn, mapTurnDistance;
    private View mapPrompt, mapAuto, mapWork, mapHome, mapProgTrack, mapProgFill;
    private TurnArrowView mapTurnArrow;
    private FrameLayout mapHit, callBanner;
    private MapArt mapArt;
    private final Runnable navigationChanged = this::showNavigation;
    private final Runnable callChanged = this::showCallBanner;
    private String lastStreet = "";
    private long lastStreetAt;
    private double lastStreetLat = Double.NaN, lastStreetLon = Double.NaN;
    private boolean streetFetching;
    private String autoName;
    private View weatherTile, muteTile;
    private FrameLayout sheet;
    private String sheetName;
    private String settingPicker;
    private int settingsScroll;
    /** The question whether Car Home may be the home screen. In front of everything else, and null when it is not asked. */
    private FrameLayout offer, clockOverlay, clockPlayer, demoBar;
    private TextView demoLabel;
    private TextView clockTime, clockDate, clockSong, clockArtist;
    private ImageView clockArt, clockPlayBtn;
    private android.widget.ProgressBar clockProg;
    private long lastTouch;

    private Media media;
    private Fuel fuel;
    private Weather weather;
    private boolean fuelLog;
    private boolean visible, fetching, reading, muted, showHidden, entered;
    private long nextWeather, fuelRead, asked;
    private static final int SARTHI_MIC = 20, SARTHI_CONTACTS = 21;
    private String pendingSarthi = "";
    private SarthiPill sarthiPill;

    // ---- Life ----
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        bold = font("inter_semibold.ttf", "sans-serif-medium");
        medium = font("inter_medium.ttf", "sans-serif-medium");
        figures = font("inter_semibold.ttf", "sans-serif-medium");
        Logic.units = Store.prefs(this).getInt("units", Logic.METRIC);
        Logic.h24 = android.text.format.DateFormat.is24HourFormat(this);
        media = new Media(this, this::mediaChanged);
        NavigationFeed.add(navigationChanged);
        CallFeed.add(callChanged);
        SarthiService.attach(this);
        fuel = Fuel.saved(this);
        fuelLog = Fuel.installed(this);
        weather = Weather.saved(this);
        DriveService.log(this);
        Auto.listen(this);
        frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        // Newer Android draws apps behind its own bars; keep clear of them.
        frame.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> main.post(this::fit));
        setContentView(frame);
        if (Store.prefs(this).getBoolean("muted", false)) volume(true); // The power went while muted.
        Store.prefs(this).edit().putBoolean("muted", false).apply();
        if (!SarthiService.enabled(this)) Welcome.maybe(getApplicationContext());
    }

    /** Lays the screen out again if the room for it changed: first start, turned, or split screen. */
    private void fit() {
        int w = frame.getWidth() - frame.getPaddingLeft() - frame.getPaddingRight(), h = frame.getHeight() - frame.getPaddingTop() - frame.getPaddingBottom();
        if (w <= 0 || h <= 0 || root != null && root.getTag().equals(w + "x" + h)) return;
        String open = sheetName;
        layoutScale = Math.min(w / 1280f, h / 629f);
        grid = new Logic.Grid(1280, 660);
        // Keep sheets to the right of the persistent dock, with the same gutter as the widgets.
        grid.at[Logic.SHEET] = new int[] {130, 14, 782, 601};
        build();
        root.setTag(w + "x" + h);
        if (!Store.prefs(this).getBoolean("set up", false)) openSettings();
        else if ("All apps".equals(open)) openApps();
        else if ("Settings".equals(open)) openSettings();
        else if (Auto.NAME.equals(open)) openAuto();
        // Asked once, and never on the move. After that it is a line in Settings.
        if (offer == null && !Store.prefs(this).getBoolean("home asked", false) && DriveService.trip.mode != Logic.Trip.DRIVE && !Home.on(this)) offerHome();
    }

    private Typeface font(String file, String otherwise) {
        try { return Typeface.createFromAsset(getAssets(), file); } catch (RuntimeException e) { return Typeface.create(otherwise, otherwise.endsWith("condensed") ? Typeface.BOLD : Typeface.NORMAL); }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (SarthiService.enabled(this) && SarthiService.permitted(this)) SarthiService.request(this, "refresh");
        Install.asked = 0; // The driver is back from it.
        Logic.h24 = android.text.format.DateFormat.is24HourFormat(this);
        DriveService.start(this);
        DriveService.onChange = this::showCar;
        media.start();
        if (gauge != null) gauge.setPaused(clockOverlay != null || pager != null && pager.page() != 0);
        boolean had = fuelLog;
        fuelLog = Fuel.installed(this);
        boolean other = had != fuelLog || autoText != null && !autoName.equals(Auto.name(this)); // An app came or went.
        if (root != null && (other || "Settings".equals(sheetName))) {
            boolean settings = "Settings".equals(sheetName);
            if (other) { build(); fitTag(); }
            if (settings) openSettings();
        }
        if (offer != null && Home.on(this)) closeOffer();
        Auto.onChange = this::showAuto;
        if (Auto.NAME.equals(sheetName)) openAuto();
        showAuto();
        Auto.check(this);
        if (fuelLog && SystemClock.elapsedRealtime() > fuelRead) readFuel();
        if (!fuelLog) DriveService.log(this).forgetBefore(Store.now() - 40 * 86400000L);
        main.removeCallbacks(everySecond);
        main.post(everySecond);
    }

    @Override protected void onPause() {
        visible = false;
        DriveService.onChange = Auto.onChange = null;
        main.removeCallbacks(everySecond);
        media.stop();
        if (gauge != null) gauge.setPaused(true);
        super.onPause();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); closeSheet(); }

    @Override protected void onDestroy() {
        NavigationFeed.remove(navigationChanged);
        CallFeed.remove(callChanged);
        SarthiService.detach(this);
        if (muted) muted(false);
        getSystemService(AudioManager.class).abandonAudioFocus(focus);
        Auto.stop(this);
        background.shutdown();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code, names, results);
        if (code == SARTHI_MIC) {
            String action = pendingSarthi; pendingSarthi = "";
            if (SarthiService.permitted(this)) {
                Store.prefs(this).edit().putBoolean("sarthi_enabled", true).apply();
                SarthiService.request(this, action);
            } else {
                say("Microphone permission denied. Allow it in app settings to use Sarthi.");
                Store.prefs(this).edit().putBoolean("sarthi_enabled", false).apply();
            }
            if ("Sarthi".equals(sheetName)) openSarthiSettings();
            return;
        }
        if (code == SARTHI_CONTACTS) { if ("Sarthi".equals(sheetName)) openSarthiSettings(); return; }
        DriveService.start(this);
        // An answer this quick means Android showed nothing, because it was refused for good. Only the system's own page can allow it now.
        if (SystemClock.elapsedRealtime() - asked < 500 && !locationAllowed() && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)));
        }
        nextWeather = 0;
        if ("Settings".equals(sheetName)) openSettings();
    }

    private boolean located() { return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; }
    private boolean locationAllowed() {
        return located() || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onBackPressed() {
        if (clockOverlay != null) closeClock(true);
        else if (offer != null) closeOffer();
        else if (settingPicker != null && settingPicker.equals(sheetName)) returnToSettings();
        else if ("Sarthi".equals(sheetName)) openSettings();
        else closeSheet();
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        lastTouch = SystemClock.elapsedRealtime();
        if (gauge != null) gauge.setPaused(clockOverlay != null || (pager != null && pager.page() != 0));
        return super.dispatchTouchEvent(e);
    }

    private final Runnable everySecond = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            main.postDelayed(this, 1000 - SystemClock.elapsedRealtime() % 1000);
            if (root == null) return;
            showCar();
            updateProgress();
            if (Install.percent >= 0 || Auto.NAME.equals(sheetName) || "Settings".equals(sheetName) || "Updates".equals(sheetName)) showAuto();
            if ("Updates".equals(sheetName)) showUpdateValues();
            long t = SystemClock.elapsedRealtime();
            if (t > nextWeather && !fetching) fetchWeather();
            if (locationAllowed() && !streetFetching && NavigationFeed.state() == null) maybeFetchStreet();
            // Auto-wake / auto-show idle clock screen.
            boolean drivingNow = DriveService.trip.mode == Logic.Trip.DRIVE;
            int audioMode = getSystemService(AudioManager.class).getMode();
            boolean callNow = audioMode == AudioManager.MODE_RINGTONE || audioMode == AudioManager.MODE_IN_CALL;
            if (clockOverlay != null) {
                if (drivingNow || callNow) closeClock(false);
                else updateClock();
            } else if (sheet == null && offer == null && !drivingNow && !callNow && !musicPlayingNow()) {
                int idleMin = Store.prefs(HomeActivity.this).getInt("idle_min", 2);
                if (lastTouch == 0) lastTouch = t;
                if (idleMin > 0 && t - lastTouch >= idleMin * 60_000L) openClock();
            }
        }
    };

    private boolean musicPlayingNow() {
        MediaController m = media != null && media.allowed ? media.current() : null;
        return !muted && (m != null ? Media.playing(m) : getSystemService(AudioManager.class).isMusicActive());
    }

    // ---- Background work ----
    private void readFuel() {
        if (reading) return;
        reading = true;
        background.execute(() -> {
            Fuel f = Fuel.read(getApplicationContext());
            main.post(() -> {
                reading = false;
                fuelRead = SystemClock.elapsedRealtime() + (f == null ? 0 : 30 * 60000);
                if (f == null) return;
                fuel = f;
                if (f.has("as_of")) DriveService.log(this).forgetBefore(f.time("as_of"));
                showCar();
            });
        });
    }

    private void fetchWeather() {
        if (!locationAllowed()) { nextWeather = SystemClock.elapsedRealtime() + 10000; showWeather(); return; }
        double[] at = place();
        if (at == null) { nextWeather = SystemClock.elapsedRealtime() + 10000; showWeather(); return; }
        fetching = true;
        background.execute(() -> {
            Weather w = Weather.fetch(getApplicationContext(), at[0], at[1]);
            main.post(() -> {
                fetching = false;
                // Offline right after startup is normal: the connection takes a moment.
                nextWeather = SystemClock.elapsedRealtime() + (w == null ? 20000 : 15 * 60000);
                if (w != null) weather = w;
                showWeather();
            });
        });
    }

    /** Last known position, else the one saved before, else null. */
    private double[] place() {
        if (!locationAllowed()) return null;
        Location best = null;
        try {
            LocationManager m = getSystemService(LocationManager.class);
            for (String provider : m.getProviders(true)) {
                Location l = m.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) best = l;
            }
        } catch (SecurityException e) { /* Not allowed yet. */ }
        if (best != null) Store.prefs(this).edit().putFloat("lat", (float) best.getLatitude()).putFloat("lon", (float) best.getLongitude()).apply();
        if (!Store.prefs(this).contains("lat")) return null;
        return new double[] {Store.prefs(this).getFloat("lat", 0), Store.prefs(this).getFloat("lon", 0)};
    }

    /** Keep the dark dashboard until the user explicitly chooses an appearance. */
    private boolean dashboardLight() {
        return Store.prefs(this).getBoolean("dashboard_theme_selected", false)
                && Store.prefs(this).getBoolean("light", false);
    }

    // ---- Building blocks ----
    private int px(float units) { return Math.round(units * layoutScale); }

    private <V extends View> V put(ViewGroup in, V v, int x, int y, int w, int h) {
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(Math.max(1, px(x + w) - px(x)), Math.max(1, px(y + h) - px(y)));
        l.leftMargin = px(x);
        l.topMargin = px(y);
        in.addView(v, l);
        return v;
    }

    private FrameLayout panel(int which) { int[] a = grid.at[which]; return panel(root, a[0], a[1], a[2], a[3]); }

    private FrameLayout panel(ViewGroup in, int x, int y, int w, int h) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(p.panel);
        g.setCornerRadius(px(26));
        g.setStroke(Math.max(1, Math.round(layoutScale)), p.stroke);
        f.setBackground(g);
        f.setClipToOutline(true);
        return put(in, f, x, y, w, h);
    }

    private TextView text(ViewGroup in, String s, int x, int y, int w, int h, int size, Typeface face, int colour, int gravity) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(face);
        if (face == figures) t.setFontFeatureSettings("tnum");
        t.setLetterSpacing(size >= 44 ? -0.035f : size >= 24 ? -0.015f : 0f);
        t.setTextColor(colour);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(gravity | Gravity.CENTER_VERTICAL);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return put(in, t, x, y, w, h);
    }

    private ImageView icon(ViewGroup in, int res, int x, int y, int size, int colour) {
        ImageView i = new ImageView(this);
        i.setScaleType(ImageView.ScaleType.FIT_CENTER);
        i.setImageResource(res);
        return put(in, i, x, y, size, size);
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // The listener returns false so the standard click handler remains in control.
    private FrameLayout button(ViewGroup in, String label, int x, int y, int w, int h, Runnable tap) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(p.light ? 0x16000000 : 0x22FFFFFF), null, new ColorDrawable(Color.WHITE)));
        b.setContentDescription(label);
        b.setOnClickListener(v -> tap.run());
        b.setOnTouchListener((v, e) -> {
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return false;
            int action = e.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(120)
                    .setInterpolator(new PathInterpolator(.25f, .1f, .25f, 1f)).start();
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.35f)).start();
            }
            return false;
        });
        return put(in, b, x, y, w, h);
    }

    private void line(ViewGroup in, int x, int y, int w, int h) {
        View v = new View(this);
        v.setBackgroundColor(p.line);
        put(in, v, x, y, w, h);
    }

    private static void set(TextView t, String s) { if (!TextUtils.equals(t.getText(), s)) t.setText(s); }

    private static void tint(ImageView i, int colour) { /* Squircle icons keep their own iOS-style colours. */ }

    // ---- The screen ----
    /** Draws everything again in new colours or units, keeping an open sheet open. */
    private void rebuild() {
        String open = sheetName;
        Object size = root.getTag();
        boolean themeFade = root != null && dashboardLight() != p.light;
        build();
        root.setTag(size);
        if (themeFade && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            root.setAlpha(0.25f);
            root.animate().alpha(1f).setDuration(240)
                .setInterpolator(new PathInterpolator(.25f, .1f, .25f, 1f)).withLayer();
        }
        if ("Settings".equals(open)) openSettings(); else if ("All apps".equals(open)) openApps(); else if (Auto.NAME.equals(open)) openAuto();
    }

    private void build() {
        p = new Palette(dashboardLight());
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(p.light ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                : flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        sheet = null;
        sheetName = null;
        sheetBackdrop = null;
        settingPicker = null;
        root = new FrameLayout(this);
        root.setTag("");
        root.setBackgroundColor(p.bg);
        frame.setBackgroundColor(p.bg);

        // Ambient CarPlay aurora wallpaper synced to the car widget's scene cycle.
        auroraBg = new AuroraBg(this, p.light);
        root.addView(auroraBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Slim left dock (no bottom dock): clock, Map, Music, Bluetooth, Clock (idle), All apps / Close.
        View dockShadow = put(root, new View(this), 12, 17, 106, 600);
        dockShadow.setBackground(rounded(0x33000000, 28));
        FrameLayout dock = glassPanel(root, 14, 14, 102, 602, 26, p.glass);
        finishPanel(dock, new int[] {0xEE34415F, 0xEA202B47, 0xF019223A}, 26);
        dockTime = text(dock, "--:--", 4, 18, 96, 36, 26, figures, Color.WHITE, Gravity.CENTER);
        dockDate = text(dock, "", 4, 54, 96, 20, 12, medium, 0xFFD6DDF0, Gravity.CENTER);

        dockSlot(dock, 86, "Map", R.drawable.ic_apple_maps, this::openMaps);
        dockAppSlot(dock, 168, Apps.MUSIC, "Music", R.drawable.ic_apple_music);
        dockAppSlot(dock, 250, Apps.BLUETOOTH, "Bluetooth", R.drawable.ic_bluetooth);
        dockSlot(dock, 332, "Clock", R.drawable.ic_clock, this::openClock);
        dockSlot(dock, 414, "Sarthi", R.drawable.ic_sarthi_mic, () -> useSarthi("listen"));
        FrameLayout allBtn = button(dock, "All apps", 9, 508, 84, 84, () -> { if (sheet != null) closeSheet(); else openApps(); });
        appsGlow = dockGlow(allBtn);
        appsIcon = icon(allBtn, R.drawable.ic_apps, 14, 8, 56, p.accent);
        appsText = text(allBtn, "All apps", 0, 66, 84, 18, 14, medium, 0xFFD6DDF0, Gravity.CENTER);

        // Swipeable 2-page widget area.
        int pw = 1116, ph = 555;
        pager = put(root, new Pager(this, this::updateDots), 132, 14, pw, ph);
        FrameLayout page1 = new FrameLayout(this);
        FrameLayout page2 = new FrameLayout(this);
        pages[0] = page1;
        pages[1] = page2;
        pager.addView(page1);
        pager.addView(page2);

        // ================= PAGE 1 =================
        // 1. Navigation (largest widget) with static drawn roads, route & Work/Home chips.
        int nw = 630, nh = 295;
        FrameLayout nav = glassPanel(page1, 0, 0, nw, nh, 28, p.glass);
        mapArt = put(nav, new MapArt(this, p.light), 0, 0, nw, nh);
        String maps = Apps.maps(this), mapsName = maps == null ? "your maps app" : Apps.name(this, maps);
        mapHit = button(nav, "Open " + mapsName, 0, 0, nw, nh, this::openMapWidget);
        mapTitle = text(mapHit, "Map", 30, 26, nw - 134, 70, 58, figures, p.ink, Gravity.START);
        mapSub = text(mapHit, "Open " + mapsName, 32, 98, nw - 144, 30, 21, medium, p.soft, Gravity.START);
        mapTurnArrow = put(mapHit, new TurnArrowView(this), 30, 152, 56, 56);
        mapTurnArrow.setVisibility(View.GONE);
        mapTurn = text(mapHit, "", 98, 149, nw - 128, 72, 28, bold, p.ink, Gravity.START);
        mapTurn.setSingleLine(false); mapTurn.setMaxLines(2); mapTurn.setEllipsize(TextUtils.TruncateAt.END);
        mapTurnDistance = text(mapHit, "", 98, 224, nw - 128, 36, 21, medium, p.soft, Gravity.START);
        mapProgTrack = put(nav, new View(this), 26, nh - 18, nw - 52, 6);
        mapProgTrack.setBackground(rounded(0x33FFFFFF, 3));
        mapProgTrack.setVisibility(View.GONE);
        mapProgFill = put(nav, new View(this), 26, nh - 18, 1, 6);
        mapProgFill.setBackground(rounded(0xFF389BFF, 3));
        mapProgFill.setVisibility(View.GONE);
        FrameLayout prompt = button(nav, "Enable notification access for live ETA", 28, 96, 460, 42, this::allowSongs);
        text(prompt, "Enable notification access for live ETA", 4, 0, 452, 42, 20, bold, p.accent, Gravity.START);
        mapPrompt = prompt;
        icon(mapHit, R.drawable.ic_widget_navigation, nw - 96, 26, 68, p.accent);
        autoText = null;
        if (Auto.on(this)) {
            FrameLayout autoChip = glassPanel(nav, 28, nh - 80, 250, 54, 27, p.chip);
            mapAuto = autoChip;
            FrameLayout ab = button(autoChip, autoName = Auto.name(this), 0, 0, 250, 54, this::tapAuto);
            ab.setOnLongClickListener(v -> { openAuto(); return true; });
            icon(ab, R.drawable.ic_auto, 11, 9, 36, p.accent);
            autoText = text(ab, autoName, 56, 7, 182, 40, 17, bold, p.ink, Gravity.START);
        } else mapAuto = null;
        mapWork = null;
        mapHome = null;

        // 2. Music widget — crisp rounded thumbnail left, soft atmospheric cover echo right.
        int mw = 471, mh = 295;
        FrameLayout music = put(page1, new FrameLayout(this), 645, 0, mw, mh);
        musicBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF2B1C42, 0xFF5A1F52, 0xFF251A3B, 0xFF141225});
        musicBg.setCornerRadius(px(26));
        musicBg.setStroke(Math.max(1, Math.round(layoutScale)), 0x38FFFFFF);
        music.setBackground(musicBg);
        music.setClipToOutline(true);

        // Soft atmospheric album-art glow echo behind right half (computed once per track).
        musicBgArt = new ImageView(this);
        musicBgArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicBgArt.setVisibility(View.GONE);
        put(music, musicBgArt, 0, 0, mw, mh);

        FrameLayout now = button(music, "Open the music app", 0, 0, mw, 148,
                () -> { if (media.allowed) openPlayer(); else allowSongs(); });
        musicHeader = now;
        musicArtWrap = put(now, new FrameLayout(this), 26, 24, 110, 110);
        musicArtWrap.setClipChildren(false);
        musicArtWrap.setElevation(px(10));
        musicArt = new ImageView(this);
        musicArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        setArtwork(musicArt, null, 18);
        put(musicArtWrap, musicArt, 0, 0, 110, 110);

        songEyebrow = text(now, "NOW PLAYING", 156, 30, mw - 180, 22, 13, bold, 0xCCFFFFFF, Gravity.START);
        songEyebrow.setLetterSpacing(0.11f);
        song = text(now, "", 156, 58, mw - 180, 38, 25, bold, Color.WHITE, Gravity.START);
        song.setSingleLine(true);
        song.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        song.setMarqueeRepeatLimit(-1);
        song.setHorizontallyScrolling(true);
        song.setSelected(true);
        songState = text(now, "", 156, 98, mw - 180, 28, 18, medium, 0xB8E2E6F2, Gravity.START);

        FrameLayout trackWrap = put(music, new FrameLayout(this), 26, 147, mw - 52, 22);
        trackWrap.setClipChildren(false);
        FrameLayout track = put(trackWrap, new FrameLayout(this), 0, 8, mw - 52, 6);
        track.setBackground(rounded(0x30FFFFFF, 3));
        musicFill = put(track, new View(this), 0, 0, 1, 6);
        musicFill.setBackground(rounded(0xFFFF86C2, 3));
        musicKnob = put(trackWrap, new View(this), -9, 1, 20, 20);
        GradientDrawable knobGlow = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] { 0xFFFFFFFF, 0xFFFFB8DC });
        knobGlow.setShape(GradientDrawable.OVAL);
        knobGlow.setStroke(px(4), 0x55FF86C2);
        musicKnob.setBackground(knobGlow);
        musicKnob.setVisibility(View.GONE);
        elapsed = text(music, "0:00", 26, 170, 110, 22, 14, medium, 0xCCFFFFFF, Gravity.START);
        remaining = text(music, "--:--", mw - 136, 170, 110, 22, 14, medium, 0xCCFFFFFF, Gravity.END);

        GradientDrawable sideBtnBg = rounded(0x28FFFFFF, 20);
        sideBtnBg.setStroke(Math.max(1, px(1)), 0x26FFFFFF);
        FrameLayout prevBtn = button(music, "Previous song", 82, 204, 68, 68, () -> key(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        prevBtn.setBackground(sideBtnBg);
        prev = icon(prevBtn, R.drawable.ic_glyph_prev, 18, 18, 32, Color.WHITE);
        FrameLayout playWrap = put(music, new FrameLayout(this), (mw - 86) / 2, 194, 86, 86);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFFFFFFFF);
        playWrap.setBackground(circle);
        playWrap.setElevation(px(6));
        FrameLayout playBtn = button(playWrap, "Play or pause", 0, 0, 86, 86, () -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        play = new ImageView(this);
        play.setImageResource(R.drawable.ic_glyph_play);
        play.setImageTintList(ColorStateList.valueOf(0xFF14161F));
        play.setScaleType(ImageView.ScaleType.FIT_CENTER);
        put(playBtn, play, 25, 23, 36, 40);
        GradientDrawable sideBtnBg2 = rounded(0x28FFFFFF, 20);
        sideBtnBg2.setStroke(Math.max(1, px(1)), 0x26FFFFFF);
        FrameLayout nextBtn = button(music, "Next song", mw - 150, 204, 68, 68, () -> key(KeyEvent.KEYCODE_MEDIA_NEXT));
        nextBtn.setBackground(sideBtnBg2);
        next = icon(nextBtn, R.drawable.ic_glyph_next, 18, 18, 32, Color.WHITE);

        // Car and clock follow the reference bounds.
        int cw = 784, ch = 246;
        FrameLayout car = put(page1, new FrameLayout(this), 0, 309, cw, ch);
        GradientDrawable carMask = new GradientDrawable();
        carMask.setColor(0xFF181B35);
        carMask.setCornerRadius(px(24));
        car.setBackground(carMask);
        car.setClipToOutline(true);
        gauge = put(car, new CarClock(this, p, figures, medium, null), 0, 0, cw, ch);
        gauge.setAurora(auroraBg);
        gauge.setAnimationEnabled(Store.prefs(this).getBoolean("car_anim", true));
        FrameLayout carTap = button(car, "Car settings", 0, 0, 355, ch, this::openCar);
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            carTap.setOnLongClickListener(v -> { toggleDemoBar(); return true; });
        range = text(car, "", 363, 56, 404, 86, 78, figures, Color.WHITE, Gravity.CENTER);
        rangeText = text(car, "", 363, 148, 404, 34, 23, medium, 0xCCDFE4F5, Gravity.CENTER);
        range.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        rangeText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (int i = 0; i < 3; i++) { stat[i] = null; statText[i] = null; }
        button(car, "Open clock", 363, 0, 404, ch, () -> { if (fuelLog) openFuel("dashboard"); else openClock(); });

        int mutw = 315, muth = 246;
        muteTile = glassPanel(page1, 801, 309, mutw, muth, 24, p.glass);
        FrameLayout m = button((ViewGroup) muteTile, "Mute", 0, 0, mutw, muth, this::mute);
        muteIcon = icon(m, R.drawable.ic_sound, (mutw - 70) / 2, 51, 70, p.ink);
        muteText = text(m, "Mute", 16, 139, mutw - 32, 48, 34, bold, p.ink, Gravity.CENTER);

        // ================= PAGE 2 =================
        int wxw = 432, topH = 346;
        FrameLayout air = put(page2, new FrameLayout(this), 0, 0, wxw, topH);
        wxBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF103C8A, 0xFF1465B8, 0xFF45A9D7});
        wxBg.setCornerRadius(px(26));
        wxBg.setStroke(Math.max(1, px(1)), 0x55FFFFFF);
        air.setBackground(wxBg);
        air.setClipToOutline(true);
        text(air, "Weather", 24, 16, 230, 45, 34, bold, Color.WHITE, Gravity.START);
        wxLocation = text(air, "", 24, 60, 260, 25, 17, medium, 0xDFFFFFFF, Gravity.START);
        wxTitle = text(air, "", 24, 99, 220, 70, 60, figures, Color.WHITE, Gravity.START);
        wxText = text(air, "", 26, 174, 245, 28, 18, medium, Color.WHITE, Gravity.START);
        wxDetails = text(air, "", 26, 203, 245, 25, 15, medium, 0xDFFFFFFF, Gravity.START);
        wxHighLow = text(air, "", 26, 227, 245, 24, 15, medium, 0xDFFFFFFF, Gravity.START);
        wxEmptyHint = text(air, "", 26, 269, 380, 45, 20, bold, Color.WHITE, Gravity.START);
        wxIcon = put(air, new WeatherGlyph(this), 282, 105, 116, 104);
        FrameLayout badge = put(air, new FrameLayout(this), 322, 15, 94, 86);
        badge.setBackground(rounded(0x33FFFFFF, 18));
        text(badge, "AQI", 4, 3, 86, 20, 14, bold, Color.WHITE, Gravity.CENTER);
        aqi = text(badge, "--", 4, 23, 86, 30, 25, figures, Color.WHITE, Gravity.CENTER);
        aqiWord = text(badge, "", 3, 52, 88, 18, 12, medium, Color.WHITE, Gravity.CENTER);
        FrameLayout barBg = put(badge, new FrameLayout(this), 12, 72, 70, 6);
        barBg.setBackground(rounded(0x55FFFFFF, 3));
        aqiBar = put(barBg, new View(this), 0, 0, 1, 6);
        aqiBarFill = rounded(0xFF34C759, 3);
        aqiBar.setBackground(aqiBarFill);
        for (int i = 0; i < 5; i++) {
            int x = 12 + i * 82;
            if (i > 0) {
                View divider = put(air, new View(this), x, 263, 1, 66);
                divider.setBackgroundColor(0x44FFFFFF);
                hourDividers[i] = divider;
            }
            hourTime[i] = text(air, "", x + 1, 257, 80, 22, 14, medium, Color.WHITE, Gravity.CENTER);
            hourIcon[i] = put(air, new WeatherGlyph(this), x + 24, 279, 34, 30);
            hourTemp[i] = text(air, "", x + 1, 310, 80, 23, 16, bold, Color.WHITE, Gravity.CENTER);
        }
        weatherTile = button(air, "Weather", 0, 0, wxw, topH, this::openWeather);

        FrameLayout parking = glassPanel(page2, 446, 0, 328, topH, 26, p.glass);
        finishDarkPanel(parking);
        icon(parking, R.drawable.ic_dash_park, 20, 20, 52, p.accent);
        text(parking, "Parking", 82, 18, 226, 35, 28, bold, p.ink, Gravity.START);
        text(parking, "Timer", 82, 53, 220, 25, 17, medium, p.soft, Gravity.START);
        parkingTime = text(parking, "00:00:00", 12, 99, 304, 66, 48, figures, p.ink, Gravity.CENTER);
        parkingNote = text(parking, "Elapsed time", 12, 167, 304, 29, 18, medium, p.soft, Gravity.CENTER);
        FrameLayout start = button(parking, "Start parking timer", 18, 264, 139, 62, this::toggleParking);
        parkingStart = start;
        parkingTime.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        start.setBackground(rounded(0xFF0786F9, 31));
        parkingAction = text(start, "Start", 4, 0, 131, 62, 20, bold, Color.WHITE, Gravity.CENTER);
        FrameLayout reset = button(parking, "Reset parking timer", 169, 264, 141, 62, this::resetParking);
        GradientDrawable outline = rounded(0x11FFFFFF, 31);
        outline.setStroke(Math.max(1, px(1)), 0x55FFFFFF);
        reset.setBackground(outline);
        text(reset, "Reset", 4, 0, 133, 62, 20, bold, p.ink, Gravity.CENTER);

        FrameLayout fuelCard = glassPanel(page2, 788, 0, 328, topH, 26, p.glass);
        finishDarkPanel(fuelCard);
        icon(fuelCard, R.drawable.ic_dash_fuel, 20, 20, 52, p.accent);
        text(fuelCard, "Fuel", 82, 18, 222, 35, 28, bold, p.ink, Gravity.START);
        text(fuelCard, "Nearest station", 82, 53, 220, 25, 17, medium, p.soft, Gravity.START);
        text(fuelCard, "No station selected", 20, 111, 288, 35, 23, bold, p.ink, Gravity.START);
        text(fuelCard, "Find stations in Maps", 20, 149, 288, 28, 17, medium, p.soft, Gravity.START);
        View fuelLine = put(fuelCard, new View(this), 20, 200, 288, 1);
        fuelLine.setBackgroundColor(0x33FFFFFF);
        if (fuelLog) {
            FrameLayout log = button(fuelCard, "Open Fuel log", 18, 211, 290, 40, () -> openFuel("dashboard"));
            text(log, "Fuel log", 2, 0, 286, 40, 17, medium, p.soft, Gravity.START);
        }
        FrameLayout navigate = button(fuelCard, "Navigate to fuel stations", 18, 264, 292, 62, () -> nearby("fuel station"));
        navigate.setBackground(rounded(0xFF0786F9, 31));
        text(navigate, "Navigate", 4, 0, 284, 62, 21, bold, Color.WHITE, Gravity.CENTER);

        int sw = 268;
        String[] names = {"Radio", p.light ? "Dark" : "Light", "Settings", "Mute"};
        int[] icons = {R.drawable.ic_dash_radio, p.light ? R.drawable.ic_dash_dark : R.drawable.ic_dash_light,
                R.drawable.ic_dash_settings, R.drawable.ic_dash_mute};
        for (int i = 0; i < 4; i++) {
            FrameLayout card = glassPanel(page2, i * (sw + 14), 360, sw, 195, 26, p.glass);
            finishDarkPanel(card);
            final int action = i;
            Runnable tap = () -> {
                if (action == 0) openRadioShortcut();
                else if (action == 1) {
                    Store.prefs(this).edit().putBoolean("dashboard_theme_selected", true)
                            .putBoolean("light", !p.light).apply();
                    rebuild();
                    pager.goTo(1, false);
                } else if (action == 2) { Install.newest = false; openSettings(); }
                else mute();
            };
            FrameLayout b = button(card, names[i], 0, 0, sw, 195, tap);
            ImageView image = icon(b, icons[i], (sw - 80) / 2, 26, 80, p.accent);
            TextView label = text(b, names[i], 8, 119, sw - 16, 42, 24, bold, p.ink, Gravity.CENTER);
            if (i == 0) b.setOnLongClickListener(v -> { chooseButton(Apps.THIRD, "Radio"); return true; });
            if (i == 3) { muteTile2 = card; muteIcon2 = image; muteText2 = label; }
        }

        // Centered tappable page indicator dots (â— â—‹).
        FrameLayout dotWrap = button(root, "Switch page", 132 + (pw - 140) / 2, 573, 140, 48,
                () -> pager.goTo(pager.page() == 0 ? 1 : 0, true));
        pageIndicator = dotWrap;
        pageDots[0] = new View(this);
        pageDots[1] = new View(this);
        put(dotWrap, pageDots[0], 34, 19, 32, 10);
        put(dotWrap, pageDots[1], 74, 19, 12, 10);
        updateDots(pager.page());
        sarthiPill = put(root, new SarthiPill(this, layoutScale), 305, 520, 670, 108);
        sarthiPill.setContentDescription("Dismiss Sarthi");
        sarthiPill.setOnClickListener(v -> SarthiService.request(this, "cancel"));

        frame.removeAllViews();
        frame.addView(root, new FrameLayout.LayoutParams(px(1280), px(629), Gravity.CENTER));
        if (!entered && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            entered = true;
            for (int i = 0; i < page1.getChildCount(); i++) {
                View child = page1.getChildAt(i);
                child.setAlpha(0f);
                child.setTranslationY(px(16));
                child.animate().alpha(1f).translationY(0f).setStartDelay(i * 40L).setDuration(280)
                    .setInterpolator(new PathInterpolator(.22f, .61f, .36f, 1f)).withLayer();
            }
        } else {
            entered = true;
        }
        if (offer != null) offerHome();
        gauge.driving(DriveService.trip.mode == Logic.Trip.DRIVE, false);
        showCar();
        showWeather();
        showMedia();
        showNavigation();
        showMute();
        showAuto();
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(radius));
        return d;
    }

    private void finishPanel(FrameLayout panel, int[] colors, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        d.setCornerRadius(px(radius));
        d.setStroke(Math.max(1, px(1)), 0x44FFFFFF);
        panel.setBackground(d);
        panel.setClipToOutline(true);
    }

    private void finishDarkPanel(FrameLayout panel) {
        finishPanel(panel, p.light
                ? new int[] {0xFFF8FAFF, 0xFFE6ECF8}
                : new int[] {0xFF26324F, 0xFF1D2843, 0xFF19233C}, 26);
    }

    private View dockGlow(ViewGroup in) {
        View glow = put(in, new View(this), 5, 0, 74, 70);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x665AAEFF, 0x005AAEFF});
        d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        d.setGradientRadius(px(37));
        glow.setBackground(d);
        glow.setAlpha(0.35f);
        return glow;
    }

    private FrameLayout glassPanel(ViewGroup in, int x, int y, int w, int h, int radius, int color) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        g.setStroke(Math.max(1, Math.round(layoutScale)), p.stroke);
        f.setBackground(g);
        f.setClipToOutline(true);
        return put(in, f, x, y, w, h);
    }

    private void dockSlot(ViewGroup in, int y, String name, int iconRes, Runnable tap) {
        FrameLayout b = button(in, name, 10, y, 84, 84, tap);
        dockGlow(b);
        icon(b, iconRes, 14, 8, 56, p.accent);
        text(b, name, 0, 66, 84, 18, 14, medium, 0xFFD6DDF0, Gravity.CENTER);
    }

    private void dockAppSlot(ViewGroup in, int y, int slot, String name, int iconRes) {
        String chosen = Store.prefs(this).getString("button " + slot, null), label = name;
        Drawable own = null;
        if (chosen != null && chosen.equals(Apps.button(this, slot))) {
            try {
                android.content.pm.ActivityInfo a = getPackageManager().getActivityInfo(ComponentName.unflattenFromString(chosen), 0);
                label = slot == Apps.MUSIC ? "Music" : a.loadLabel(getPackageManager()).toString();
                own = slot == Apps.MUSIC ? null : a.loadIcon(getPackageManager());
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        FrameLayout b = button(in, label, 10, y, 84, 84, () -> openButton(slot, name));
        View glow = dockGlow(b);
        if (slot == Apps.MUSIC) musicGlow = glow;
        ImageView i = icon(b, iconRes, 14, 8, 56, p.accent);
        if (own != null) { i.setImageTintList(null); i.setImageBitmap(squircleIcon(own, px(56))); }
        text(b, label, 0, 66, 84, 18, 14, medium, 0xFFD6DDF0, Gravity.CENTER);
        b.setOnLongClickListener(v -> { chooseButton(slot, name); return true; });
    }

    private void pageShortcut(ViewGroup in, int n, int sw, String name, int iconRes, Runnable tap) {
        FrameLayout b = button(in, name, n * sw, 0, sw, 190, tap);
        icon(b, iconRes, (sw - 68) / 2, 40, 68, p.accent);
        text(b, name, 8, 120, sw - 16, 36, 22, bold, p.ink, Gravity.CENTER);
    }

    private void pageAppShortcut(ViewGroup in, int n, int sw, int slot, String name, int iconRes) {
        String chosen = Store.prefs(this).getString("button " + slot, null), label = name;
        Drawable own = null;
        if (chosen != null && chosen.equals(Apps.button(this, slot))) {
            try {
                android.content.pm.ActivityInfo a = getPackageManager().getActivityInfo(ComponentName.unflattenFromString(chosen), 0);
                label = slot == Apps.MUSIC ? "Music" : a.loadLabel(getPackageManager()).toString();
                own = slot == Apps.MUSIC ? null : a.loadIcon(getPackageManager());
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        FrameLayout b = button(in, label, n * sw, 0, sw, 190, () -> openButton(slot, name));
        ImageView i = icon(b, iconRes, (sw - 68) / 2, 40, 68, p.accent);
        if (own != null) { i.setImageTintList(null); i.setImageBitmap(squircleIcon(own, px(68))); }
        text(b, label, 8, 120, sw - 16, 36, 22, bold, p.ink, Gravity.CENTER);
        b.setOnLongClickListener(v -> { chooseButton(slot, name); return true; });
    }

    /** Clips any third-party app icon into the exact same continuous-curvature squircle as our own icons. */
    private static Bitmap squircleIcon(Drawable d, int size) {
        int s = Math.max(24, size);
        Bitmap bm = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(bm);
        android.graphics.Path path = new android.graphics.Path();
        float cx = s / 2f, cy = s / 2f, r = s * (22f / 48f), n = 4.5f;
        int steps = 56;
        for (int i = 0; i < steps; i++) {
            double t = 2.0 * Math.PI * i / steps;
            double ct = Math.cos(t), st = Math.sin(t);
            float x = cx + (float) (r * Math.copySign(Math.pow(Math.abs(ct), 2.0 / n), ct));
            float y = cy + (float) (r * Math.copySign(Math.pow(Math.abs(st), 2.0 / n), st));
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        c.save();
        c.clipPath(path);
        d.setBounds(0, 0, s, s);
        d.draw(c);
        c.restore();
        return bm;
    }

    private View placeChip(ViewGroup in, String name, int x, int y, int w, int h, boolean primary) {
        FrameLayout chip = glassPanel(in, x, y, w, h, 24, primary ? p.accent : p.glassAlt);
        FrameLayout b = button(chip, name, 0, 0, w, h, () -> {
            String to = Store.prefs(this).getString("place " + name, null);
            if (to == null) choosePlace(name);
            else map(Apps.directions(this, to), to);
        });
        b.setOnLongClickListener(v -> { choosePlace(name); return true; });
        boolean saved = Store.prefs(this).contains("place " + name);
        String label = saved ? name : "Set " + name;
        text(b, label, 12, 0, w - 24, h, 26, bold, primary ? Color.WHITE : p.ink, Gravity.CENTER);
        return chip;
    }

    private void updateDots(int current) {
        if (pageIndicator != null) pageIndicator.setContentDescription("Page " + (current + 1) + " of 2. Switch page");
        for (int i = 0; i < 2; i++) {
            if (pages[i] != null) pages[i].setImportantForAccessibility(i == current
                    ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            boolean on = i == current;
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(px(5));
            d.setColor(on ? (p.light ? 0xFF007AFF : 0xFFFFFFFF) : (p.light ? 0x44000000 : 0x55FFFFFF));
            pageDots[i].setBackground(d);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pageDots[i].getLayoutParams();
            lp.width = px(on ? 32 : 12);
            lp.leftMargin = px(i == 0 ? 34 : current == 0 ? 74 : 54);
            pageDots[i].setLayoutParams(lp);
        }
        if (gauge != null) gauge.setPaused(current != 0 || clockOverlay != null || !visible);
    }

    /** Half of the space Map has when it is alone. Returns the lower line. */
    private TextView half(ViewGroup in, int n, String name, String sub, int icon, Runnable tap) {
        int w = grid.at[Logic.MAP][2] / 2, h = grid.at[Logic.MAP][3] - 96, y = (h - 126) / 2;
        FrameLayout b = button(in, name, n * w, 0, w, h, tap);
        icon(b, icon, (w - 58) / 2, y, 58, p.accent);
        text(b, name, 4, y + 64, w - 8, 34, 28, bold, p.ink, Gravity.CENTER);
        return text(b, sub, 4, y + 99, w - 8, 27, 21, medium, p.soft, Gravity.CENTER);
    }

    private ImageView shortcut(ViewGroup in, int n, String name, int icon, Runnable tap) {
        int[] a = grid.at[Logic.APPS];
        int w = a[2] / 3, h = a[3] / 2, x = n % 3 * w, y = n / 3 * h, t = (h - 78) / 2;
        FrameLayout b = button(in, name, x, y, w, h, tap);
        ImageView i = icon(b, icon, (w - 50) / 2, t - 2, 50, p.accent);
        TextView label = text(b, name, 2, t + 51, w - 4, 26, 20, bold, p.ink, Gravity.CENTER);
        if (n == 5) { appsIcon = i; appsText = label; }
        return i;
    }

    /** One of the four buttons the driver can point at any app: hold it to change. */
    private void appButton(ViewGroup in, int n, int slot, String name, int icon) {
        String chosen = Store.prefs(this).getString("button " + slot, null), label = name;
        Drawable own = null;
        if (chosen != null && chosen.equals(Apps.button(this, slot))) {
            try {
                android.content.pm.ActivityInfo a = getPackageManager().getActivityInfo(ComponentName.unflattenFromString(chosen), 0);
                label = slot == Apps.MUSIC ? "Music" : a.loadLabel(getPackageManager()).toString();
                own = slot == Apps.MUSIC ? null : a.loadIcon(getPackageManager());
            } catch (PackageManager.NameNotFoundException e) { /* Removed since: the usual app takes over. */ }
        }
        ImageView i = shortcut(in, n, label, icon, () -> openButton(slot, name));
        if (own != null) { i.setImageTintList(null); i.setImageDrawable(own); }
        ((View) i.getParent()).setOnLongClickListener(v -> { chooseButton(slot, name); return true; });
    }

    private void openRadioShortcut() {
        String id = Apps.button(this, Apps.THIRD);
        if (id == null || Apps.pkg(id).equals(Apps.FUEL)) chooseButton(Apps.THIRD, "Radio");
        else openButton(Apps.THIRD, "Radio");
    }

    private void openButton(int slot, String name) {
        String id = Apps.button(this, slot);
        if (id != null && Apps.pkg(id).equals(Apps.FUEL)) { openFuel(null); return; }
        if (id != null && go(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName.unflattenFromString(id)))) return;
        if (slot == Apps.BLUETOOTH && go(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))) return;
        chooseButton(slot, name);
    }

    private void chooseButton(int slot, String name) {
        openPicker("App for " + name, a -> {
            Store.prefs(this).edit().putString("button " + slot, a.id).apply();
            rebuild();
            say("Hold the button to change it");
        });
    }

    // ---- What it shows ----
    private static String figure(double v, int decimals) { return String.format(Locale.ROOT, "%." + decimals + "f", v); }

    private double speedLimitKmh() {
        android.content.SharedPreferences prefs = Store.prefs(this);
        if (prefs.contains("limit_kmh")) return prefs.getFloat("limit_kmh", 0);
        int old = prefs.getInt("limit", 0);
        return Logic.units == Logic.METRIC ? old : old * 1.609344;
    }

    private void showCar() {
        if (root == null || range == null) return;
        Logic.Trip t = DriveService.trip;
        boolean drive = t.mode == Logic.Trip.DRIVE;
        boolean clockOk = Store.clockSet(this);
        java.time.ZonedDateTime nowDt = java.time.Instant.ofEpochMilli(Store.now()).atZone(java.time.ZoneId.systemDefault());
        if (gauge != null) {
            gauge.speed("", "", false, DriveService.kmh);
            if (clockOk) gauge.updateTimeScene(nowDt);
        }
        String time = clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern(Logic.h24 ? "HH:mm" : "h:mm", Locale.ROOT)) : "--:--";
        boolean speedVisible = drive && DriveService.kmh >= 0;
        double limitKmh = speedLimitKmh();
        boolean over = speedVisible && Logic.speedOver(DriveService.kmh, limitKmh);
        set(range, drive ? (speedVisible ? Math.round(Logic.dist(DriveService.kmh)) : "--") + " " + Logic.speedUnit() : time);
        range.setTextColor(over ? 0xFFFF625C : Color.WHITE);
        set(rangeText, over ? "Speed warning" : drive && !speedVisible ? "GPS unavailable" : speedVisible ? time : clockOk
                ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)) : "Waiting for the time");
        rangeText.setTextColor(over ? 0xFFFFA39F : 0xCCDFE4F5);
        if (dockTime != null) {
            set(dockTime, time);
            set(dockDate, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)) : "");
        }
        long midnight = nowDt.toLocalDate().atStartOfDay(nowDt.getZone()).toInstant().toEpochMilli();
        Logic.DriveLog log = DriveService.log(this);
        stats(Math.round(Logic.dist(log.since(midnight))) + " " + Logic.distUnit(), "today",
              Math.round(Logic.dist(log.since(midnight - 6 * 86400000L))) + " " + Logic.distUnit(), "last 7 days",
              Math.round(Logic.dist(log.total)) + " " + Logic.distUnit(), "since installed");

        long timer = Store.prefs(this).getLong("parked", 0);
        long parkedElapsed = Store.prefs(this).getLong("parked_elapsed", 0);
        if (drive && (timer != 0 || parkedElapsed != 0)) {
            Store.prefs(this).edit().remove("parked").remove("parked_elapsed").apply();
            timer = parkedElapsed = 0;
        }
        if (parkingTime != null) {
            long seconds = (parkedElapsed + (timer == 0 ? 0 : Math.max(0, Store.now() - timer))) / 1000;
            set(parkingTime, String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60));
            set(parkingAction, timer != 0 ? "Pause" : parkedElapsed > 0 ? "Resume" : "Start");
            set(parkingNote, drive ? "Unavailable while driving" : timer != 0 ? "Parking in progress" : parkedElapsed > 0 ? "Paused" : "Elapsed time");
            parkingStart.setContentDescription(timer != 0 ? "Pause parking timer" : parkedElapsed > 0 ? "Resume parking timer" : "Start parking timer");
            parkingStart.setEnabled(!drive);
            parkingStart.setAlpha(drive ? .5f : 1f);
        }
    }

    private void toggleParking() {
        if (DriveService.trip.mode == Logic.Trip.DRIVE) { say("Parking timer is unavailable while driving"); return; }
        long started = Store.prefs(this).getLong("parked", 0);
        if (started != 0) {
            long elapsed = Store.prefs(this).getLong("parked_elapsed", 0) + Math.max(0, Store.now() - started);
            Store.prefs(this).edit().remove("parked").putLong("parked_elapsed", elapsed).apply();
        } else Store.prefs(this).edit().putLong("parked", Store.now()).apply();
        showCar();
    }

    private void resetParking() {
        Store.prefs(this).edit().remove("parked").remove("parked_elapsed").apply();
        showCar();
    }

    private void stats(String... s) {
        for (int i = 0; i < 3; i++) {
            if (stat[i] == null || statText[i] == null) continue;
            if (!TextUtils.equals(stat[i].getText(), s[i * 2])) {
                stat[i].setText(s[i * 2]);
                stat[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, px(s[i * 2].length() > 8 ? 26 : 32)); // Large amounts of money.
            }
            set(statText[i], s[i * 2 + 1]);
        }
    }

    private int drawable(String icon) { return getResources().getIdentifier("ic_" + icon, "drawable", getPackageName()); }

    private void showWeather() {
        if (root == null || wxTitle == null) return;
        Weather w = locationAllowed() ? weather : null;
        long age = w == null ? Long.MAX_VALUE : Math.max(0, Store.now() - w.at);
        if (w == null || age > 2 * 3600000L || !Store.clockSet(this)) w = null;
        boolean known = w != null && w.aqi > 0;
        int band = known ? Logic.band(w.aqi, w.india ? Logic.AQI_TOP : Logic.US_TOP) : 0;
        String word = known ? (w.india ? Logic.AQI_WORD : Logic.US_WORD)[band] : "Unknown";
        word = word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
        set(aqi, known ? String.valueOf(w.aqi) : "--");
        set(aqiWord, word);
        aqiBarFill.setColor(known ? Logic.AQI_COLOUR[band] : 0x55FFFFFF);
        int fillW = known ? Math.max(8, Math.min(70, Math.round(70f * (band + 1) / 6f))) : 1;
        if (aqiBar.getLayoutParams().width != px(fillW)) {
            aqiBar.getLayoutParams().width = px(fillW);
            aqiBar.requestLayout();
        }
        set(wxLocation, w != null ? "Current location" : !locationAllowed() ? "Location permission off"
                : fetching ? "Loading location..." : !Store.prefs(this).contains("lat") ? "Location unavailable" : "Weather unavailable");
        set(wxTitle, w == null ? "--\u00b0" : Logic.deg(w.temp));
        set(wxText, w == null ? "No weather data" : age > 30 * 60000L ? (age / 60000) + " min ago" : w.sky.text);
        set(wxDetails, w != null && Double.isFinite(w.feels) ? "Feels like " + Logic.deg(w.feels) : "");
        set(wxHighLow, w != null && Double.isFinite(w.high) && Double.isFinite(w.low)
                ? "H: " + Logic.deg(w.high) + "   L: " + Logic.deg(w.low) : "");
        wxIcon.setCondition(w == null ? "offline" : w.sky.icon);
        wxEmptyHint.setVisibility(w == null ? View.VISIBLE : View.GONE);
        if (w == null) set(wxEmptyHint, !locationAllowed() ? "Tap to allow location" : "Tap to retry");
        for (int i = 0; i < 5; i++) {
            boolean available = w != null && (i == 0 || i - 1 < w.hours.length);
            int visibility = available ? View.VISIBLE : View.INVISIBLE;
            hourTime[i].setVisibility(visibility);
            hourTemp[i].setVisibility(visibility);
            hourIcon[i].setVisibility(visibility);
            if (hourDividers[i] != null) hourDividers[i].setVisibility(visibility);
            set(hourTime[i], !available ? "-" : i == 0 ? "Now" : w.hours[i - 1][0]);
            set(hourTemp[i], !available ? "-" : i == 0 ? Logic.deg(w.temp) : w.hours[i - 1][2]);
            hourIcon[i].setCondition(!available ? "offline" : i == 0 ? w.sky.icon : w.hours[i - 1][1]);
        }
        weatherTile.setContentDescription("Weather. " + wxLocation.getText() + ", " + wxTitle.getText() + ". AQI " + word);
    }

    private void showMedia() {
        if (root == null) return;
        MediaController m = media.allowed ? media.current() : null;
        boolean on = m != null ? Media.playing(m) : getSystemService(AudioManager.class).isMusicActive();
        String key = "";
        if (!media.allowed) {
            set(songEyebrow, "NOW PLAYING");
            set(song, "Song details off");
            song.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(24));
            set(songState, "Tap to allow access");
            setArtwork(musicArt, null, 18);
            applyMusicSplitArt(null, "");
        } else if (m == null) {
            set(songEyebrow, "NOW PLAYING");
            set(song, "Nothing playing");
            song.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(25));
            set(songState, media.lastApp().isEmpty() ? "Music" : Apps.name(this, media.lastApp()));
            setArtwork(musicArt, null, 18);
            applyMusicSplitArt(null, "");
        } else {
            String title = Media.title(m), artist = Media.artist(m), app = Apps.name(this, m.getPackageName());
            String shownTitle = title == null ? app : title;
            key = m.getPackageName() + ":" + (title == null ? "" : title);
            set(songEyebrow, muted ? "MUTED" : on ? "NOW PLAYING" : "PAUSED");
            set(song, shownTitle);
            song.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(shownTitle.length() > 30 ? 20 : shownTitle.length() > 22 ? 22 : 25));
            song.setSelected(true);
            set(songState, artist == null || artist.isEmpty() ? app : artist);
            Bitmap art = Media.art(m);
            Bitmap cleanArt = art != null && !art.isRecycled() ? trimLetterbox(art) : null;
            setArtwork(musicArt, cleanArt, 18);
            if (!key.equals(lastArtKey)) {
                lastArtKey = key;
                lastArtColor = cleanArt != null ? sampleColor(cleanArt, 0xFF3E2252) : 0xFF3E2252;
            }
            applyMusicSplitArt(cleanArt, cleanArt != null ? key : "");
        }
        if (key.isEmpty()) {
            musicBg.setColors(new int[] {0xFF2B1C42, 0xFF5A1F52, 0xFF251A3B, 0xFF141225});
        } else {
            int dark = blend(lastArtColor, 0xFF0E0C16, .80f);
            musicBg.setColors(new int[] { dark, blend(lastArtColor, 0xFF1C1426, .68f), 0xFF110E1A, 0xFF0C0B13 });
        }
        updateProgress();
        musicHeader.setContentDescription(media.allowed ? "Music. " + song.getText() + ". " + songState.getText() + ". Open player"
                : "Song details off. Open notification access settings");
        if (musicGlow != null) musicGlow.setAlpha(on && !muted ? 1f : .35f);
        play.setImageResource(on && !muted ? R.drawable.ic_glyph_pause : R.drawable.ic_glyph_play);
        ((View) play.getParent().getParent()).setContentDescription(on && !muted ? "Pause" : "Play");
        boolean canPrev = m == null ? !media.allowed || on : Media.can(m, PlaybackState.ACTION_SKIP_TO_PREVIOUS);
        boolean canNext = m == null ? !media.allowed || on : Media.can(m, PlaybackState.ACTION_SKIP_TO_NEXT);
        prev.setAlpha(canPrev ? 1f : 0.35f);
        next.setAlpha(canNext ? 1f : 0.35f);
        ((View) prev.getParent()).setEnabled(canPrev);
        ((View) next.getParent()).setEnabled(canNext);
    }

    private void mediaChanged() {
        showMedia();
        showNavigation();
    }

    private void showNavigation() {
        if (mapTitle == null || mapPrompt == null) return;
        NavigationParser.State route = media != null && media.allowed ? NavigationFeed.state() : null;
        boolean live = route != null, access = media != null && media.allowed;
        if (mapArt != null) mapArt.setNavigating(live);
        mapPrompt.setVisibility(access ? View.GONE : View.VISIBLE);
        mapSub.setVisibility(access ? View.VISIBLE : View.GONE);
        if (mapWork != null) mapWork.setVisibility(live ? View.GONE : View.VISIBLE);
        if (mapHome != null) mapHome.setVisibility(live ? View.GONE : View.VISIBLE);
        if (mapAuto != null) mapAuto.setVisibility(live ? View.GONE : View.VISIBLE);
        mapTurn.setVisibility(live && !route.instruction.isEmpty() ? View.VISIBLE : View.GONE);
        if (mapTurnArrow != null) {
            mapTurnArrow.setVisibility(live && !route.instruction.isEmpty() ? View.VISIBLE : View.GONE);
            if (live) mapTurnArrow.setInstruction(route.instruction);
        }
        float prog = live ? NavigationFeed.progress() : -1f;
        if (mapProgTrack != null && mapProgFill != null) {
            boolean showProg = live && prog >= 0f;
            mapProgTrack.setVisibility(showProg ? View.VISIBLE : View.GONE);
            mapProgFill.setVisibility(showProg ? View.VISIBLE : View.GONE);
            if (showProg) {
                int maxW = Math.max(1, mapProgTrack.getLayoutParams().width);
                int fw = Math.max(px(6), Math.round(maxW * prog));
                if (mapProgFill.getLayoutParams().width != fw) {
                    mapProgFill.getLayoutParams().width = fw;
                    mapProgFill.requestLayout();
                }
            }
        }
        String turnDistance = live && !route.turnDistance.isEmpty() && !route.instruction.contains(route.turnDistance)
                ? "In " + route.turnDistance : "";
        mapTurnDistance.setVisibility(!turnDistance.isEmpty() ? View.VISIBLE : View.GONE);
        if (!live) {
            set(mapTitle, "Map");
            String maps = Apps.maps(this);
            set(mapSub, !lastStreet.isEmpty() ? lastStreet
                    : "Open " + (maps == null ? "your maps app" : Apps.name(this, maps)));
            mapHit.setContentDescription("Open maps");
        } else {
            set(mapTitle, route.eta.isEmpty() ? "Navigating" : "ETA " + route.eta);
            String sub = route.destination;
            if (!route.remaining.isEmpty()) sub += (sub.isEmpty() ? "" : "  ·  ") + route.remaining + " remaining";
            set(mapSub, sub.isEmpty() ? "Google Maps" : sub);
            set(mapTurn, route.instruction);
            set(mapTurnDistance, turnDistance);
            mapHit.setContentDescription("Open Google Maps. " + mapTitle.getText() + ". " + mapSub.getText()
                    + (route.instruction.isEmpty() ? "" : ". " + route.instruction));
        }
    }

    private void openMapWidget() {
        if (media != null && media.allowed && NavigationFeed.state() != null) {
            if (NavigationFeed.open()) return;
            Intent maps = getPackageManager().getLaunchIntentForPackage(MediaAccess.MAPS_PACKAGE);
            if (maps != null && go(maps)) return;
        }
        openMaps();
    }

    private static String mediaTime(long ms) {
        long seconds = Math.max(0, ms / 1000);
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void updateProgress() {
        if (musicFill == null || elapsed == null || remaining == null) return;
        MediaController m = media != null && media.allowed ? media.current() : null;
        long duration = m == null || m.getMetadata() == null ? 0 :
                m.getMetadata().getLong(android.media.MediaMetadata.METADATA_KEY_DURATION);
        PlaybackState state = m == null ? null : m.getPlaybackState();
        long position = state == null ? 0 : Math.max(0, state.getPosition());
        if (state != null && state.getState() == PlaybackState.STATE_PLAYING && state.getLastPositionUpdateTime() > 0)
            position += (long) (Math.max(0, SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime()) * state.getPlaybackSpeed());
        if (duration > 0) position = Math.min(position, duration);
        set(elapsed, mediaTime(position));
        set(remaining, duration > 0 ? "-" + mediaTime(duration - position) : "--:--");
        int width = duration > 0 ? Math.max(1, Math.round(px(419) * (float) position / duration)) : 1;
        if (musicFill.getLayoutParams().width != width) {
            musicFill.getLayoutParams().width = width;
            musicFill.requestLayout();
        }
        if (musicKnob != null) {
            musicKnob.setVisibility(duration > 0 ? View.VISIBLE : View.GONE);
            if (duration > 0) {
                FrameLayout.LayoutParams klp = (FrameLayout.LayoutParams) musicKnob.getLayoutParams();
                int targetLeft = Math.max(-px(10), width - px(10));
                if (klp.leftMargin != targetLeft) {
                    klp.leftMargin = targetLeft;
                    musicKnob.setLayoutParams(klp);
                }
            }
        }
    }

    private void setArtwork(ImageView view, Bitmap art, int radius) {
        if (view == musicArt && view.getParent() instanceof FrameLayout) {
            FrameLayout wrap = (FrameLayout) view.getParent();
            wrap.setBackground(art == null ? null : rounded(0xFF522B65, radius));
            wrap.setClipToOutline(art != null);
            wrap.setElevation(art == null ? 0 : px(4));
        }
        if (art == null) {
            view.setClipToOutline(false);
            view.setBackground(null);
            view.setImageResource(R.drawable.ic_apple_music);
        } else {
            if (view.getBackground() == null) {
                GradientDrawable mask = new GradientDrawable();
                mask.setColor(Color.TRANSPARENT);
                mask.setCornerRadius(px(radius));
                view.setBackground(mask);
            }
            view.setClipToOutline(true);
            view.setImageBitmap(art);
        }
    }

    private static int sampleColor(Bitmap bm, int fallback) {
        try {
            long r = 0, g = 0, b = 0, n = 0;
            int sx = Math.max(1, bm.getWidth() / 10), sy = Math.max(1, bm.getHeight() / 10);
            for (int y = 0; y < bm.getHeight(); y += sy) for (int x = 0; x < bm.getWidth(); x += sx) {
                int c = bm.getPixel(x, y);
                r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++;
            }
            if (n == 0) return fallback;
            float[] hsv = new float[3];
            Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (b / n), hsv);
            hsv[1] = Math.min(0.75f, Math.max(0.32f, hsv[1]));
            hsv[2] = Math.min(0.62f, Math.max(0.30f, hsv[2]));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) { return fallback; }
    }

    private static int blend(int a, int b, float t) {
        float u = 1f - t;
        return Color.rgb(
                Math.round(Color.red(a) * u + Color.red(b) * t),
                Math.round(Color.green(a) * u + Color.green(b) * t),
                Math.round(Color.blue(a) * u + Color.blue(b) * t));
    }

    private void showMute() {
        if (root == null) return;
        int ink = muted ? Color.WHITE : p.ink;
        ((GradientDrawable) muteTile.getBackground()).setColor(muted ? p.alert : p.glass);
        muteText.setTextColor(ink);
        set(muteText, muted ? "Unmute" : "Mute");
        ((View) muteText.getParent()).setContentDescription(muted ? "Unmute" : "Mute");
        muteIcon.setImageResource(muted ? R.drawable.ic_muted : R.drawable.ic_sound);
        if (muteTile2 != null) {
            if (muted) muteTile2.setBackground(rounded(p.alert, 26));
            else finishDarkPanel((FrameLayout) muteTile2);
            muteText2.setTextColor(ink);
            set(muteText2, muted ? "Unmute" : "Mute");
            muteIcon2.setImageResource(muted ? R.drawable.ic_muted : R.drawable.ic_dash_mute);
        }
    }

    // ---- Android Auto, with the separate app Open Headunit or another one the display has ----
    private void showAuto() {
        boolean ours = Auto.app(this).equals(Auto.APP);
        if (visible && Install.message != null) { Toast.makeText(this, Install.message, Toast.LENGTH_LONG).show(); Install.message = null; }
        if (visible && Install.question != null) {
            // Not while Android installs it, because a second yes would break that. An older question must close first, or Android shows that one again.
            if (!Install.running(this, Install.asksFor) && go(Install.question.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))) Install.asked = SystemClock.elapsedRealtime();
            Install.question = null;
        } else if (visible && Auto.waiting && Auto.on(this) && ours) { Auto.waiting = false; go(Auto.screen()); }
        if (autoValue != null && Auto.NAME.equals(sheetName)) set(autoValue, autoValue());
        if ("Updates".equals(sheetName)) showUpdateValues();
        if (autoText != null) set(autoText, ours && Install.percent(Auto.APP) >= 0 ? "Loading " + Install.percent + "%" : Auto.open(this) == null ? Install.running(this, Auto.APP) ? "Installing" : "Tap to set up" : ours && Auto.live ? "Phone connected" : "Tap to open");
    }

    private void tapAuto() {
        Intent i = Auto.open(this);
        if (Auto.live && Auto.app(this).equals(Auto.APP) && go(Auto.screen()) || i != null && go(i)) { if (muted) say("The sound is still muted"); } else openAuto();
    }

    private String autoValue() {
        return Install.percent(Auto.APP) >= 0 ? Install.percent + "%" : !Apps.installed(this, Auto.APP) ? Install.running(this, Auto.APP) ? "Installing" : "Install" : Auto.app(this).equals(Auto.APP) ? "Open" : "Use this";
    }

    private void openAuto() {
        FrameLayout s = openSheet(Auto.NAME);
        boolean ours = Auto.app(this).equals(Auto.APP);
        settingY = 98;
        autoValue = setting(s, "Open Headunit", "Free app by Andr\u00e9 Rinas, 23 MB from GitHub", autoValue(), () -> {
            if (Install.percent(Auto.APP) >= 0) return;
            if (!Apps.installed(this, Auto.APP)) { useForAuto(Auto.APP); Install.start(this, Auto.APP); }
            else if (ours) tapAuto();
            else useForAuto(Auto.APP);
        });
        setting(s, "Use another app", "If this display has one, such as ZLink or AutoKit", ours ? "Choose" : Auto.name(this), () -> openPicker("Choose an app", a -> useForAuto(Apps.pkg(a.id).equals(Auto.APP) ? Auto.APP : a.id)));
        setting(s, "Button next to Map", "Hold it to come back to this page", Auto.on(this) ? "On" : "Off", () -> autoButton(!Auto.on(this)));
        setting(s, "How to connect", "See " + Auto.HELP, "Open", () -> { if (!go(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://" + Auto.HELP)))) say("On your phone, open " + Auto.HELP); });
    }

    private void useForAuto(String app) {
        Store.prefs(this).edit().putString("auto app", app).apply();
        autoButton(true);
    }

    private void autoButton(boolean on) {
        Store.prefs(this).edit().putBoolean("auto", on).apply();
        build();
        fitTag();
        openAuto();
    }

    // ---- Music and sound ----
    private void openPlayer() {
        MediaController m = media.allowed ? media.current() : null;
        openApp(m == null ? media.lastApp() : m.getPackageName());
    }

    private void openApp(String pkg) {
        if (pkg.equals(Auto.APP) && Auto.live && go(Auto.screen())) return;
        if (pkg.isEmpty()) { openButton(Apps.MUSIC, "Music"); return; }
        if (pkg.equals("com.android.bluetooth")) { openButton(Apps.BLUETOOTH, "Bluetooth"); return; }
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null || !go(i)) openButton(Apps.MUSIC, "Music");
    }

    private void allowSongs() {
        if (!go(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) say("This display's settings have no page for notification access");
    }

    private void key(int code) {
        boolean sent = media.press(code);
        if (sent || code != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) return;
        // Nothing was playing. If the last player does not wake up by itself, open it.
        main.postDelayed(() -> {
            if (visible && !Media.playing(media.current()) && !getSystemService(AudioManager.class).isMusicActive()) openApp(media.lastApp());
        }, 2500);
    }

    /**
     * Mute holds audio focus: players pause, then resume when it is released. Many car displays refuse volume changes
     * from added apps, so this works where a volume mute would not. The volume is muted too, where that is allowed.
     */
    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        // Something else was started on purpose, so we are no longer muting. Short prompts give focus back by themselves.
        if (change == AudioManager.AUDIOFOCUS_LOSS) muted(false);
    };

    private void mute() {
        AudioManager am = getSystemService(AudioManager.class);
        if (muted) { am.abandonAudioFocus(focus); muted(false); return; }
        muted(am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
    }

    private void volume(boolean on) {
        try {
            getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC, on ? AudioManager.ADJUST_UNMUTE : AudioManager.ADJUST_MUTE, 0);
        } catch (RuntimeException e) { /* Not allowed here: pausing the player is enough. */ }
    }

    private void muted(boolean on) {
        muted = on;
        volume(!on);
        Store.prefs(this).edit().putBoolean("muted", on).apply();
        showMute();
        showMedia();
    }

    // ---- Opening things ----
    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void openMaps() {
        String m = Apps.maps(this);
        Intent i = m != null ? getPackageManager().getLaunchIntentForPackage(m) : Apps.installed(this, Auto.APP) ? null : new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0"));
        if (i == null || !go(i)) say("Install a maps app first, such as Google Maps");
    }

    private boolean go(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | (Intent.ACTION_MAIN.equals(i.getAction()) ? Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED : 0)));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void openFuel(String page) {
        fuelRead = 0; // Something may have been added, so ask again on the way back.
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(Apps.FUEL, "app.fuellog.MainActivity")).putExtra("dark", !p.light);
        if (page != null) i.putExtra("open", page);
        if (!go(i)) say("Fuel log isn't installed");
    }

    private void nearby(String what) { map(Apps.search(this, what), what); }

    /** If the chosen app can't show places, any other maps app may, but not Open Headunit, which would only open itself. */
    private void map(Intent i, String to) {
        boolean ohu = Apps.installed(this, Auto.APP);
        String other = ohu ? Apps.anyMap(this) : null;
        boolean none = ohu && other == null;
        if (none && Apps.maps(this) == null || (Auto.APP.equals(i.getPackage()) || !go(i)) && (none || !go(Apps.place(to).setPackage(other)))) say("Install a maps app first, such as Google Maps");
    }

    /** Work and Home: directions to a place saved here, or to the one saved in the maps app. Hold to change. */
    private void place(ViewGroup in, String name, int x, int y, int w, int h) {
        FrameLayout b = button(in, name, x, y, w, h, () -> {
            String to = Store.prefs(this).getString("place " + name, null);
            if (to == null) choosePlace(name);
            else map(Apps.directions(this, to), to);
        });
        b.setOnLongClickListener(v -> { choosePlace(name); return true; });
        text(b, name, 0, 0, w, h, 30, bold, p.ink, Gravity.CENTER);
    }

    private void choosePlace(String name) {
        FrameLayout s = openSheet("Where is " + name.toLowerCase(Locale.ROOT) + "?");
        choice(s, 98, "The car is there now", "Save this place", R.drawable.ic_pin, () -> {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                say("Allow location in Settings first"); return;
            }
            Location l = null;
            try { l = getSystemService(LocationManager.class).getLastKnownLocation(LocationManager.GPS_PROVIDER); } catch (RuntimeException e) { /* Handled below. */ }
            if (l == null || SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos() > 60_000_000_000L) say(located() ? "No GPS signal here. Try again outside" : "Allow location in Settings first");
            else savePlace(name, String.format(Locale.ROOT, "%.6f,%.6f", l.getLatitude(), l.getLongitude()));
        });
        choice(s, 240, "Use my maps app", "Searches for the place you saved there as " + name, R.drawable.ic_apple_maps, () -> savePlace(name, name));
    }

    private void choice(FrameLayout in, int y, String title, String sub, int icon, Runnable tap) {
        int w = grid.at[Logic.SHEET][2];
        FrameLayout b = button(in, title, 0, y, w, 140, tap);
        text(b, title, 32, 32, w - 180, 42, 34, bold, p.ink, Gravity.START);
        text(b, sub, 32, 76, w - 180, 30, 24, medium, p.soft, Gravity.START);
        icon(b, icon, w - 100, 38, 64, p.accent);
        line(in, 0, y + 140, w, 2);
    }

    private void savePlace(String name, String to) {
        Store.prefs(this).edit().putString("place " + name, to).apply();
        closeSheet();
        say(name + " saved. Hold the button to change it");
    }

    // ---- Sheets over the larger side of the screen ----
    private FrameLayout openSheet(String name) {
        boolean again = name.equals(sheetName);
        if (sheet != null) { root.removeView(sheet); sheet = null; }
        if (sheetBackdrop == null) {
            // Dismiss on the uncovered dashboard area without activating a widget underneath.
            sheetBackdrop = put(root, new View(this), 130, 14, 1116, 601);
            sheetBackdrop.setOnClickListener(v -> {
                if (settingPicker != null && settingPicker.equals(sheetName)) returnToSettings();
                else closeSheet();
            });
            sheetBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        pager.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (pageIndicator != null) pageIndicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        sheetName = name;
        int w = grid.at[Logic.SHEET][2];
        sheet = panel(Logic.SHEET);
        sheet.setClickable(true);
        text(sheet, name, 32, 12, name.equals("All apps") ? w - 590 : w - 150, 72, 52, figures, p.ink, Gravity.START);
        icon(button(sheet, "Close", w - 100, 0, 100, 96, () -> {
            if (name.equals(settingPicker)) returnToSettings(); else closeSheet();
        }), R.drawable.ic_close, 29, 27, 42, p.accent);
        if (android.os.Build.VERSION.SDK_INT >= 28) sheet.setAccessibilityPaneTitle(name);
        line(sheet, w - 102, 0, 2, 96);
        line(sheet, 0, 96, w, 2);
        if (!again) {
            sheet.setAlpha(0);
            sheet.setTranslationY(px(40));
            sheet.animate().alpha(1).translationY(0).setDuration(300).setInterpolator(new PathInterpolator(.3f, .7f, .25f, 1)).withLayer();
        }
        appsText.setText("Close");
        appsIcon.setImageResource(R.drawable.ic_close);
        if (appsGlow != null) appsGlow.setAlpha(1f);
        return sheet;
    }

    private void closeSheet() {
        if (sheet == null) return;
        FrameLayout s = sheet;
        Store.prefs(this).edit().putBoolean("set up", true).apply(); // Settings is the first page until then, so it has been seen.
        sheet = null;
        sheetName = null;
        settingPicker = null;
        if (sheetBackdrop != null) { root.removeView(sheetBackdrop); sheetBackdrop = null; }
        pager.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (pageIndicator != null) pageIndicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        s.animate().alpha(0).translationY(px(40)).setDuration(200).withLayer().withEndAction(() -> { if (s.getParent() != null) ((ViewGroup) s.getParent()).removeView(s); });
        appsText.setText("All apps");
        appsIcon.setImageResource(R.drawable.ic_apps);
        if (appsGlow != null) appsGlow.setAlpha(.35f);
    }

    private void openWeather() {
        if (!locationAllowed() || weather == null || Store.now() - weather.at > 2 * 3600000L) {
            nextWeather = 0;
            if (!locationAllowed()) {
                asked = SystemClock.elapsedRealtime();
                requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION);
            } else if (place() == null) say("Waiting for a GPS signal");
            else say("Weather needs internet. Trying again");
            return;
        }
        FrameLayout s = openSheet("Next few hours");
        int n = weather.hours.length, all = grid.at[Logic.SHEET][2], h = grid.at[Logic.SHEET][3], top = 98 + (h - 98 - 420) / 2;
        for (int i = 0; i < n; i++) {
            int w = all / n, x = i * w;
            if (i > 0) line(s, x, 98, 2, h - 158);
            text(s, weather.hours[i][0], x, top, w, 34, 26, medium, p.soft, Gravity.CENTER);
            icon(s, drawable(weather.hours[i][1]), x + (w - 72) / 2, top + 80, 72, p.accent);
            text(s, weather.hours[i][2], x, top + 200, w, 60, 54, figures, p.ink, Gravity.CENTER);
            text(s, weather.hours[i][3], x + 4, top + 280, w - 8, 30, 21, medium, p.soft, Gravity.CENTER);
        }
        line(s, 0, h - 60, all, 2);
        text(s, "Weather and air quality from Open-Meteo.com", 32, h - 48, all - 64, 36, 20, medium, p.soft, Gravity.START);
    }

    // ---- The question whether Car Home may be the home screen ----
    private void offerHome() {
        if (offer != null) frame.removeView(offer);
        offer = new FrameLayout(this);
        offer.setBackgroundColor(0xB3000000);
        offer.setClickable(true); // Nothing behind it can be tapped.
        frame.addView(offer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int all = 1280, high = 629;
        int w = 800, h = 376, way = Home.way(this);
        FrameLayout card = panel(offer, (all - w) / 2, (high - h) / 2, w, h);
        text(card, "Make Sarthi your home screen?", 40, 32, w - 80, 60, 40, figures, p.ink, Gravity.START);
        text(card, "It then opens by itself when the display starts.", 40, 104, w - 80, 34, 26, medium, p.soft, Gravity.START);
        text(card, "Your old home screen stays on the display.", 40, 142, w - 80, 34, 26, medium, p.soft, Gravity.START);
        text(card, way == Home.QUESTION ? "Next, tap Sarthi, then Set as default." : way == Home.LIST ? "Next, tap Sarthi, then Always." : "Next, choose Sarthi in the display's settings.", 40, 196, w - 80, 36, 28, bold, p.accent, Gravity.START);
        FrameLayout yes = panel(card, 40, 260, 460, 84), no = panel(card, 516, 260, w - 556, 84);
        ((GradientDrawable) yes.getBackground()).setColor(p.accent);
        ((GradientDrawable) no.getBackground()).setColor(p.line);
        text(button(yes, "Yes, use Sarthi", 0, 0, 460, 84, () -> {
            closeOffer();
            asked = SystemClock.elapsedRealtime();
            if (!Home.ask(this, HOME)) say(NO_PAGE);
        }), "Yes, use Sarthi", 0, 0, 460, 84, 32, bold, p.panel, Gravity.CENTER);
        text(button(no, "Not now", 0, 0, w - 556, 84, () -> { closeOffer(); say("You can change this in Settings"); }), "Not now", 0, 0, w - 556, 84, 32, bold, p.ink, Gravity.CENTER);
    }

    private void closeOffer() {
        Store.prefs(this).edit().putBoolean("home asked", true).apply();
        frame.removeView(offer);
        offer = null;
    }

    // ---- Pure-black idle clock screen (optional slim mini player ONLY while music is playing) ----
    private void openClock() {
        if (clockOverlay != null) return;
        closeSheet();
        if (gauge != null) gauge.setPaused(true);
        clockOverlay = new FrameLayout(this);
        clockOverlay.setBackgroundColor(Color.BLACK);
        clockOverlay.setClickable(true);
        clockOverlay.setOnClickListener(v -> closeClock(true));

        // Centered huge thin white clock + date ONLY (no weather, no AQI, no ring, no glow, no hint).
        android.widget.LinearLayout center = new android.widget.LinearLayout(this);
        center.setOrientation(android.widget.LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        clockTime = new TextView(this);
        clockTime.setTextColor(Color.WHITE);
        clockTime.setTypeface(medium);
        clockTime.setFontFeatureSettings("tnum");
        clockTime.setLetterSpacing(-0.04f);
        clockTime.setIncludeFontPadding(false);
        clockTime.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(176));
        clockTime.setGravity(Gravity.CENTER);
        center.addView(clockTime);

        clockDate = new TextView(this);
        clockDate.setTextColor(0xFFB3B3B3);
        clockDate.setTypeface(medium);
        clockDate.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(28));
        clockDate.setPadding(0, px(10), 0, 0);
        clockDate.setGravity(Gravity.CENTER);
        center.addView(clockDate);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        clp.bottomMargin = px(20);
        clockOverlay.addView(center, clp);

        // Slim bottom mini-player bar (visible ONLY when music is playing). Consumes taps so controls never wake.
        clockPlayer = new FrameLayout(this);
        GradientDrawable cpBg = new GradientDrawable();
        cpBg.setColor(0xFF141416);
        cpBg.setCornerRadius(px(22));
        cpBg.setStroke(Math.max(1, Math.round(layoutScale)), 0x26FFFFFF);
        clockPlayer.setBackground(cpBg);
        clockPlayer.setClipToOutline(true);
        clockPlayer.setClickable(true);

        clockProg = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        clockProg.setMax(1000);
        clockProg.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        clockProg.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        clockPlayer.addView(clockProg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(3), Gravity.TOP));

        clockArt = new ImageView(this);
        clockArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        put(clockPlayer, clockArt, 18, 17, 54, 54);

        clockSong = text(clockPlayer, "", 86, 17, 560, 28, 22, bold, Color.WHITE, Gravity.START);
        clockArtist = text(clockPlayer, "", 86, 46, 560, 24, 16, medium, 0xFFA1A1AA, Gravity.START);

        ImageView cpPrev = new ImageView(this);
        cpPrev.setImageResource(R.drawable.ic_prev);
        cpPrev.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout cpPrevBtn = button(clockPlayer, "Previous song", 700, 10, 68, 68, () -> {
            key(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            main.postDelayed(this::updateClock, 250);
        });
        put(cpPrevBtn, cpPrev, 14, 14, 40, 40);

        clockPlayBtn = new ImageView(this);
        clockPlayBtn.setImageResource(R.drawable.ic_glyph_pause);
        clockPlayBtn.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        clockPlayBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout cpPlayBtn = button(clockPlayer, "Play or pause", 782, 10, 68, 68, () -> {
            key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            main.postDelayed(this::updateClock, 250);
        });
        put(cpPlayBtn, clockPlayBtn, 16, 16, 36, 36);

        ImageView cpNext = new ImageView(this);
        cpNext.setImageResource(R.drawable.ic_next);
        cpNext.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout cpNextBtn = button(clockPlayer, "Next song", 864, 10, 68, 68, () -> {
            key(KeyEvent.KEYCODE_MEDIA_NEXT);
            main.postDelayed(this::updateClock, 250);
        });
        put(cpNextBtn, cpNext, 14, 14, 40, 40);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(px(950), px(88), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        plp.bottomMargin = px(28);
        clockOverlay.addView(clockPlayer, plp);

        frame.addView(clockOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            clockOverlay.setAlpha(0f);
            clockOverlay.animate().alpha(1f).setDuration(220).withLayer();
        }
        updateClock();
    }

    private void updateClock() {
        if (clockOverlay == null) return;
        boolean clockOk = Store.clockSet(this);
        java.time.ZonedDateTime nowDt = java.time.Instant.ofEpochMilli(Store.now()).atZone(java.time.ZoneId.systemDefault());
        if (gauge != null && clockOk) gauge.updateTimeScene(nowDt);
        set(clockTime, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern(Logic.h24 ? "HH:mm" : "h:mm", Locale.ROOT)) : "--:--");
        set(clockDate, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)) : "");

        MediaController m = media != null && media.allowed ? media.current() : null;
        boolean hasMusic = m != null && !muted && Media.playing(m);
        // Keep bar visible while paused ONLY if it was already open; hide completely when opened with no music playing.
        if (hasMusic) {
            clockPlayer.setVisibility(View.VISIBLE);
            String title = Media.title(m), artist = Media.artist(m), app = Apps.name(this, m.getPackageName());
            set(clockSong, title == null ? app : title);
            set(clockArtist, artist != null && !artist.isEmpty() ? artist + " \u2022 " + app : app);
            Bitmap art = Media.art(m);
            setArtwork(clockArt, art, 12);
            clockPlayBtn.setImageResource(R.drawable.ic_glyph_pause);
            long dur = m.getMetadata() != null ? m.getMetadata().getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) : 0;
            long pos = m.getPlaybackState() != null ? m.getPlaybackState().getPosition() : 0;
            clockProg.setProgress(dur > 0 ? (int) Math.min(1000L, pos * 1000L / dur) : 0);
        } else {
            clockPlayer.setVisibility(View.GONE);
        }
    }

    private void closeClock(boolean toHomePage1) {
        if (clockOverlay == null) return;
        FrameLayout o = clockOverlay;
        clockOverlay = null;
        clockPlayer = null;
        lastTouch = SystemClock.elapsedRealtime();
        if (gauge != null) gauge.setPaused(clockOverlay != null || (pager != null && pager.page() != 0));
        if (toHomePage1 && pager != null) pager.goTo(0, false);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            o.animate().alpha(0f).setDuration(180).withLayer().withEndAction(() -> {
                if (o.getParent() != null) ((ViewGroup) o.getParent()).removeView(o);
            });
        } else {
            frame.removeView(o);
        }
    }

    // ---- Settings, which is also the first thing a new user sees ----
    private int settingY;

    private void useSarthi(String action) {
        if (!SarthiService.permitted(this)) {
            pendingSarthi = action;
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, SARTHI_MIC);
            return;
        }
        Store.prefs(this).edit().putBoolean("sarthi_enabled", true).apply();
        SarthiService.request(this, action);
    }

    private void openSarthiSettings() {
        FrameLayout s = openSheet("Sarthi"), list = new FrameLayout(this);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list); settingY = 0;
        boolean enabled = SarthiService.enabled(this);
        boolean wake = Store.prefs(this).getBoolean("sarthi_wake_enabled", false);
        boolean greeting = Store.prefs(this).getBoolean("sarthi_greeting", true);
        boolean marathi = Store.prefs(this).getBoolean("sarthi_marathi", true);
        setting(list, "Assistant", "Enable Sarthi microphone and voice commands", enabled ? "On" : "Off", () -> {
            if (enabled) {
                Store.prefs(this).edit().putBoolean("sarthi_enabled", false).apply();
                SarthiService.disable(this);
            } else useSarthi("refresh");
            openSarthiSettings();
        });
        setting(list, "Wake word", "Listen for Hey Sarthi while the display is on", wake ? "On" : "Off", () -> {
            if (!wake && SarthiWake.count(this) < 3) { trainSarthi(); return; }
            Store.prefs(this).edit().putBoolean("sarthi_wake_enabled", !wake).apply();
            if (enabled) SarthiService.request(this, "refresh");
            openSarthiSettings();
        });
        int samples = SarthiWake.count(this);
        setting(list, "Train wake word", samples + "/3 voice samples saved locally", samples == 3 ? "Retrain" : "Record", this::trainSarthi);
        setting(list, "Greeting", "Speak once per display boot", greeting ? "On" : "Off", () -> {
            Store.prefs(this).edit().putBoolean("sarthi_greeting", !greeting).apply(); openSarthiSettings();
        });
        String name = Store.prefs(this).getString("sarthi_name", "Omkar");
        setting(list, "Driver name", "Used in the greeting", name, () -> {
            android.widget.EditText input = new android.widget.EditText(this);
            input.setSingleLine(true); input.setText(name); input.setSelection(input.length());
            new android.app.AlertDialog.Builder(this).setTitle("Driver name").setView(input)
                    .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                        String n = input.getText().toString().trim();
                        if (!n.isEmpty()) Store.prefs(this).edit().putString("sarthi_name", n).apply();
                        openSarthiSettings();
                    }).show();
        });
        setting(list, "Language", "Speech recognition and reply language", marathi ? "Marathi" : "English", () -> {
            Store.prefs(this).edit().putBoolean("sarthi_marathi", !marathi).apply(); openSarthiSettings();
        });
        float speed = Store.prefs(this).getFloat("sarthi_speed", 1f);
        setting(list, "Voice speed", "Applies to recordings and text-to-speech", String.format(Locale.ROOT, "%.1fx", speed), () -> {
            String[] values = {"0.8x", "1.0x", "1.2x"};
            new android.app.AlertDialog.Builder(this).setTitle("Voice speed").setItems(values, (d, n) -> {
                Store.prefs(this).edit().putFloat("sarthi_speed", new float[] {.8f, 1f, 1.2f}[n]).apply();
                openSarthiSettings();
            }).show();
        });
        boolean contacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        setting(list, "Contacts access", "Optional, for opening a contact in the dialer", contacts ? "On" : "Allow", () -> {
            if (!contacts) requestPermissions(new String[] {Manifest.permission.READ_CONTACTS}, SARTHI_CONTACTS);
        });
        list.setMinimumHeight(px(settingY));
        put(s, scroll, 0, 98, grid.at[Logic.SHEET][2], grid.at[Logic.SHEET][3] - 98);
    }

    private void trainSarthi() {
        if (SarthiWake.count(this) == 3) {
            new android.app.AlertDialog.Builder(this).setTitle("Retrain Hey Sarthi?")
                    .setMessage("This replaces the three saved voice samples.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Retrain", (d, w) -> {
                        SarthiWake.clear(this); useSarthi("enroll"); openSarthiSettings();
                    }).show();
            return;
        }
        new android.app.AlertDialog.Builder(this).setTitle("Train Hey Sarthi")
                .setMessage("Record three separate samples. Say Hey Sarthi naturally after each tap. Train while parked.")
                .setNegativeButton("Cancel", null).setPositiveButton("Record sample", (d, w) -> useSarthi("enroll")).show();
    }

    @Override public void sarthiState(String state, String text) {
        if (android.os.Looper.myLooper() != Looper.getMainLooper()) {
            main.post(() -> sarthiState(state, text)); return;
        }
        if (sarthiPill == null) return;
        if (state.equals("level")) {
            try { sarthiPill.level(Float.parseFloat(text)); } catch (NumberFormatException ignored) {}
            return;
        }
        if (!state.equals("hidden")) sarthiPill.bringToFront();
        sarthiPill.show(state, text);
        if (state.equals("done") && text.startsWith("Wake sample") && "Sarthi".equals(sheetName))
            main.postDelayed(() -> { if ("Sarthi".equals(sheetName)) openSarthiSettings(); }, 1600);
    }

    @Override public boolean sarthiAction(SarthiCommand c) {
        try {
            switch (c.kind) {
                case HOME: case WORK: case NAV: {
                    String to = c.kind == SarthiCommand.Kind.NAV ? c.value :
                            Store.prefs(this).getString("place " + (c.kind == SarthiCommand.Kind.HOME ? "Home" : "Work"), "");
                    if (to.isEmpty() || !Apps.installed(this, Apps.GOOGLE_MAPS)) return false;
                    return go(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(to)))
                            .setPackage(Apps.GOOGLE_MAPS));
                }
                case PLAY: {
                    MediaController m = media.allowed ? media.current() : null;
                    if (c.value.isEmpty() && m != null) { m.getTransportControls().play(); return true; }
                    String id = Apps.button(this, Apps.MUSIC);
                    Intent i = new Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").putExtra("query", c.value);
                    if (id != null) {
                        i.setPackage(Apps.pkg(id));
                        if ("app.caros.music".equals(Apps.pkg(id))) i.putExtra("sarthi_result", SarthiService.musicResult());
                    }
                    if (i.resolveActivity(getPackageManager()) != null) return go(i);
                    if (c.value.isEmpty() && id != null)
                        return go(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                .setComponent(ComponentName.unflattenFromString(id)));
                    return false;
                }
                case PAUSE: case NEXT: case PREVIOUS: {
                    MediaController m = media.allowed ? media.current() : null;
                    if (m == null) return false;
                    if (c.kind == SarthiCommand.Kind.PAUSE) m.getTransportControls().pause();
                    else if (c.kind == SarthiCommand.Kind.NEXT && Media.can(m, PlaybackState.ACTION_SKIP_TO_NEXT))
                        m.getTransportControls().skipToNext();
                    else if (c.kind == SarthiCommand.Kind.PREVIOUS && Media.can(m, PlaybackState.ACTION_SKIP_TO_PREVIOUS))
                        m.getTransportControls().skipToPrevious();
                    else return false;
                    return true;
                }
                case UP: case DOWN:
                    getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            c.kind == SarthiCommand.Kind.UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
                    return true;
                case MUTE: if (!muted) mute(); return muted;
                case GOODBYE: return true;
                case OPEN:
                    for (android.content.pm.ResolveInfo a : Apps.all(this))
                        if (a.loadLabel(getPackageManager()).toString().equalsIgnoreCase(c.value))
                            return go(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                    .setComponent(ComponentName.unflattenFromString(Apps.id(a))));
                    return false;
                case CALL:
                    if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false;
                    android.net.Uri uri = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
                    String[] cols = {android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER};
                    String number = null;
                    try (android.database.Cursor q = getContentResolver().query(uri, cols,
                            android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " = ?",
                            new String[] {c.value}, null)) {
                        if (q == null || !q.moveToFirst()) return false;
                        number = q.getString(0);
                        if (q.moveToNext() && !number.equals(q.getString(0))) return false;
                    }
                    return number != null && go(new Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", number, null)));
                default: return false;
            }
        } catch (RuntimeException e) { return false; }
    }

    private void openSettings() {
        ScrollView old = sheet == null || !"Settings".equals(sheetName) ? null : sheet.findViewWithTag("list");
        int at = old == null ? settingsScroll : old.getScrollY();
        settingsScroll = 0;
        FrameLayout s = openSheet("Settings"), list = new FrameLayout(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setTag("list");
        scroll.addView(list);
        settingY = 0;
        setting(list, "Location", "Precise for speed, distance and weather", located() ? "On" : locationAllowed() ? "Precise" : "Allow", () -> {
            asked = SystemClock.elapsedRealtime();
            if (!located()) requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION);
        });
        setting(list, "Music and navigation", "Notification access for songs and Maps ETA", media.allowed ? "On" : "Allow", this::allowSongs);
        boolean isHome = Home.on(this);
        setting(list, "Home screen", "Open Sarthi when the display starts", isHome ? "On" : "Choose", () -> { if (!isHome) offerHome(); else if (!Home.page(this)) say(NO_PAGE); });
        setting(list, Auto.NAME, "Maps, music and calls from an Android phone", Auto.on(this) ? "On" : "Set up", this::openAuto);
        int shape = Store.prefs(this).getInt("car shape", 0);
        setting(list, "Your car", "Shape and colour, or your own picture", shape < 0 ? "Your picture" : CarArt.COLOUR[Store.prefs(this).getInt("car colour", 1)] + " " + CarArt.SHAPE[shape].toLowerCase(Locale.ROOT).replace("suv", "SUV"), this::openCar);
        setting(list, "Units", "Fuel log itself always uses km, litres and kg", Logic.UNITS[Logic.units], () ->
            selectSetting("Units", Logic.UNITS, Logic.units, i -> {
                float limitKmh = (float) speedLimitKmh();
                Logic.units = i;
                Store.prefs(this).edit().putInt("units", i).putFloat("limit_kmh", limitKmh).remove("limit").apply();
                weather = Weather.saved(this);
                rebuild();
            }));
        long limit = Math.round(Logic.dist(speedLimitKmh()));
        setting(list, "Speed warning", "The speed turns red above this", limit == 0 ? "Off" : limit + " " + Logic.speedUnit(), () -> {
            int[] limits = Logic.units == Logic.METRIC ? LIMITS_KMH : LIMITS_MPH;
            String[] options = new String[limits.length];
            int selected = 0, nearest = Integer.MAX_VALUE;
            for (int i = 0; i < limits.length; i++) {
                options[i] = limits[i] == 0 ? "Off" : limits[i] + " " + Logic.speedUnit();
                int distance = (int) Math.abs(limits[i] - limit);
                if (distance < nearest) { nearest = distance; selected = i; }
            }
            selectSetting("Speed warning", options, selected, i ->
                Store.prefs(this).edit().putFloat("limit_kmh", (float) (limits[i] * (Logic.units == Logic.METRIC ? 1 : 1.609344)))
                        .remove("limit").apply());
        });
        String maps = Apps.maps(this);
        setting(list, "Maps app", "Used by Map, Work, Home and nearby places", maps == null ? "Choose" : Apps.name(this, maps), () -> openPicker("Maps app", a -> {
            Store.prefs(this).edit().putString("maps", Apps.pkg(a.id)).apply();
            build();
            fitTag();
            openSettings();
        }));
        setting(list, "Welcome voice", "Plays once when the car starts", new String[] {"Off", "Spoken", "Your recording"}[Welcome.choice(this)], this::openVoice);
        setting(list, "Sarthi assistant", "Voice commands, wake word and greeting", SarthiService.enabled(this) ? "On" : "Off", this::openSarthiSettings);
        boolean carAnim = Store.prefs(this).getBoolean("car_anim", true);
        setting(list, "Car animation", "Driving motion inside the car widget", carAnim ? "On" : "Off", () -> {
            boolean next = !carAnim;
            Store.prefs(this).edit().putBoolean("car_anim", next).apply();
            if (gauge != null) gauge.setAnimationEnabled(next);
            openSettings();
        });
        int idleMin = Store.prefs(this).getInt("idle_min", 2);
        setting(list, "Idle clock", "Show pure black clock after no touch", idleMin == 0 ? "Off" : idleMin + " min", () -> {
            String[] options = new String[IDLE_OPTS.length];
            int selected = 0;
            for (int i = 0; i < IDLE_OPTS.length; i++) {
                options[i] = IDLE_OPTS[i] == 0 ? "Off" : IDLE_OPTS[i] + " min";
                if (IDLE_OPTS[i] == idleMin) selected = i;
            }
            selectSetting("Idle clock", options, selected, i ->
                Store.prefs(this).edit().putInt("idle_min", IDLE_OPTS[i]).apply());
        });
        setting(list, "App updates", "Sarthi Launcher and Music", "Open", this::openUpdates);
        setting(list, "About and privacy", "What leaves this display, and credits", "Open", this::openAbout);
        list.setMinimumHeight(px(settingY));
        put(s, scroll, 0, 98, grid.at[Logic.SHEET][2], grid.at[Logic.SHEET][3] - 98);
        if (at > 0) scroll.post(() -> scroll.scrollTo(0, at));
    }

    private void openUpdates() {
        FrameLayout s = openSheet("Updates"), list = new FrameLayout(this);
        settingPicker = "Updates";
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        settingY = 0;
        launcherUpdateValue = setting(list, "Sarthi Launcher", "Check the hosted version and download it", Install.updateValue(this, getPackageName()),
                () -> beginUpdate(getPackageName()));
        musicUpdateValue = setting(list, "Music", "Separate app · install or update here", Install.updateValue(this, Install.MUSIC_HUB),
                () -> beginUpdate(Install.MUSIC_HUB));
        installPermissionValue = setting(list, "Install access", "Allow Sarthi to open Android's installer", installAllowed() ? "Allowed" : "Allow", this::openInstallAccess);
        list.setMinimumHeight(px(settingY));
        put(s, scroll, 0, 98, grid.at[Logic.SHEET][2], grid.at[Logic.SHEET][3] - 98);
        showUpdateValues();
    }

    private void showUpdateValues() {
        if (!"Updates".equals(sheetName)) return;
        if (launcherUpdateValue != null) set(launcherUpdateValue, Install.updateValue(this, getPackageName()));
        if (musicUpdateValue != null) set(musicUpdateValue, Install.updateValue(this, Install.MUSIC_HUB));
        if (installPermissionValue != null) set(installPermissionValue, installAllowed() ? "Allowed" : "Allow");
    }

    private boolean installAllowed() {
        return android.os.Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
    }

    private void beginUpdate(String pkg) {
        if (!installAllowed()) { openInstallAccess(); return; }
        Install.start(this, pkg);
    }

    private void openInstallAccess() {
        if (installAllowed()) {
            say("Android will ask you to confirm each install.");
            return;
        }
        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.fromParts("package", getPackageName(), null));
        go(i);
    }

    private void selectSetting(String title, String[] options, int selected, java.util.function.IntConsumer apply) {
        ScrollView old = sheet == null ? null : sheet.findViewWithTag("list");
        settingsScroll = old == null ? 0 : old.getScrollY();
        FrameLayout s = openSheet(title);
        settingPicker = title;
        int w = grid.at[Logic.SHEET][2];
        ScrollView scroll = new ScrollView(this);
        FrameLayout list = new FrameLayout(this);
        scroll.addView(list);
        for (int i = 0; i < options.length; i++) {
            final int n = i, y = i * 78;
            FrameLayout b = button(list, options[i] + (i == selected ? ", selected" : ""), 0, y, w, 78, () -> {
                apply.accept(n);
                returnToSettings();
            });
            text(b, options[i], 32, 0, w - 210, 78, 28, bold, p.ink, Gravity.START);
            if (i == selected) text(b, "Selected", w - 174, 0, 142, 78, 22, bold, p.accent, Gravity.END);
            line(list, 0, y + 76, w, 2);
        }
        put(s, scroll, 0, 98, w, grid.at[Logic.SHEET][3] - 98);
    }

    private void returnToSettings() {
        settingPicker = null;
        openSettings();
    }

    private void fitTag() { root.setTag((frame.getWidth() - frame.getPaddingLeft() - frame.getPaddingRight()) + "x" + (frame.getHeight() - frame.getPaddingTop() - frame.getPaddingBottom())); }

    /** Returns the word on the right. */
    private TextView setting(FrameLayout in, String title, String sub, String value, Runnable tap) {
        int w = grid.at[Logic.SHEET][2], y = settingY;
        FrameLayout b = button(in, title + ", " + value, 0, y, w, 104, tap);
        TextView v = text(b, value, w - 332, 0, 300, 104, 26, bold, value.equals("On") ? p.soft : p.accent, Gravity.END);
        int valueSpace = Math.max(140, Math.min(350, (int) Math.ceil(v.getPaint().measureText(value) / layoutScale) + 80));
        text(b, title, 32, 18, w - valueSpace, 36, 30, bold, p.ink, Gravity.START);
        text(b, sub, 32, 56, w - valueSpace, 28, 21, medium, p.soft, Gravity.START);
        line(in, 0, y + 104, w, 2);
        settingY += 106;
        return v;
    }

    private void saveCar(int shape, int colour) {
        Store.prefs(this).edit().putInt("car shape", shape).putInt("car colour", colour).apply();
        build();
        fitTag();
        openCar();
    }

    private void openCar() {
        int w = grid.at[Logic.SHEET][2], h = grid.at[Logic.SHEET][3], shape = Store.prefs(this).getInt("car shape", 0), colour = Store.prefs(this).getInt("car colour", 1), third = w / 3;
        boolean own = shape < 0;
        FrameLayout s = openSheet("Your car");
        for (int i = 0; i < 3; i++) {
            int n = i;
            CarArt art = new CarArt(i, colour, null);
            FrameLayout b = button(s, CarArt.SHAPE[i], i * third, 98, third, 212, () -> saveCar(n, colour));
            float k = layoutScale;
            put(b, new View(this) {
                @Override protected void onDraw(android.graphics.Canvas c) { c.scale(k, k); art.draw(c, 0, 0, 255); }
            }, (third - 236) / 2, 24, 236, 124);
            text(b, CarArt.SHAPE[i], 0, 160, third, 34, 26, bold, n == shape ? p.ink : p.soft, Gravity.CENTER);
            if (n == shape) mark(s, i * third + third / 2 - 40, 302, 80);
        }
        line(s, 0, 310, w, 2);
        int step = (w - 40) / 8;
        for (int i = 0; i < 8; i++) {
            int n = i;
            FrameLayout b = button(s, CarArt.COLOUR[i], 20 + i * step, 312, step, 152, () -> saveCar(Math.max(0, shape), n));
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(CarArt.PAINT[i]);
            g.setStroke(px(2), p.line);
            View dot = new View(this);
            dot.setBackground(g);
            put(b, dot, (step - 60) / 2, 28, 60, 60);
            text(b, CarArt.COLOUR[i], 0, 100, step, 30, 21, bold, !own && n == colour ? p.ink : p.soft, Gravity.CENTER);
            if (!own && n == colour) mark(s, 20 + i * step + step / 2 - 30, 456, 60);
        }
        line(s, 0, 464, w, 2);
        FrameLayout b = button(s, "Use your own picture", 0, 466, w, Math.min(162, h - 466), () -> pick(PICTURE, "image/*"));
        text(b, "Use your own picture", 32, 40, w - 180, 40, 32, bold, p.ink, Gravity.START);
        text(b, own ? "In use now. Tap to change it" : "A picture with a clear background looks best", 32, 84, w - 180, 30, 23, medium, p.soft, Gravity.START);
        icon(b, R.drawable.ic_plus, w - 96, 49, 60, p.accent);
    }

    private void mark(ViewGroup in, int x, int y, int w) {
        View v = new View(this);
        v.setBackgroundColor(p.accent);
        put(in, v, x, y, w, 6);
    }

    private void openVoice() {
        FrameLayout s = openSheet("Welcome voice");
        choice(s, 98, "Off", "No sound when the car starts", R.drawable.ic_muted, () -> voice(Welcome.OFF));
        choice(s, 240, "Spoken by this display", "\u201cWelcome aboard. All systems are ready.\u201d", R.drawable.ic_sound, () -> voice(Welcome.SPOKEN));
        choice(s, 382, "Your own recording", "Choose a short sound file", R.drawable.ic_plus, () -> pick(SOUND, "audio/*"));
    }

    private void voice(int choice) {
        Store.prefs(this).edit().putInt("voice", choice).apply();
        openSettings();
        if (choice != Welcome.OFF && !muted) Welcome.play(getApplicationContext(), () -> say(choice == Welcome.OWN ? "This display can't play that file" : "This display has no voice installed. Use your own recording"));
    }

    private void openAbout() {
        FrameLayout s = openSheet("About and privacy");
        int w = grid.at[Logic.SHEET][2];
        String[] lines = {
            "Sarthi has no account, no ads and no tracking. Your trips, places and settings stay on this display.",
            "For weather, your position to about 1 km goes to Open-Meteo.com.",
            "Work, Home and nearby places open in your maps app, which then knows where you go.",
            "Only Update and Install contact GitHub, when you tap them.",
            "Notification access provides song details and Google Maps navigation text. Navigation text stays in memory.",
            "Weather and air quality data by Open-Meteo.com, licence CC BY 4.0.",
            "Speed comes from GPS. Trust your car's own speedometer.",
            "Open Headunit, by Andr\u00e9 Rinas (AGPL-3.0), shows Android Auto. Google made or approved neither app.",
        };
        TextView t = text(s, TextUtils.join("\n\n", lines), 32, 120, w - 64, grid.at[Logic.SHEET][3] - 140, 23, medium, p.ink, Gravity.START);
        t.setSingleLine(false);
        t.setGravity(Gravity.TOP | Gravity.START);
    }

    // ---- The driver's own picture and sound, copied into this app so the original can be moved ----
    private void pick(int what, String type) {
        try {
            startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type), what);
        } catch (RuntimeException e) {
            say("This display has no app for choosing files");
        }
    }

    @Override protected void onActivityResult(int what, int result, Intent data) {
        if (what == HOME) {
            // As with location: an answer this quick means Android didn't ask, because it was refused before.
            if (result != RESULT_OK && SystemClock.elapsedRealtime() - asked < 500 && !Home.page(this)) say(NO_PAGE);
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri from = data.getData();
        background.execute(() -> {
            boolean ok = what == PICTURE ? copyPicture(from) : copySound(from);
            main.post(() -> {
                if (root == null) build(); // Android closed the app while the file was being chosen.
                if (!ok) say(what == PICTURE ? "Couldn't open that picture" : "Couldn't use that file. Choose a sound under 5 MB");
                else if (what == PICTURE) saveCar(-1, Store.prefs(this).getInt("car colour", 1));
                else voice(Welcome.OWN);
            });
        });
    }

    private boolean copyPicture(android.net.Uri from) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(from)) { BitmapFactory.decodeStream(in, null, o); }
            if (o.outWidth <= 0) return false;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 1400) o.inSampleSize *= 2;
            Bitmap b;
            try (InputStream in = getContentResolver().openInputStream(from)) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) return false;
            float k = Math.min(1, 700f / Math.max(b.getWidth(), b.getHeight()));
            b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            File part = new File(getFilesDir(), "part");
            try (OutputStream out = new FileOutputStream(part)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            return part.renameTo(CarArt.file(this));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private boolean copySound(android.net.Uri from) {
        File part = new File(getFilesDir(), "part");
        try (InputStream in = getContentResolver().openInputStream(from); OutputStream out = new FileOutputStream(part)) {
            byte[] b = new byte[16384];
            long all = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                all += n;
                if (all > 5_000_000) return false;
                out.write(b, 0, n);
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
        return part.renameTo(Welcome.file(this));
    }

    // ---- All apps ----
    private void openApps() {
        showHidden = false;
        FrameLayout s = openSheet("All apps");
        int w = grid.at[Logic.SHEET][2];
        toggle(s, w - 550, () -> showHidden ? "Hide extras" : "Show hidden", () -> { showHidden = !showHidden; loadApps(s); });
        toggle(s, w - 326, () -> "Settings", () -> { Install.newest = false; openSettings(); });
        loadApps(s);
    }

    private void toggle(ViewGroup in, int x, java.util.function.Supplier<String> label, Runnable tap) {
        TextView[] t = new TextView[1];
        FrameLayout b = button(in, label.get(), x, 0, 224, 96, () -> { tap.run(); t[0].setText(label.get()); });
        t[0] = text(b, label.get(), 0, 0, 224, 96, 22, bold, p.accent, Gravity.CENTER);
    }

    /** Asked for each time, so new installs appear by themselves. Hold an app to hide it or bring it back. */
    private void loadApps(FrameLayout s) {
        load(s, showHidden, a -> { closeSheet(); if (!go(a.intent())) say("Couldn't open " + a.name); }, a -> {
            Set<String> hidden = Apps.hidden(this);
            boolean hide = hidden.add(a.id);
            if (!hide) hidden.remove(a.id);
            Store.prefs(this).edit().putStringSet("hidden", hidden).apply();
            say(a.name + (hide ? " hidden. Find it under Show hidden" : " is back"));
            loadApps(s);
        });
    }

    private void openPicker(String title, java.util.function.Consumer<Apps.App> chosen) { load(openSheet(title), true, chosen, null); }

    private void load(FrameLayout s, boolean all, java.util.function.Consumer<Apps.App> tap, java.util.function.Consumer<Apps.App> hold) {
        background.execute(() -> {
            List<Apps.App> list = Apps.list(getApplicationContext(), all);
            main.post(() -> { if (sheet == s) showApps(s, list, tap, hold); });
        });
    }

    private void showApps(FrameLayout s, List<Apps.App> list, java.util.function.Consumer<Apps.App> tap, java.util.function.Consumer<Apps.App> hold) {
        View old = s.findViewWithTag("list");
        if (old != null) s.removeView(old);
        int w = grid.at[Logic.SHEET][2], columns = w / 170, cw = w / columns;
        GridView g = new GridView(this);
        g.setTag("list");
        g.setNumColumns(columns);
        g.setSelector(new ColorDrawable(Color.TRANSPARENT));
        g.setPadding(0, px(6), 0, px(28));
        g.setClipToPadding(false);
        g.setVerticalFadingEdgeEnabled(true);
        g.setFadingEdgeLength(px(56));
        g.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int n) { return list.get(n); }
            @Override public long getItemId(int n) { return n; }
            @Override public View getView(int n, View v, ViewGroup parent) {
                Apps.App a = list.get(n);
                FrameLayout cell = new FrameLayout(HomeActivity.this);
                cell.setLayoutParams(new GridView.LayoutParams(px(cw), px(152)));
                FrameLayout b = button(cell, a.name, 0, 0, cw, 152, () -> tap.accept(a));
                if (hold != null) b.setOnLongClickListener(x -> { hold.accept(a); return true; });
                ImageView i = icon(b, R.drawable.ic_apps, (cw - 64) / 2, 25, 64, p.accent);
                if (a.own != null) { i.setImageTintList(null); i.setImageDrawable(a.own); } else i.setImageResource(a.icon);
                text(b, a.name, 6, 103, cw - 12, 28, 23, bold, a.hidden ? p.soft : p.ink, Gravity.CENTER);
                if (a.hidden) b.setAlpha(.5f);
                return cell;
            }
        });
        put(s, g, 0, 98, w, grid.at[Logic.SHEET][3] - 98);
    }

    // ---- Hidden demo speed & scene bar (long-press the car in Car/clock widget) ----
    private void toggleDemoBar() {
        if (demoBar != null) { closeDemoBar(); return; }
        if (root == null || gauge == null) return;
        // Dock cleanly along the bottom strip so Map title, Music icon, car & wheels are NEVER covered.
        demoBar = glassPanel(root, 132, 573, 1116, 54, 18, 0xEC101324);
        demoBar.setElevation(px(12));

        android.widget.LinearLayout row = new android.widget.LinearLayout(this);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), 0, px(12), 0);
        demoBar.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int cur = gauge.demoSpeed() >= 0f ? Math.round(gauge.demoSpeed()) : 0;
        demoLabel = new TextView(this);
        demoLabel.setText(cur + " km/h");
        demoLabel.setTypeface(figures);
        demoLabel.setFontFeatureSettings("tnum");
        demoLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(20));
        demoLabel.setTextColor(Color.WHITE);
        demoLabel.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(demoLabel, new android.widget.LinearLayout.LayoutParams(px(96), ViewGroup.LayoutParams.MATCH_PARENT));

        android.widget.SeekBar bar = new android.widget.SeekBar(this);
        bar.setMax(100);
        bar.setProgress(cur);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int v, boolean fromUser) {
                if (gauge != null) gauge.setDemoSpeed(v);
                if (demoLabel != null) demoLabel.setText(v + " km/h");
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        android.widget.LinearLayout.LayoutParams lpBar = new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpBar.setMargins(px(6), 0, px(10), 0);
        row.addView(bar, lpBar);

        int[] speeds = {0, 20, 40, 80};
        for (int sp : speeds) {
            row.addView(demoChip(String.valueOf(sp), 58, 0xFF2563EB, () -> {
                bar.setProgress(sp);
                if (gauge != null) gauge.setDemoSpeed(sp);
                if (demoLabel != null) demoLabel.setText(sp + " km/h");
            }));
        }

        View sep = new View(this);
        sep.setBackgroundColor(0x44FFFFFF);
        android.widget.LinearLayout.LayoutParams lpSep = new android.widget.LinearLayout.LayoutParams(px(2), px(34));
        lpSep.setMargins(px(10), 0, px(10), 0);
        row.addView(sep, lpSep);

        String[] scLabels = {"Auto", "Morn", "Eve", "Night"};
        int[] scVals = {-1, CarClock.SCENE_MORNING, CarClock.SCENE_EVENING, CarClock.SCENE_NIGHT};
        for (int i = 0; i < scLabels.length; i++) {
            final int val = scVals[i];
            row.addView(demoChip(scLabels[i], 68, 0xFF4F46E5, () -> {
                if (gauge != null) gauge.setSceneOverride(val);
            }));
        }

        row.addView(demoChip("X", 48, 0xFFDC2626, this::closeDemoBar));
        if (gauge != null) gauge.setDemoSpeed(cur);
    }

    private TextView demoChip(String label, int width, int color, Runnable tap) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTypeface(bold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(16));
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(12));
        t.setBackground(bg);
        t.setOnClickListener(v -> tap.run());
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(px(width), px(44));
        lp.setMargins(px(4), 0, px(4), 0);
        t.setLayoutParams(lp);
        return t;
    }

    private void closeDemoBar() {
        if (demoBar != null && demoBar.getParent() instanceof ViewGroup) {
            ((ViewGroup) demoBar.getParent()).removeView(demoBar);
        }
        demoBar = null;
        demoLabel = null;
        if (gauge != null) {
            gauge.setDemoSpeed(-1f);
            // Keep the selected debug scene until Auto is chosen.
        }
    }

    // ---- Soft atmospheric album-art background echo (thumbnail always stays crisp on left) ----
    private void applyMusicSplitArt(Bitmap art, String splitKey) {
        if (musicBgArt == null || musicArtWrap == null) return;
        boolean hasArt = art != null && !art.isRecycled();
        if (!hasArt) {
            if (!lastSplitKey.isEmpty()) {
                lastSplitKey = "";
                musicBgArt.setImageDrawable(null);
                musicBgArt.setVisibility(View.GONE);
            }
            return;
        }
        if (splitKey.equals(lastSplitKey)) return;
        lastSplitKey = splitKey;
        int darkBase = blend(lastArtColor, 0xFF0E0C16, 0.80f);
        Bitmap split = buildSplitCover(art, darkBase, 471, 295);
        musicBgArt.setImageBitmap(split);
        musicBgArt.setVisibility(View.VISIBLE);
        musicBgArt.setAlpha(0f);
        musicBgArt.animate().alpha(1f).setDuration(260).start();
    }

    private static Bitmap buildSplitCover(Bitmap raw, int baseColor, int w, int h) {
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(out);
        android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);

        // 1. Deep obsidian dominant color base matching album mood.
        cv.drawColor(baseColor);

        // 2. Softly blurred low-res cover echo positioned on the right half (fast on 1 GB RAM).
        Bitmap tiny = Bitmap.createScaledBitmap(raw, 48, 30, true);
        int drawSize = Math.round(w * 0.72f);
        int left = w - drawSize;
        android.graphics.RectF dst = new android.graphics.RectF(left, 0, w, h);
        pt.setAlpha(95); // subtle ~37% ambient glow behind right side, never distracting!
        cv.drawBitmap(tiny, null, dst, pt);
        pt.setAlpha(255);
        tiny.recycle();

        // 3. Seamless horizontal fade from opaque dark base on left into ambient cover echo on right.
        int rgb = baseColor & 0x00FFFFFF;
        pt.setShader(new android.graphics.LinearGradient(
                0, 0, w * 0.68f, 0,
                new int[] { baseColor, baseColor, (rgb | 0x99000000), rgb },
                new float[] { 0f, 0.28f, 0.62f, 1f },
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, pt);
        pt.setShader(null);
        return out;
    }

    private static Bitmap trimLetterbox(Bitmap bm) {
        int bw = bm.getWidth(), bh = bm.getHeight();
        if (bw < 32 || bh < 32) return bm;
        int top = 0, bot = bh - 1;
        int[] row = new int[bw];
        while (top < bh / 3) {
            bm.getPixels(row, 0, bw, 0, top, bw, 1);
            if (!isDarkRow(row)) break;
            top++;
        }
        while (bot > bh * 2 / 3) {
            bm.getPixels(row, 0, bw, 0, bot, bw, 1);
            if (!isDarkRow(row)) break;
            bot--;
        }
        if (top < 6 && bot > bh - 7) return bm;
        int ch = Math.max(16, bot - top + 1);
        return Bitmap.createBitmap(bm, 0, top, bw, ch);
    }

    private static boolean isDarkRow(int[] row) {
        int step = Math.max(1, row.length / 24);
        int bright = 0, total = 0;
        for (int i = 0; i < row.length; i += step) {
            int c = row[i];
            int lum = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / 3;
            if (lum > 18) bright++;
            total++;
        }
        return bright * 5 < total;
    }

    // ---- Live incoming call banner (via CallFeed / Notification.CATEGORY_CALL) ----
    private void showCallBanner() {
        CallFeed.Call call = CallFeed.current();
        if (callBanner != null && callBanner.getParent() instanceof ViewGroup) {
            ((ViewGroup) callBanner.getParent()).removeView(callBanner);
        }
        callBanner = null;
        if (call == null || root == null) return;
        if (clockOverlay != null) closeClock(false);

        int bw = 620, bh = 84;
        int bx = 136 + (1116 - bw) / 2;
        callBanner = glassPanel(root, bx, 18, bw, bh, 24, 0xF012162A);
        callBanner.setElevation(px(16));
        callBanner.setOnClickListener(v -> CallFeed.fire(call.open));

        ImageView ic = icon(callBanner, R.drawable.ic_phone, 18, 18, 48, 0xFF34C759);
        ic.setContentDescription("Call");
        text(callBanner, call.caller, 80, 14, bw - 310, 32, 23, bold, Color.WHITE, Gravity.START);
        text(callBanner, call.status.isEmpty() ? "Incoming call" : call.status, 80, 46, bw - 310, 24, 15, medium, 0xCCDFE4F5, Gravity.START);

        int right = bw - 16;
        if (call.answer != null) {
            right -= 104;
            TextView ans = demoChip("Answer", 104, 0xFF22C55E, () -> CallFeed.fire(call.answer));
            put(callBanner, ans, right, 20, 104, 44);
            right -= 10;
        }
        if (call.decline != null) {
            right -= 104;
            TextView dec = demoChip("Decline", 104, 0xFFEF4444, () -> CallFeed.fire(call.decline));
            put(callBanner, dec, right, 20, 104, 44);
        }

        callBanner.setTranslationY(-px(96));
        callBanner.setAlpha(0f);
        callBanner.animate().translationY(0f).alpha(1f).setDuration(240).start();
    }

    // ---- Throttled live street name for idle Map widget (min 25s & 40m moved) ----
    private void maybeFetchStreet() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastStreetAt < 25_000L && lastStreetAt > 0) return;
        android.location.Location loc = null;
        try {
            android.location.LocationManager lm = getSystemService(android.location.LocationManager.class);
            loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
            if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
        } catch (RuntimeException ignored) {}
        if (loc == null) return;
        double lat = loc.getLatitude(), lon = loc.getLongitude();
        if (!Double.isNaN(lastStreetLat) && !Double.isNaN(lastStreetLon)) {
            float[] d = new float[1];
            android.location.Location.distanceBetween(lastStreetLat, lastStreetLon, lat, lon, d);
            if (d[0] < 40f && !lastStreet.isEmpty()) return;
        }
        streetFetching = true;
        lastStreetAt = now;
        lastStreetLat = lat;
        lastStreetLon = lon;
        background.execute(() -> {
            String result = "";
            try {
                if (android.location.Geocoder.isPresent()) {
                    android.location.Geocoder g = new android.location.Geocoder(getApplicationContext(), Locale.getDefault());
                    List<android.location.Address> list = g.getFromLocation(lat, lon, 1);
                    if (list != null && !list.isEmpty()) {
                        android.location.Address a = list.get(0);
                        String road = a.getThoroughfare();
                        String area = a.getSubLocality() != null ? a.getSubLocality() : a.getLocality();
                        if (road != null && !road.isEmpty()) {
                            result = area != null && !area.isEmpty() ? road + ", " + area : road;
                        } else if (area != null && !area.isEmpty()) {
                            result = area;
                        }
                    }
                }
            } catch (Exception ignored) {}
            final String found = result;
            main.post(() -> {
                streetFetching = false;
                if (!found.isEmpty() && !found.equals(lastStreet)) {
                    lastStreet = found;
                    if (NavigationFeed.state() == null && mapSub != null) set(mapSub, lastStreet);
                }
            });
        });
    }
}
