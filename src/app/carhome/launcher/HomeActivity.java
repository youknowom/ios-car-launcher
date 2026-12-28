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
public class HomeActivity extends Activity {
    private static final int LOCATION = 1, PICTURE = 2, SOUND = 3, HOME = 4;
    private static final String NO_PAGE = "Press the home button and choose Car OS";
    private static final int[] LIMITS = {0, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130};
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
    private CarClock gauge;
    private Pager pager;
    private final View[] pageDots = new View[2];
    private TextView dockTime, dockDate;
    private TextView range, rangeText, song, songState, songEyebrow, aqi, aqiWord, wxTitle, wxText, muteText, muteText2;
    private final TextView[] stat = new TextView[3], statText = new TextView[3], rowTitle = new TextView[2], rowText = new TextView[2];
    private final ImageView[] rowIcon = new ImageView[2];
    private ImageView prev, play, next, musicArt, wxIcon, muteIcon, muteIcon2, appsIcon;
    private GradientDrawable musicBg, wxBg, aqiBarFill;
    private View aqiBar, muteTile2;
    private String lastArtKey = "";
    private int lastArtColor;
    private TextView appsText, autoText, autoValue, updateValue;
    private String autoName;
    private int wxTop;
    private View aqiStripe, wxPanel, weatherTile, muteTile;
    private FrameLayout sheet;
    private String sheetName;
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

    // ---- Life ----
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        bold = font("inter_semibold.ttf", "sans-serif-medium");
        medium = font("inter_medium.ttf", "sans-serif-medium");
        figures = font("inter_semibold.ttf", "sans-serif-medium");
        Logic.units = Store.prefs(this).getInt("units", Logic.METRIC);
        Logic.h24 = android.text.format.DateFormat.is24HourFormat(this);
        media = new Media(this, this::showMedia);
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
        Welcome.maybe(getApplicationContext());
    }

    /** Lays the screen out again if the room for it changed: first start, turned, or split screen. */
    private void fit() {
        int w = frame.getWidth() - frame.getPaddingLeft() - frame.getPaddingRight(), h = frame.getHeight() - frame.getPaddingTop() - frame.getPaddingBottom();
        if (w <= 0 || h <= 0 || root != null && root.getTag().equals(w + "x" + h)) return;
        String open = sheetName;
        grid = new Logic.Grid(w, h);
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
        if (muted) muted(false);
        getSystemService(AudioManager.class).abandonAudioFocus(focus);
        Auto.stop(this);
        background.shutdown();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        DriveService.start(this);
        // An answer this quick means Android showed nothing, because it was refused for good. Only the system's own page can allow it now.
        if (SystemClock.elapsedRealtime() - asked < 500 && !located() && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)));
        }
        nextWeather = 0;
        if ("Settings".equals(sheetName)) openSettings();
    }

    private boolean located() { return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onBackPressed() {
        if (clockOverlay != null) closeClock(true);
        else if (offer != null) closeOffer();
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
            if (Install.percent >= 0 || Auto.NAME.equals(sheetName) || "Settings".equals(sheetName)) showAuto();
            long t = SystemClock.elapsedRealtime();
            if (t > nextWeather && !fetching) fetchWeather();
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

    /** Light by day and dark by night. The button overrides that until the next sunrise or sunset. */
    private boolean wantLight() {
        boolean day = Store.prefs(this).getBoolean("day", false);
        if (Store.clockSet(this)) {
            int hour = java.time.LocalTime.now().getHour();
            boolean now = Store.prefs(this).contains("lat") ? Logic.isDay(Store.now(), Store.prefs(this).getFloat("lat", 0), Store.prefs(this).getFloat("lon", 0)) : hour >= 7 && hour < 18;
            if (now != day || !Store.prefs(this).contains("day")) Store.prefs(this).edit().putBoolean("day", now).remove("light").apply();
            day = now;
        }
        return Store.prefs(this).getBoolean("light", day);
    }

    // ---- Building blocks ----
    private int px(float units) { return Math.round(units * grid.scale); }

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
        g.setStroke(Math.max(1, Math.round(grid.scale)), p.stroke);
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
        if (face == bold || face == figures) t.setLetterSpacing(size >= 44 ? -0.03f : size >= 24 ? -0.015f : 0f);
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
        boolean themeFade = root != null && wantLight() != p.light;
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
        p = new Palette(false); // Reference video always uses the deep indigo CarPlay look (no white panel).
        sheet = null;
        sheetName = null;
        root = new FrameLayout(this);
        root.setTag("");
        root.setBackgroundColor(p.bg);
        frame.setBackgroundColor(p.bg);

        // Ambient CarPlay aurora wallpaper synced to the car widget's scene cycle.
        auroraBg = new AuroraBg(this, false);
        root.addView(auroraBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Slim left dock (no bottom dock): clock, Map, Music, Bluetooth, Clock (idle), All apps / Close.
        FrameLayout dock = glassPanel(root, 14, 14, 104, 632, 28, p.glass);
        dockTime = text(dock, "--:--", 4, 18, 96, 36, 26, figures, p.ink, Gravity.CENTER);
        dockDate = text(dock, "", 4, 54, 96, 20, 12, medium, p.soft, Gravity.CENTER);

        dockSlot(dock, 92, "Map", R.drawable.ic_maps, this::openMaps);
        dockAppSlot(dock, 190, Apps.MUSIC, "Music", R.drawable.ic_music);
        dockAppSlot(dock, 288, Apps.BLUETOOTH, "Bluetooth", R.drawable.ic_bluetooth);
        dockSlot(dock, 386, "Clock", R.drawable.ic_clock, this::openClock);
        FrameLayout allBtn = button(dock, "All apps", 10, 528, 84, 84, () -> { if (sheet != null) closeSheet(); else openApps(); });
        appsIcon = icon(allBtn, R.drawable.ic_apps, 14, 8, 56, p.accent);
        appsText = text(allBtn, "All apps", 0, 66, 84, 18, 12, medium, p.soft, Gravity.CENTER);

        // Swipeable 2-page widget area.
        int pw = 1132, ph = 582;
        pager = put(root, new Pager(this, this::updateDots), 134, 14, pw, ph);
        FrameLayout page1 = new FrameLayout(this);
        FrameLayout page2 = new FrameLayout(this);
        pager.addView(page1);
        pager.addView(page2);

        // ================= PAGE 1 =================
        // 1. Navigation (largest widget) with static drawn roads, route & Work/Home chips.
        int nw = 638, nh = 308;
        FrameLayout nav = glassPanel(page1, 0, 0, nw, nh, 28, p.glass);
        put(nav, new MapArt(this, p.light), 0, 0, nw, nh);
        String maps = Apps.maps(this), mapsName = maps == null ? "your maps app" : Apps.name(this, maps);
        FrameLayout mapHit = button(nav, "Open " + mapsName, 0, 0, nw, nh - 102, this::openMaps);
        text(mapHit, "Map", 28, 22, nw - 130, 62, 50, figures, p.ink, Gravity.START);
        text(mapHit, "Open " + mapsName, 30, 84, nw - 140, 28, 20, medium, p.soft, Gravity.START);
        icon(mapHit, R.drawable.ic_maps, nw - 94, 24, 66, p.accent);
        autoText = null;
        if (Auto.on(this)) {
            FrameLayout autoChip = glassPanel(nav, 26, 126, 260, 56, 28, p.chip);
            FrameLayout ab = button(autoChip, autoName = Auto.name(this), 0, 0, 260, 56, this::tapAuto);
            ab.setOnLongClickListener(v -> { openAuto(); return true; });
            icon(ab, R.drawable.ic_auto, 12, 10, 36, p.accent);
            autoText = text(ab, autoName, 56, 8, 192, 40, 17, bold, p.ink, Gravity.START);
        }
        placeChip(nav, "Work", 24, nh - 96, 286, 76, true);
        placeChip(nav, "Home", 328, nh - 96, 286, 76, false);

        // 2. Music widget (dynamic album-art gradient, computed once per track).
        int mw = 478, mh = 308;
        FrameLayout music = put(page1, new FrameLayout(this), 654, 0, mw, mh);
        musicBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {p.light ? 0xFFE8EDFA : 0xFF3E2258, p.light ? 0xFFDDE7F8 : 0xFF1A1E36});
        musicBg.setCornerRadius(px(28));
        musicBg.setStroke(Math.max(1, Math.round(grid.scale)), p.stroke);
        music.setBackground(musicBg);
        music.setClipToOutline(true);

        FrameLayout now = button(music, "Open the music app", 0, 0, mw, 168, this::openPlayer);
        musicArt = new ImageView(this);
        musicArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable artBg = new GradientDrawable();
        artBg.setColor(p.light ? 0x33FFFFFF : 0x33FFFFFF);
        artBg.setCornerRadius(px(18));
        musicArt.setBackground(artBg);
        musicArt.setClipToOutline(true);
        musicArt.setImageResource(R.drawable.music_empty_art);
        put(now, musicArt, 24, 24, 120, 120);
        songEyebrow = text(now, "READY", 162, 34, mw - 186, 22, 13, bold, p.light ? p.soft : 0xBBFFFFFF, Gravity.START);
        songEyebrow.setLetterSpacing(0.08f);
        song = text(now, "", 162, 58, mw - 186, 40, 28, bold, p.ink, Gravity.START);
        songState = text(now, "", 162, 102, mw - 186, 28, 18, medium, p.soft, Gravity.START);

        FrameLayout prevBtn = button(music, "Previous song", 76, 188, 86, 86, () -> key(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        prev = icon(prevBtn, R.drawable.ic_prev, 13, 13, 60, p.ink);
        FrameLayout playWrap = put(music, new FrameLayout(this), (mw - 94) / 2, 184, 94, 94);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(p.light ? 0xFF14161F : 0xFFFFFFFF);
        playWrap.setBackground(circle);
        FrameLayout playBtn = button(playWrap, "Play or pause", 0, 0, 94, 94, () -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        play = new ImageView(this);
        play.setImageResource(R.drawable.ic_glyph_play);
        play.setImageTintList(ColorStateList.valueOf(p.light ? 0xFFFFFFFF : 0xFF14161F));
        play.setScaleType(ImageView.ScaleType.FIT_CENTER);
        put(playBtn, play, 28, 26, 40, 42);
        FrameLayout nextBtn = button(music, "Next song", mw - 162, 188, 86, 86, () -> key(KeyEvent.KEYCODE_MEDIA_NEXT));
        next = icon(nextBtn, R.drawable.ic_next, 13, 13, 60, p.ink);

        // 3. Car / Clock widget (full-bleed Nano scene, NO inner box, NO border, NO white panel).
        int cw = 796, ch = 258;
        FrameLayout car = put(page1, new FrameLayout(this), 0, 324, cw, ch);
        GradientDrawable carMask = new GradientDrawable();
        carMask.setColor(0xFF181B35);
        carMask.setCornerRadius(px(28));
        car.setBackground(carMask);
        car.setClipToOutline(true);
        gauge = put(car, new CarClock(this, p, figures, medium, CarArt.chosen(this)), 0, 0, cw, ch);
        gauge.setAurora(auroraBg);
        gauge.setAnimationEnabled(Store.prefs(this).getBoolean("car_anim", true));
        FrameLayout carTap = button(car, "Choose your car", 0, 0, 390, ch, this::openCar);
        carTap.setOnLongClickListener(v -> { toggleDemoBar(); return true; });
        FrameLayout level = button(car, "Fuel left", 398, 14, cw - 416, 130, () -> {
            if (!fuelLog) openCar(); else if (fuel.has("litres_left")) nearby(fuel.cng() ? "CNG station" : "fuel station"); else openFuel("refuel");
        });
        range = text(level, "", 0, 6, cw - 416, 84, 72, figures, Color.WHITE, Gravity.CENTER);
        rangeText = text(level, "", 0, 92, cw - 416, 30, 20, medium, 0xCCDFE4F5, Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            int chipW = 122, gap = 10, sx = 402 + i * (chipW + gap);
            FrameLayout chip = glassPanel(car, sx, 158, chipW, 78, 18, 0x38FFFFFF);
            stat[i] = text(chip, "", 4, 12, chipW - 8, 34, 24, figures, Color.WHITE, Gravity.CENTER);
            statText[i] = text(chip, "", 4, 46, chipW - 8, 22, 13, medium, 0xCCDFE4F5, Gravity.CENTER);
        }
        button(car, "Figures", 398, 154, cw - 416, 88, () -> { if (fuelLog) openFuel("dashboard"); });

        // 4. Mute widget (always reachable on Page 1).
        int mutw = 320, muth = 258;
        muteTile = glassPanel(page1, 812, 324, mutw, muth, 28, p.glass);
        FrameLayout m = button((ViewGroup) muteTile, "Mute", 0, 0, mutw, muth, this::mute);
        muteIcon = icon(m, R.drawable.ic_sound, (mutw - 76) / 2, 54, 76, p.ink);
        muteText = text(m, "Mute", 16, 148, mutw - 32, 48, 34, bold, p.ink, Gravity.CENTER);

        // ================= PAGE 2 =================
        // 1. Weather + AQI gradient widget (readable, category-colored AQI, zero truncation).
        int wxh = 376, wxw = 556;
        FrameLayout air = put(page2, new FrameLayout(this), 0, 0, wxw, wxh);
        wxBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {p.light ? 0xFF3E94FF : 0xFF1E56C5, p.light ? 0xFF1E6BE6 : 0xFF0E307A});
        wxBg.setCornerRadius(px(28));
        wxBg.setStroke(Math.max(1, Math.round(grid.scale)), p.stroke);
        air.setBackground(wxBg);
        air.setClipToOutline(true);
        aqiStripe = put(air, new View(this), 0, 0, 0, 0); // kept non-null for compatibility
        wxPanel = put(air, new View(this), 0, 0, 0, 0);

        wxIcon = icon(air, R.drawable.ic_cloud, 34, 46, 86, Color.WHITE);
        wxTop = 148;
        wxTitle = text(air, "", 32, 152, 224, 76, 62, figures, Color.WHITE, Gravity.START);
        wxText = text(air, "", 32, 236, 224, 74, 22, medium, 0xE6FFFFFF, Gravity.START);
        wxText.setSingleLine(false);
        wxText.setMaxLines(2);
        wxText.setGravity(Gravity.TOP | Gravity.START);

        View div = new View(this);
        div.setBackgroundColor(0x38FFFFFF);
        put(air, div, 278, 42, 2, wxh - 84);

        icon(air, R.drawable.ic_aqi, 308, 48, 56, Color.WHITE);
        text(air, "AQI", 376, 56, 150, 40, 26, bold, Color.WHITE, Gravity.START);
        aqi = text(air, "--", 308, 152, 222, 76, 62, figures, Color.WHITE, Gravity.START);
        aqiWord = text(air, "Not known", 308, 236, 222, 66, 21, medium, 0xE6FFFFFF, Gravity.START);
        aqiWord.setSingleLine(false);
        aqiWord.setMaxLines(2);
        aqiWord.setGravity(Gravity.TOP | Gravity.START);

        // Category-colored AQI bar.
        FrameLayout barBg = put(air, new FrameLayout(this), 308, 316, 210, 12);
        GradientDrawable barTrack = new GradientDrawable();
        barTrack.setColor(0x40FFFFFF);
        barTrack.setCornerRadius(px(6));
        barBg.setBackground(barTrack);
        aqiBar = put(barBg, new View(this), 0, 0, 210, 12);
        aqiBarFill = new GradientDrawable();
        aqiBarFill.setColor(0xFF34C759);
        aqiBarFill.setCornerRadius(px(6));
        aqiBar.setBackground(aqiBarFill);

        weatherTile = button(air, "Weather", 0, 0, wxw, wxh, this::openWeather);

        // 2. Parking timer & Fuel station cards (existing context rows 0 & 1).
        for (int i = 0; i < 2; i++) {
            int n = i;
            FrameLayout rc = glassPanel(page2, 572, i * 196, 560, 180, 28, p.glass);
            FrameLayout r = button(rc, "", 0, 0, 560, 180, () -> tapRow(n));
            rowTitle[i] = text(r, "", 32, 46, 390, 48, 34, bold, p.ink, Gravity.START);
            rowText[i] = text(r, "", 32, 98, 390, 34, 21, medium, p.soft, Gravity.START);
            rowIcon[i] = icon(r, R.drawable.ic_pump, 452, 50, 76, p.accent);
        }

        // 3. Remaining shortcuts card (Videos, Radio/Fuel log, Dark/Light, Settings, Mute quick pill).
        FrameLayout sc = glassPanel(page2, 0, 392, pw, 190, 28, p.glass);
        int sw = pw / 5;
        pageAppShortcut(sc, 0, sw, Apps.VIDEOS, "Videos", R.drawable.ic_video);
        pageAppShortcut(sc, 1, sw, Apps.THIRD, fuelLog ? "Fuel log" : "Radio", fuelLog ? R.drawable.ic_pump : R.drawable.ic_radio);
        pageShortcut(sc, 2, sw, p.light ? "Dark" : "Light", p.light ? R.drawable.ic_moon : R.drawable.ic_sun, () -> {
            Store.prefs(this).edit().putBoolean("light", !p.light).apply();
            rebuild();
        });
        pageShortcut(sc, 3, sw, "Settings", R.drawable.ic_settings, () -> { Install.newest = false; openSettings(); });
        muteTile2 = button(sc, "Mute", 4 * sw, 0, sw, 190, this::mute);
        GradientDrawable m2bg = new GradientDrawable();
        m2bg.setColor(Color.TRANSPARENT);
        m2bg.setCornerRadius(px(28));
        muteTile2.setBackground(m2bg);
        muteIcon2 = icon((ViewGroup) muteTile2, R.drawable.ic_sound, (sw - 68) / 2, 40, 68, p.ink);
        muteText2 = text((ViewGroup) muteTile2, "Mute", 8, 120, sw - 16, 36, 22, bold, p.ink, Gravity.CENTER);

        // Centered tappable page indicator dots (● ○).
        FrameLayout dotWrap = button(root, "Switch page", 134 + (pw - 140) / 2, 598, 140, 48,
                () -> pager.goTo(pager.page() == 0 ? 1 : 0, true));
        pageDots[0] = new View(this);
        pageDots[1] = new View(this);
        put(dotWrap, pageDots[0], 34, 19, 32, 10);
        put(dotWrap, pageDots[1], 74, 19, 12, 10);
        updateDots(pager.page());

        frame.removeAllViews();
        frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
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
        showMute();
        showAuto();
    }

    private FrameLayout glassPanel(ViewGroup in, int x, int y, int w, int h, int radius, int color) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        g.setStroke(Math.max(1, Math.round(grid.scale)), p.stroke);
        f.setBackground(g);
        f.setClipToOutline(true);
        return put(in, f, x, y, w, h);
    }

    private void dockSlot(ViewGroup in, int y, String name, int iconRes, Runnable tap) {
        FrameLayout b = button(in, name, 10, y, 84, 84, tap);
        icon(b, iconRes, 14, 8, 56, p.accent);
        text(b, name, 0, 66, 84, 18, 12, medium, p.soft, Gravity.CENTER);
    }

    private void dockAppSlot(ViewGroup in, int y, int slot, String name, int iconRes) {
        String chosen = Store.prefs(this).getString("button " + slot, null), label = name;
        Drawable own = null;
        if (chosen != null && chosen.equals(Apps.button(this, slot))) {
            try {
                android.content.pm.ActivityInfo a = getPackageManager().getActivityInfo(ComponentName.unflattenFromString(chosen), 0);
                label = a.loadLabel(getPackageManager()).toString();
                own = a.loadIcon(getPackageManager());
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        FrameLayout b = button(in, label, 10, y, 84, 84, () -> openButton(slot, name));
        ImageView i = icon(b, iconRes, 14, 8, 56, p.accent);
        if (own != null) { i.setImageTintList(null); i.setImageBitmap(squircleIcon(own, px(56))); }
        text(b, label, 0, 66, 84, 18, 12, medium, p.soft, Gravity.CENTER);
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
                label = a.loadLabel(getPackageManager()).toString();
                own = a.loadIcon(getPackageManager());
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
        android.graphics.Paint rim = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(android.graphics.Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, s * 0.018f));
        rim.setColor(0x2EFFFFFF);
        c.drawPath(path, rim);
        return bm;
    }

    private void placeChip(ViewGroup in, String name, int x, int y, int w, int h, boolean primary) {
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
    }

    private void updateDots(int current) {
        for (int i = 0; i < 2; i++) {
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
                label = a.loadLabel(getPackageManager()).toString();
                own = a.loadIcon(getPackageManager());
            } catch (PackageManager.NameNotFoundException e) { /* Removed since: the usual app takes over. */ }
        }
        ImageView i = shortcut(in, n, label, icon, () -> openButton(slot, name));
        if (own != null) { i.setImageTintList(null); i.setImageDrawable(own); }
        ((View) i.getParent()).setOnLongClickListener(v -> { chooseButton(slot, name); return true; });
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

    private void showCar() {
        if (root == null) return;
        Logic.Trip t = DriveService.trip;
        boolean drive = t.mode == Logic.Trip.DRIVE;
        int limit = Store.prefs(this).getInt("limit", 0);
        double v = Logic.dist(DriveService.kmh), kmpl = fuelLog ? fuel.kmpl() : 0, since = 0;
        boolean over = limit > 0 && v > limit;
            gauge.speed(v < 0 ? "--" : String.valueOf(Math.round(v)), v < 0 ? "no GPS signal" : over ? Logic.speedUnit() + ", limit " + limit : Logic.speedUnit(), over, DriveService.kmh);
        gauge.driving(drive, visible);
        String tripKm = figure(Logic.dist(t.km), 1) + " " + Logic.distUnit(), minutes = t.minutes() + " min";
        boolean clockOk = Store.clockSet(this);
        java.time.ZonedDateTime nowDt = java.time.Instant.ofEpochMilli(Store.now()).atZone(java.time.ZoneId.systemDefault());
        if (gauge != null && clockOk) gauge.updateTimeScene(nowDt);
        if (dockTime != null) {
            set(dockTime, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern(Logic.h24 ? "HH:mm" : "h:mm", Locale.ROOT)) : "--:--");
            set(dockDate, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)) : "");
        }

        if (fuelLog) {
            since = fuel.has("as_of") ? DriveService.log(this).since(fuel.time("as_of")) : 0;
            double litres = fuel.litres(since);
            boolean cng = fuel.cng();
            boolean known = !Double.isNaN(litres);
            double km = known ? litres * kmpl : 0;
            boolean low = known && (kmpl > 0 ? km < 60 : litres < (cng ? 2 : 5));
            set(range, !known ? "--" : kmpl > 0 ? Math.round(Logic.dist(km)) + " " + Logic.distUnit() : Math.round(Logic.volume(litres, cng)) + " " + Logic.volumeUnit(cng));
            range.setTextColor(low ? p.warn : p.ink);
            set(rangeText, !known ? "Tap to add a refuel" : low ? (cng ? "Low CNG" : "Low fuel") + ", tap to find a station" : (fuel.num("litres_known") == 0 ? "or more of " : "of ") + (cng ? "CNG left" : "fuel left"));
            if (t.mode != Logic.Trip.READY) {
                stats(tripKm, "this trip", minutes, "time", kmpl > 0 ? figure(Logic.volume(t.km / kmpl, cng), 1) + " " + Logic.volumeUnit(cng) : "--", cng ? "CNG used" : "fuel used");
            } else {
                boolean service = fuel.has("service_km_left");
                double left = fuel.num("service_km_left") - since;
                stats(kmpl > 0 ? figure(Logic.economy(kmpl, cng), 1) : "--", Logic.economyUnit(cng),
                    fuel.has("month_fuel") ? Logic.money(fuel.text("currency"), fuel.num("month_fuel")) : "--", "this month",
                    service ? Math.abs(Math.round(Logic.dist(left))) + " " + Logic.distUnit() : "--", service && left < 0 ? "service late" : "to service");
            }
        } else {
            range.setTextColor(p.ink);
            set(range, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern(Logic.h24 ? "HH:mm" : "h:mm", Locale.ROOT)) : "--:--");
            set(rangeText, clockOk ? nowDt.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)) : "Waiting for the time");
            long midnight = nowDt.toLocalDate().atStartOfDay(nowDt.getZone()).toInstant().toEpochMilli();
            Logic.DriveLog log = DriveService.log(this);
            String week = Math.round(Logic.dist(log.since(midnight - 6 * 86400000L))) + " " + Logic.distUnit();
            if (t.mode != Logic.Trip.READY) stats(tripKm, "this trip", minutes, "time", week, "last 7 days");
            else stats(Math.round(Logic.dist(log.since(midnight))) + " " + Logic.distUnit(), "today", week, "last 7 days", Math.round(Logic.dist(log.total)) + " " + Logic.distUnit(), "since installed");
        }

        long timer = Store.prefs(this).getLong("parked", 0);
        if (drive && timer != 0) { Store.prefs(this).edit().remove("parked").apply(); timer = 0; }
        if (drive) {
            row(0, "Fuel station", "Nearest on the map", R.drawable.ic_pump, false);
            row(1, "Parking", "Nearest on the map", R.drawable.ic_park, false);
            return;
        }
        if (timer != 0) {
            long gone = Store.now() - timer;
            row(0, gone < 0 ? "Parked" : "Parked " + Logic.timer(gone), "Tap to stop", R.drawable.ic_clock, false);
        } else if (t.mode == Logic.Trip.PARKED || !fuelLog) {
            row(0, "Parking timer", "Tap to start", R.drawable.ic_clock, false);
        } else {
            long zone = TimeZone.getDefault().getOffset(Store.now());
            String ago = fuel.has("last_fill") && Store.clockSet(this) ? Logic.ago(Store.now() + zone, fuel.time("last_fill") + zone) : "";
            row(0, "Log fuel", ago.isEmpty() ? "Add a refuel" : "Last filled " + ago, R.drawable.ic_pump, false);
        }
        String service = fuel.text("service_status"), paper = fuel.text("doc_status");
        if (!fuelLog) {
            row(1, "Fuel station", "Nearest on the map", R.drawable.ic_pump, false);
        } else if (!paper.isEmpty() && (!paper.equals("OK") || service.isEmpty() || service.equals("OK"))) {
            row(1, fuel.text("doc_title"), Logic.expiry((long) fuel.num("doc_days_left")), R.drawable.ic_paper, !paper.equals("OK"));
        } else if (!service.isEmpty()) {
            row(1, fuel.text("service_title"), service.equals("OVERDUE") ? "Overdue" : service.equals("DUE_SOON") ? "Due soon" : "Not due yet", R.drawable.ic_car, !service.equals("OK"));
        } else {
            row(1, "Papers and service", "Add the dates in Fuel log", R.drawable.ic_paper, false);
        }
    }

    private void stats(String... s) {
        for (int i = 0; i < 3; i++) {
            if (!TextUtils.equals(stat[i].getText(), s[i * 2])) {
                stat[i].setText(s[i * 2]);
                stat[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, px(s[i * 2].length() > 8 ? 28 : 36)); // Large amounts of money.
            }
            set(statText[i], s[i * 2 + 1]);
        }
    }

    private void row(int n, String title, String sub, int icon, boolean warn) {
        if (!TextUtils.equals(rowTitle[n].getText(), title)) {
            rowTitle[n].setText(title);
            rowIcon[n].setImageResource(icon);
            ((View) rowTitle[n].getParent()).setContentDescription(title + ", " + sub);
        }
        set(rowText[n], sub);
        rowText[n].setTextColor(warn ? p.warn : p.soft);
    }

    private void tapRow(int n) {
        boolean drive = DriveService.trip.mode == Logic.Trip.DRIVE;
        if (drive || n == 1 && !fuelLog) { nearby(drive && n == 1 ? "parking" : "fuel station"); return; }
        if (n == 1) { openFuel("reminders"); return; }
        if (Store.prefs(this).getLong("parked", 0) != 0) Store.prefs(this).edit().remove("parked").apply();
        else if (DriveService.trip.mode == Logic.Trip.PARKED || !fuelLog) Store.prefs(this).edit().putLong("parked", Store.now()).apply();
        else { openFuel("refuel"); return; }
        showCar();
    }

    private int drawable(String icon) { return getResources().getIdentifier("ic_" + icon, "drawable", getPackageName()); }

    private void showWeather() {
        if (root == null) return;
        Weather w = weather;
        long age = w == null ? Long.MAX_VALUE : Math.max(0, Store.now() - w.at);
        if (w == null || age > 2 * 3600000L || !Store.clockSet(this)) w = null;
        boolean known = w != null && w.aqi > 0, alert = w != null && w.sky.alert != null && age < 3600000L, old = w != null && age > 30 * 60000L;
        int band = known ? Logic.band(w.aqi, w.india ? Logic.AQI_TOP : Logic.US_TOP) : 0;
        String word = known ? (w.india ? Logic.AQI_WORD : Logic.US_WORD)[band] : "Not known";
        word = word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);

        int[] bgColors = alert
                ? new int[] {0xFFFF9F0A, 0xFFC75E00}
                : p.light
                ? new int[] {0xFF3E94FF, 0xFF1A5FD9}
                : new int[] {0xFF1E56C5, 0xFF0C2A6E};
        wxBg.setColors(bgColors);

        set(aqi, known ? String.valueOf(w.aqi) : "--");
        set(aqiWord, word);
        int barColor = known ? Logic.AQI_COLOUR[band] : 0x80FFFFFF;
        aqiBarFill.setColor(barColor);
        int fillW = known ? Math.max(24, Math.min(210, Math.round(210f * (band + 1) / 6f))) : 36;
        aqiBar.getLayoutParams().width = px(fillW);
        aqiBar.requestLayout();

        boolean small = w == null || alert;
        wxTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(small ? 36 : 62));
        wxTitle.setText(w == null ? "Weather" : alert ? w.sky.alert : Logic.deg(w.temp));
        wxText.setText(w == null ? (fetching ? "Loading..." : !located() && !Store.prefs(this).contains("lat") ? "Needs location" : "Offline") : old && !alert ? age / 60000 + " min ago" : w.sky.alert != null && !alert ? "" : w.sky.text);
        wxIcon.setImageResource(drawable(w == null ? "offline" : w.sky.icon));
        weatherTile.setContentDescription((known ? "Air quality " + w.aqi + ", " + word : "Air quality not known") + ". " + wxTitle.getText() + ", " + wxText.getText());
    }

    private void showMedia() {
        if (root == null) return;
        MediaController m = media.allowed ? media.current() : null;
        boolean on = m != null ? Media.playing(m) : !media.allowed && getSystemService(AudioManager.class).isMusicActive();
        String key = "";
        if (!media.allowed) {
            set(songEyebrow, "PERMISSION NEEDED");
            set(song, "Show song names");
            set(songState, "Tap to allow access");
            musicArt.setImageResource(R.drawable.music_empty_art);
        } else if (m == null) {
            set(songEyebrow, "READY");
            set(song, "Nothing playing");
            set(songState, media.lastApp().isEmpty() ? "Play music in any app" : "Tap play for " + Apps.name(this, media.lastApp()));
            musicArt.setImageResource(R.drawable.music_empty_art);
        } else {
            String title = Media.title(m), artist = Media.artist(m), app = Apps.name(this, m.getPackageName());
            key = m.getPackageName() + ":" + (title == null ? "" : title);
            set(songEyebrow, muted ? "MUTED" : on ? "NOW PLAYING" : "PAUSED");
            set(song, title == null ? app : title);
            set(songState, (artist != null && !artist.isEmpty() ? artist + " \u2022 " : "") + app);
            Bitmap art = Media.art(m);
            if (art != null) musicArt.setImageBitmap(art); else musicArt.setImageResource(R.drawable.music_empty_art);
            if (!key.equals(lastArtKey)) {
                lastArtKey = key;
                lastArtColor = art != null ? sampleColor(art, p.light ? 0xFF3A7BD5 : 0xFF5A2E82) : (p.light ? 0xFF3A7BD5 : 0xFF5A2E82);
            }
        }
        int topCol = key.isEmpty() ? (p.light ? 0xFFE8EDFA : 0xFF3C225A) : blend(lastArtColor, p.light ? 0xFFFFFFFF : 0xFF000000, p.light ? 0.55f : 0.20f);
        int botCol = key.isEmpty() ? (p.light ? 0xFFDDE7F8 : 0xFF191D36) : blend(lastArtColor, p.light ? 0xFFEAF0FA : 0xFF111322, p.light ? 0.72f : 0.68f);
        musicBg.setColors(new int[] {topCol, botCol});
        play.setImageResource(on && !muted ? R.drawable.ic_glyph_pause : R.drawable.ic_glyph_play);
        prev.setAlpha(!media.allowed || Media.can(m, PlaybackState.ACTION_SKIP_TO_PREVIOUS) ? 1f : 0.35f);
        next.setAlpha(!media.allowed || Media.can(m, PlaybackState.ACTION_SKIP_TO_NEXT) ? 1f : 0.35f);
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
            ((GradientDrawable) muteTile2.getBackground()).setColor(muted ? p.alert : Color.TRANSPARENT);
            muteText2.setTextColor(ink);
            set(muteText2, muted ? "Unmute" : "Mute");
            muteIcon2.setImageResource(muted ? R.drawable.ic_muted : R.drawable.ic_sound);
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
        if (updateValue != null && "Settings".equals(sheetName)) set(updateValue, updateValue());
        if (autoText != null) set(autoText, ours && Install.percent(Auto.APP) >= 0 ? "Loading " + Install.percent + "%" : Auto.open(this) == null ? Install.running(this, Auto.APP) ? "Installing" : "Tap to set up" : ours && Auto.live ? "Phone connected" : "Tap to open");
    }

    private void tapAuto() {
        Intent i = Auto.open(this);
        if (Auto.live && Auto.app(this).equals(Auto.APP) && go(Auto.screen()) || i != null && go(i)) { if (muted) say("The sound is still muted"); } else openAuto();
    }

    private String autoValue() {
        return Install.percent(Auto.APP) >= 0 ? Install.percent + "%" : !Apps.installed(this, Auto.APP) ? Install.running(this, Auto.APP) ? "Installing" : "Install" : Auto.app(this).equals(Auto.APP) ? "Open" : "Use this";
    }

    private String updateValue() {
        int n = Install.percent(getPackageName());
        return n == 0 ? "Checking" : n > 0 ? n + "%" : Install.running(this, getPackageName()) ? "Installing" : Install.newest ? "Up to date" : "Update";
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
        if (!media.allowed) {
            allowSongs();
            return;
        }
        MediaController m = media.current();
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
            Location l = null;
            try { l = getSystemService(LocationManager.class).getLastKnownLocation(LocationManager.GPS_PROVIDER); } catch (RuntimeException e) { /* Handled below. */ }
            if (l == null || SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos() > 60_000_000_000L) say(located() ? "No GPS signal here. Try again outside" : "Allow location in Settings first");
            else savePlace(name, String.format(Locale.ROOT, "%.6f,%.6f", l.getLatitude(), l.getLongitude()));
        });
        choice(s, 240, "Use my maps app", "Searches for the place you saved there as " + name, R.drawable.ic_maps, () -> savePlace(name, name));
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
        sheetName = name;
        int w = grid.at[Logic.SHEET][2];
        sheet = panel(Logic.SHEET);
        sheet.setClickable(true);
        text(sheet, name, 32, 12, name.equals("All apps") ? 290 : w - 150, 72, 52, figures, p.ink, Gravity.START);
        icon(button(sheet, "Close", w - 100, 0, 100, 96, this::closeSheet), R.drawable.ic_close, 29, 27, 42, p.accent);
        line(sheet, w - 102, 0, 2, 96);
        line(sheet, 0, 96, w, 2);
        if (!again) {
            sheet.setAlpha(0);
            sheet.setTranslationY(px(40));
            sheet.animate().alpha(1).translationY(0).setDuration(300).setInterpolator(new PathInterpolator(.3f, .7f, .25f, 1)).withLayer();
        }
        appsText.setText("Close");
        appsIcon.setImageResource(R.drawable.ic_close);
        return sheet;
    }

    private void closeSheet() {
        if (sheet == null) return;
        FrameLayout s = sheet;
        Store.prefs(this).edit().putBoolean("set up", true).apply(); // Settings is the first page until then, so it has been seen.
        sheet = null;
        sheetName = null;
        s.animate().alpha(0).translationY(px(40)).setDuration(200).withLayer().withEndAction(() -> { if (s.getParent() != null) ((ViewGroup) s.getParent()).removeView(s); });
        appsText.setText("All apps");
        appsIcon.setImageResource(R.drawable.ic_apps);
    }

    private void openWeather() {
        if (weather == null || Store.now() - weather.at > 2 * 3600000L) {
            nextWeather = 0;
            say(place() == null ? "Allow location in Settings to see the weather here" : "Needs internet. Trying again");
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
        int all = Math.round((frame.getWidth() - frame.getPaddingLeft() - frame.getPaddingRight()) / grid.scale), high = Math.round((frame.getHeight() - frame.getPaddingTop() - frame.getPaddingBottom()) / grid.scale);
        int w = 800, h = 376, way = Home.way(this);
        FrameLayout card = panel(offer, (all - w) / 2, (high - h) / 2, w, h);
        text(card, "Make Car OS your home screen?", 40, 32, w - 80, 60, 40, figures, p.ink, Gravity.START);
        text(card, "It then opens by itself when the display starts.", 40, 104, w - 80, 34, 26, medium, p.soft, Gravity.START);
        text(card, "Your old home screen stays on the display.", 40, 142, w - 80, 34, 26, medium, p.soft, Gravity.START);
        text(card, way == Home.QUESTION ? "Next, tap Car OS, then Set as default." : way == Home.LIST ? "Next, tap Car OS, then Always." : "Next, choose Car OS in the display's settings.", 40, 196, w - 80, 36, 28, bold, p.accent, Gravity.START);
        FrameLayout yes = panel(card, 40, 260, 460, 84), no = panel(card, 516, 260, w - 556, 84);
        ((GradientDrawable) yes.getBackground()).setColor(p.accent);
        ((GradientDrawable) no.getBackground()).setColor(p.line);
        text(button(yes, "Yes, use Car OS", 0, 0, 460, 84, () -> {
            closeOffer();
            asked = SystemClock.elapsedRealtime();
            if (!Home.ask(this, HOME)) say(NO_PAGE);
        }), "Yes, use Car OS", 0, 0, 460, 84, 32, bold, p.panel, Gravity.CENTER);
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
        cpBg.setStroke(Math.max(1, Math.round(grid.scale)), 0x26FFFFFF);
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
        GradientDrawable cabg = new GradientDrawable();
        cabg.setColor(0xFF28282B);
        cabg.setCornerRadius(px(12));
        clockArt.setBackground(cabg);
        clockArt.setClipToOutline(true);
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
            if (art != null) clockArt.setImageBitmap(art); else clockArt.setImageResource(R.drawable.music_empty_art);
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

    private void openSettings() {
        ScrollView old = sheet == null || !"Settings".equals(sheetName) ? null : sheet.findViewWithTag("list");
        int at = old == null ? 0 : old.getScrollY();
        FrameLayout s = openSheet("Settings"), list = new FrameLayout(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setTag("list");
        scroll.addView(list);
        settingY = 0;
        setting(list, "Location", "For speed, distance and local weather", located() ? "On" : "Allow", () -> {
            asked = SystemClock.elapsedRealtime();
            if (!located()) requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION);
        });
        setting(list, "Song names", "Needs notification access. No notification is read", media.allowed ? "On" : "Allow", this::allowSongs);
        boolean isHome = Home.on(this);
        setting(list, "Home screen", "Open Car OS when the display starts", isHome ? "On" : "Choose", () -> { if (!isHome) offerHome(); else if (!Home.page(this)) say(NO_PAGE); });
        setting(list, Auto.NAME, "Maps, music and calls from an Android phone", Auto.on(this) ? "On" : "Set up", this::openAuto);
        int shape = Store.prefs(this).getInt("car shape", 0);
        setting(list, "Your car", "Shape and colour, or your own picture", shape < 0 ? "Your picture" : CarArt.COLOUR[Store.prefs(this).getInt("car colour", 1)] + " " + CarArt.SHAPE[shape].toLowerCase(Locale.ROOT).replace("suv", "SUV"), this::openCar);
        setting(list, "Units", "Fuel log itself always uses km, litres and kg", Logic.UNITS[Logic.units], () -> {
            Logic.units = (Logic.units + 1) % Logic.UNITS.length;
            Store.prefs(this).edit().putInt("units", Logic.units).remove("limit").apply();
            weather = Weather.saved(this);
            rebuild();
        });
        int limit = Store.prefs(this).getInt("limit", 0);
        setting(list, "Speed warning", "The speed turns red above this", limit == 0 ? "Off" : limit + " " + Logic.speedUnit(), () -> {
            int i = 0;
            while (i < LIMITS.length - 1 && LIMITS[i] != limit) i++;
            Store.prefs(this).edit().putInt("limit", LIMITS[(i + 1) % LIMITS.length]).apply();
            openSettings();
        });
        String maps = Apps.maps(this);
        setting(list, "Maps app", "Used by Map, Work, Home and nearby places", maps == null ? "Choose" : Apps.name(this, maps), () -> openPicker("Maps app", a -> {
            Store.prefs(this).edit().putString("maps", Apps.pkg(a.id)).apply();
            build();
            fitTag();
            openSettings();
        }));
        setting(list, "Welcome voice", "Plays once when the car starts", new String[] {"Off", "Spoken", "Your recording"}[Welcome.choice(this)], this::openVoice);
        boolean carAnim = Store.prefs(this).getBoolean("car_anim", true);
        setting(list, "Car animation", "Driving motion inside the car widget", carAnim ? "On" : "Off", () -> {
            boolean next = !carAnim;
            Store.prefs(this).edit().putBoolean("car_anim", next).apply();
            if (gauge != null) gauge.setAnimationEnabled(next);
            openSettings();
        });
        int idleMin = Store.prefs(this).getInt("idle_min", 2);
        setting(list, "Idle clock", "Show pure black clock after no touch", idleMin == 0 ? "Off" : idleMin + " min", () -> {
            int idx = 0;
            while (idx < IDLE_OPTS.length - 1 && IDLE_OPTS[idx] != idleMin) idx++;
            Store.prefs(this).edit().putInt("idle_min", IDLE_OPTS[(idx + 1) % IDLE_OPTS.length]).apply();
            openSettings();
        });
        updateValue = setting(list, "Update Car OS", "Version " + Install.version(this) + ". Gets the newest from GitHub", updateValue(), () -> Install.start(this, getPackageName()));
        setting(list, "About and privacy", "What leaves this display, and credits", "Open", this::openAbout);
        list.setMinimumHeight(px(settingY));
        put(s, scroll, 0, 98, grid.at[Logic.SHEET][2], grid.at[Logic.SHEET][3] - 98);
        if (at > 0) scroll.post(() -> scroll.scrollTo(0, at));
    }

    private void fitTag() { root.setTag((frame.getWidth() - frame.getPaddingLeft() - frame.getPaddingRight()) + "x" + (frame.getHeight() - frame.getPaddingTop() - frame.getPaddingBottom())); }

    /** Returns the word on the right. */
    private TextView setting(FrameLayout in, String title, String sub, String value, Runnable tap) {
        int w = grid.at[Logic.SHEET][2], y = settingY;
        FrameLayout b = button(in, title + ", " + value, 0, y, w, 104, tap);
        text(b, title, 32, 18, w - 370, 36, 30, bold, p.ink, Gravity.START);
        text(b, sub, 32, 56, w - 370, 28, 21, medium, p.soft, Gravity.START);
        TextView v = text(b, value, w - 332, 0, 300, 104, 26, bold, value.equals("On") ? p.soft : p.accent, Gravity.END);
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
            float k = grid.scale;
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
            "Car OS has no account, no ads and no tracking. Your trips, places and settings stay on this display.",
            "For weather, your position to about 1 km goes to Open-Meteo.com.",
            "Work, Home and nearby places open in your maps app, which then knows where you go.",
            "Only Update and Install contact GitHub, when you tap them.",
            "Notification access is used only to see which song is playing.",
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
        demoBar = glassPanel(root, 134, 594, 1132, 54, 18, 0xEC101324);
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
            gauge.setSceneOverride(-1);
        }
    }
}
