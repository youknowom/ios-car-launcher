package app.caros.music;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Music library and playback interface optimized for 1024x600 and 1 GB RAM. */
public class MusicHubActivity extends Activity implements MusicService.Listener {
    private static final int BG = 0xFF121212, RAIL = 0xFF000000, CARD = 0xFF1E1E1E,
            CARD_HI = 0xFF282828, BAR = 0xFF181818, GREEN = 0xFF1ED760,
            WHITE = 0xFFFFFFFF, SOFT = 0xFFB3B3B3, MUTED = 0xFF727272;
    private static final int TAB_HOME = 0, TAB_SEARCH = 1, TAB_LIB = 2;
    private static final int LIB_SONGS = 0, LIB_ALBUMS = 1, LIB_FOLDERS = 2, LIB_PLAYLISTS = 3;
    private static final int REQ_AUDIO = 10;

    private static final String PKG_SPOTIFY = "com.spotify.music";
    private static final String PKG_YT_MUSIC = "com.google.android.apps.youtube.music";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private Typeface tfBold, tfMed;
    private MusicService svc;
    private String pendingVoiceQuery;
    private boolean libraryReady;
    private android.os.ResultReceiver voiceResult;
    private boolean bound;

    private List<Library.Song> allSongs = new ArrayList<>();
    private int tab = TAB_HOME, libTab = LIB_SONGS;
    private Library.Group openGroup;
    private String searchQuery = "";
    private boolean queueOpen, seeking;

    private FrameLayout root, content, nowPlaying;
    private final LinearLayout[] navItems = new LinearLayout[3];
    private final ImageView[] navIcons = new ImageView[3];
    private final TextView[] navLabels = new TextView[3];

    // Mini-player widgets
    private ImageView miniArt, miniPlay;
    private TextView miniTitle, miniArtist;
    private ProgressBar miniProg;

    // Now-playing widgets
    private GradientDrawable npBg;
    private ImageView npArt, npPlay, npShuffle, npRepeat, npFav, npQueueBtn;
    private TextView npSource, npTitle, npArtist, npPos, npDur;
    private SeekBar npSeek;
    private LinearLayout npRightInfo, npQueuePanel, npQueueList;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            svc = ((MusicService.LocalBinder) b).get();
            svc.setListener(MusicHubActivity.this);
            bound = true;
            refreshPlayback();
            playVoiceQuery();
        }
        @Override public void onServiceDisconnected(ComponentName n) {
            bound = false;
            svc = null;
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (svc != null && svc.isPlaying() && !seeking) updateProgress();
            main.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        tfBold = loadFont("inter_semibold.ttf", true);
        tfMed = loadFont("inter_medium.ttf", false);

        Intent s = new Intent(this, MusicService.class);
        bindService(s, conn, Context.BIND_AUTO_CREATE);

        buildShell();
        readVoiceIntent(getIntent());
        checkPermissionAndScan();
        main.post(ticker);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        readVoiceIntent(i);
        playVoiceQuery();
    }

    private void readVoiceIntent(Intent i) {
        if ("android.media.action.MEDIA_PLAY_FROM_SEARCH".equals(i.getAction())) {
            String q = i.getStringExtra("query");
            pendingVoiceQuery = q == null ? "" : q.trim();
            voiceResult = i.getParcelableExtra("sarthi_result");
        }
    }

    private void playVoiceQuery() {
        if (pendingVoiceQuery == null || svc == null || !libraryReady) return;
        String q = pendingVoiceQuery.toLowerCase(Locale.ROOT).replace('_', ' ');
        pendingVoiceQuery = null;
        List<Library.Song> hits = new ArrayList<>();
        for (Library.Song song : allSongs) {
            String label = (song.title + " " + song.artist + " " + song.album).toLowerCase(Locale.ROOT).replace('_', ' ');
            if (q.isEmpty() || label.contains(q)) hits.add(song);
        }
        if (hits.isEmpty()) {
            if (voiceResult != null) { voiceResult.send(0, null); voiceResult = null; }
            android.widget.Toast.makeText(this, "No matching local songs", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        svc.playQueue(hits, 0, "Voice search");
        android.os.ResultReceiver result = voiceResult; voiceResult = null;
        if (result != null) main.postDelayed(new Runnable() {
            int attempts;
            @Override public void run() {
                if (svc != null && svc.isPlaying()) result.send(1, null);
                else if (++attempts >= 25 || svc == null) result.send(0, null);
                else main.postDelayed(this, 200);
            }
        }, 200);
    }

    @Override protected void onDestroy() {
        main.removeCallbacks(ticker);
        if (svc != null) svc.setListener(null);
        if (bound) { unbindService(conn); bound = false; }
        bg.shutdown();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (nowPlaying != null && nowPlaying.getVisibility() == View.VISIBLE) {
            if (queueOpen) toggleQueue(false); else hideNowPlaying();
        } else if (tab == TAB_LIB && openGroup != null) {
            openGroup = null;
            renderTab();
        } else if (tab != TAB_HOME) {
            selectTab(TAB_HOME);
        } else {
            super.onBackPressed();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_AUDIO) scanLibrary();
    }

    @Override public void onPlaybackChanged() {
        refreshPlayback();
        if (tab == TAB_LIB || tab == TAB_SEARCH) renderTab();
        if (queueOpen) populateQueue();
    }

    private Typeface loadFont(String file, boolean bold) {
        try { return Typeface.createFromAsset(getAssets(), file); }
        catch (RuntimeException e) { return Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL); }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void checkPermissionAndScan() {
        String perm = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {perm}, REQ_AUDIO);
        } else scanLibrary();
    }

    private void scanLibrary() {
        bg.execute(() -> {
            List<Library.Song> found = Library.scan(getApplicationContext());
            main.post(() -> {
                allSongs = found;
                libraryReady = true;
                renderTab();
                refreshPlayback();
                playVoiceQuery();
            });
        });
    }

    // ---- Shell: Left Rail + Content + Bottom Mini-Player + Now Playing overlay ----
    private void buildShell() {
        root = new FrameLayout(this);
        root.setBackgroundColor(RAIL);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });

        LinearLayout vertical = new LinearLayout(this);
        vertical.setOrientation(LinearLayout.VERTICAL);
        root.addView(vertical, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Main horizontal split: Left Rail + Content
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        vertical.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        body.addView(buildLeftRail(), new LinearLayout.LayoutParams(dp(164), ViewGroup.LayoutParams.MATCH_PARENT));

        content = new FrameLayout(this);
        content.setBackgroundColor(BG);
        body.addView(content, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // Bottom Mini-Player Bar
        vertical.addView(buildMiniPlayer(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72)));

        // Now Playing full-screen overlay
        nowPlaying = buildNowPlaying();
        nowPlaying.setVisibility(View.GONE);
        root.addView(nowPlaying, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        selectTab(TAB_HOME);
    }

    private View buildLeftRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setBackgroundColor(RAIL);
        rail.setPadding(dp(12), dp(20), dp(12), dp(16));

        // Brand mark (original emerald bars icon)
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(dp(6), 0, 0, dp(30));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_app);
        brand.addView(logo, new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView bt = label("Music", 19, tfBold, WHITE);
        bt.setPadding(dp(8), 0, 0, 0);
        brand.addView(bt);
        rail.addView(brand);

        String[] names = {"Home", "Search", "Your Library"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_library};
        for (int i = 0; i < 3; i++) {
            int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(10), dp(12), dp(10), dp(12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            item.addView(iv, new LinearLayout.LayoutParams(dp(20), dp(20)));
            TextView tv = label(names[i], 15, tfBold, SOFT);
            tv.setPadding(dp(10), 0, 0, 0);
            item.addView(tv);
            pressable(item, () -> selectTab(idx));
            navItems[i] = item;
            navIcons[i] = iv;
            navLabels[i] = tv;
            rail.addView(item, lp);
        }
        return rail;
    }

    private void selectTab(int t) {
        tab = t;
        for (int i = 0; i < 3; i++) {
            boolean active = i == t;
            navItems[i].setBackground(roundRect(active ? 0xFF1E1E1E : Color.TRANSPARENT, dp(10), 0));
            navIcons[i].setImageTintList(ColorStateList.valueOf(active ? WHITE : SOFT));
            navLabels[i].setTextColor(active ? WHITE : SOFT);
            navItems[i].setSelected(active);
        }
        renderTab();
    }

    private void renderTab() {
        content.removeAllViews();
        View v = tab == TAB_HOME ? buildHome() : tab == TAB_SEARCH ? buildSearch() : buildLibrary();
        content.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ---- HOME TAB ----
    private View buildHome() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFF204B35, 0xFF18271E, BG, BG});
        sv.setBackground(backdrop);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(22), dp(24), dp(24));

        TextView greeting = label(greeting(), 32, tfBold, WHITE);
        greeting.setLetterSpacing(-0.035f);
        greeting.setPadding(0, 0, 0, dp(18));
        col.addView(greeting);

        TextView sourcesHead = label("Music sources", 21, tfBold, WHITE);
        sourcesHead.setPadding(0, 0, 0, dp(12));
        col.addView(sourcesHead);
        LinearLayout sources = new LinearLayout(this);
        sources.setOrientation(LinearLayout.HORIZONTAL);
        sources.addView(sourceCard("Local music", allSongs.size() + " songs", R.drawable.ic_app,
                () -> openLibraryTab(LIB_SONGS)), lpWeighted(0, 8));
        sources.addView(sourceCard("Spotify", installed(PKG_SPOTIFY) ? "Open app" : "Not installed",
                R.drawable.ic_spotify, () -> openExternal(PKG_SPOTIFY, "Spotify")), lpWeighted(4, 4));
        sources.addView(sourceCard("YouTube Music", installed(PKG_YT_MUSIC) ? "Open app" : "Not installed",
                R.drawable.ic_youtubemusic, () -> openExternal(PKG_YT_MUSIC, "YouTube Music")), lpWeighted(8, 0));
        col.addView(sources, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(66)));

        TextView shortcutsHead = label("Your shortcuts", 21, tfBold, WHITE);
        shortcutsHead.setPadding(0, dp(22), 0, dp(12));
        col.addView(shortcutsHead);
        LinearLayout shortcuts = new LinearLayout(this);
        shortcuts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(homeShortcut("Liked Songs", R.drawable.ic_heart_fill, 0xFF5038A0, () -> {
            List<Library.Group> groups = Library.playlists(this, allSongs);
            openGroup = groups.get(groups.size() - 1);
            selectTab(TAB_LIB);
        }), shortcutParams(false));
        row.addView(homeShortcut("All Songs", R.drawable.ic_note, 0xFF1B7754, () -> openLibraryTab(LIB_SONGS)), shortcutParams(true));
        shortcuts.addView(row);
        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(homeShortcut("Albums", R.drawable.ic_disc, 0xFF345C99, () -> openLibraryTab(LIB_ALBUMS)), shortcutParams(false));
        row.addView(homeShortcut("Folders", R.drawable.ic_folder, 0xFF885324, () -> openLibraryTab(LIB_FOLDERS)), shortcutParams(true));
        shortcuts.addView(row);
        col.addView(shortcuts);

        TextView recentHead = label("Recently played", 23, tfBold, WHITE);
        recentHead.setLetterSpacing(-0.025f);
        recentHead.setPadding(0, dp(25), 0, dp(12));
        col.addView(recentHead);
        List<Library.Song> recent = Library.recent(this, allSongs);
        if (recent.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setBackground(roundRect(CARD, dp(8), 0));
            empty.setPadding(dp(18), dp(18), dp(18), dp(18));
            empty.addView(label("Your listening history starts here", 16, tfBold, WHITE));
            TextView hint = label("Add music to your device or connect a USB drive.", 13, tfMed, SOFT);
            hint.setPadding(0, dp(6), 0, 0);
            empty.addView(hint);
            col.addView(empty);
        } else {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout albums = new LinearLayout(this);
            albums.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < recent.size(); i++) {
                Library.Song song = recent.get(i);
                int idx = i;
                View card = albumCard(song.title, song.artist, song, dp(126), () -> {
                    if (svc != null) svc.playQueue(recent, idx, "Recently Played");
                    showNowPlaying();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(142), ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(12);
                albums.addView(card, lp);
            }
            hsv.addView(albums);
            col.addView(hsv);
        }

        sv.addView(col);
        return sv;
    }

    private void openLibraryTab(int filter) {
        openGroup = null;
        libTab = filter;
        selectTab(TAB_LIB);
    }

    private LinearLayout.LayoutParams shortcutParams(boolean right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
        lp.leftMargin = right ? dp(5) : 0;
        lp.rightMargin = right ? 0 : dp(5);
        lp.bottomMargin = dp(10);
        return lp;
    }

    private View homeShortcut(String title, int iconRes, int color, Runnable tap) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setBackground(roundRect(0xFF303A33, dp(6), 0));
        item.setClipToOutline(true);
        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundColor(color);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        cover.addView(icon, new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        item.addView(cover, new LinearLayout.LayoutParams(dp(54), ViewGroup.LayoutParams.MATCH_PARENT));
        TextView name = label(title, 15, tfBold, WHITE);
        name.setPadding(dp(12), 0, dp(8), 0);
        item.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pressable(item, tap);
        return item;
    }

    private View sourceCard(String title, String sub, int iconRes, Runnable tap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(roundRect(CARD, dp(12), 0x18FFFFFF));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(iv, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(12), 0, 0, 0);
        txt.addView(label(title, 15, tfBold, WHITE));
        txt.addView(label(sub, 12, tfMed, SOFT));
        card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        pressable(card, tap);
        return card;
    }

    private View quickCard(String title, int iconRes, int accent, Runnable tap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(roundRect(CARD, dp(10), 0));
        card.setPadding(dp(10), dp(8), dp(10), dp(8));

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(roundRect(accent, dp(7), 0));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        badge.addView(iv, new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        card.addView(badge, new LinearLayout.LayoutParams(dp(30), dp(30)));

        TextView tv = label(title, 13, tfBold, WHITE);
        tv.setPadding(dp(10), 0, 0, 0);
        card.addView(tv);
        pressable(card, tap);
        return card;
    }

    private View albumCard(String title, String sub, Library.Song coverSong, int artSize, Runnable tap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(CARD, dp(12), 0x10FFFFFF));
        card.setPadding(dp(7), dp(7), dp(7), dp(10));

        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(roundRect(0xFF2A2A2A, dp(8), 0));
        img.setClipToOutline(true);
        loadArtAsync(coverSong, img, 192);
        card.addView(img, new LinearLayout.LayoutParams(artSize, artSize));

        TextView t = label(title, 13, tfBold, WHITE);
        t.setPadding(dp(2), dp(8), dp(2), 0);
        card.addView(t);
        TextView s = label(sub, 11, tfMed, SOFT);
        s.setPadding(dp(2), dp(1), dp(2), 0);
        card.addView(s);
        pressable(card, tap);
        return card;
    }

    // ---- SEARCH TAB ----
    private View buildSearch() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(18), dp(20), dp(8));

        col.addView(label("Search", 24, tfBold, WHITE));

        EditText box = new EditText(this);
        box.setHint("Songs, artists, albums, or folders");
        box.setHintTextColor(MUTED);
        box.setTextColor(WHITE);
        box.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        box.setTypeface(tfMed);
        box.setSingleLine(true);
        box.setBackground(roundRect(0xFF2A2A2A, dp(22), 0));
        box.setPadding(dp(18), dp(10), dp(18), dp(10));
        box.setText(searchQuery);
        box.setSelection(searchQuery.length());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        blp.topMargin = dp(12);
        blp.bottomMargin = dp(12);
        col.addView(box, blp);

        ScrollView sv = new ScrollView(this);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        sv.addView(results);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Runnable fill = () -> {
            results.removeAllViews();
            String q = searchQuery.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
            List<Library.Song> hit = new ArrayList<>();
            for (Library.Song s : allSongs) {
                if (q.isEmpty()
                        || s.title.toLowerCase(Locale.ROOT).contains(q)
                        || s.artist.toLowerCase(Locale.ROOT).contains(q)
                        || s.album.toLowerCase(Locale.ROOT).contains(q)
                        || s.folder.toLowerCase(Locale.ROOT).contains(q)) {
                    hit.add(s);
                }
            }
            if (hit.isEmpty()) {
                results.addView(label("No matching songs", 14, tfMed, MUTED));
                return;
            }
            for (int i = 0; i < hit.size(); i++) {
                int idx = i;
                results.addView(songRow(hit.get(i), () -> {
                    if (svc != null) svc.playQueue(hit, idx, "Search");
                    showNowPlaying();
                }));
            }
        };
        fill.run();

        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s.toString();
                fill.run();
            }
        });
        return col;
    }

    // ---- PENDRIVE / LIBRARY TAB ----
    private View buildLibrary() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(16), dp(20), dp(8));

        // Header row
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (openGroup != null) {
            ImageView back = new ImageView(this);
            back.setImageResource(R.drawable.ic_back);
            back.setPadding(dp(4), dp(4), dp(12), dp(4));
            pressable(back, () -> { openGroup = null; renderTab(); });
            head.addView(back, new LinearLayout.LayoutParams(dp(36), dp(32)));
        }
        head.addView(label(openGroup != null ? openGroup.name : "Your Library", 24, tfBold, WHITE));
        col.addView(head);

        // Segmented filter pills when at top level
        if (openGroup == null) {
            LinearLayout pills = new LinearLayout(this);
            pills.setOrientation(LinearLayout.HORIZONTAL);
            pills.setPadding(0, dp(12), 0, dp(12));
            String[] tabs = {"Songs", "Albums", "Folders", "Playlists"};
            for (int i = 0; i < tabs.length; i++) {
                int idx = i;
                boolean on = libTab == i;
                TextView pill = label(tabs[i], 13, tfBold, on ? Color.BLACK : WHITE);
                pill.setBackground(roundRect(on ? GREEN : CARD_HI, dp(18), 0));
                pill.setPadding(dp(16), dp(8), dp(16), dp(8));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(8);
                pressable(pill, () -> { libTab = idx; renderTab(); });
                pills.addView(pill, lp);
            }
            col.addView(pills);
        } else {
            TextView sub = label(openGroup.subtitle, 13, tfMed, SOFT);
            sub.setPadding(0, dp(4), 0, dp(12));
            col.addView(sub);
        }

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        if (openGroup != null) {
            for (int i = 0; i < openGroup.songs.size(); i++) {
                int idx = i;
                list.addView(songRow(openGroup.songs.get(i), () -> {
                    if (svc != null) svc.playQueue(openGroup.songs, idx, openGroup.name);
                    showNowPlaying();
                }));
            }
        } else if (libTab == LIB_SONGS) {
            if (allSongs.isEmpty()) {
                list.addView(label("No audio files found on USB or internal storage.", 14, tfMed, MUTED));
            } else {
                for (int i = 0; i < allSongs.size(); i++) {
                    int idx = i;
                    list.addView(songRow(allSongs.get(i), () -> {
                        if (svc != null) svc.playQueue(allSongs, idx, "Pendrive");
                        showNowPlaying();
                    }));
                }
            }
        } else {
            List<Library.Group> groups = libTab == LIB_ALBUMS ? Library.albums(allSongs)
                    : libTab == LIB_FOLDERS ? Library.folders(allSongs)
                    : Library.playlists(this, allSongs);
            LinearLayout row = null;
            for (int i = 0; i < groups.size(); i++) {
                if (i % 4 == 0) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = dp(12);
                    list.addView(row, rlp);
                }
                Library.Group g = groups.get(i);
                View card = albumCard(g.name, g.subtitle, g.cover, dp(136), () -> {
                    openGroup = g;
                    renderTab();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = dp(12);
                row.addView(card, clp);
            }
        }

        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return col;
    }

    private View songRow(Library.Song s, Runnable tap) {
        Library.Song cur = svc != null ? svc.current() : null;
        boolean active = cur != null && cur.id == s.id;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(roundRect(active ? 0xFF1A2D20 : Color.TRANSPARENT, dp(10), 0));
        row.setPadding(dp(8), dp(8), dp(12), dp(8));

        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(roundRect(0xFF2A2A2A, dp(6), 0));
        art.setClipToOutline(true);
        loadArtAsync(s, art, 96);
        row.addView(art, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(12), 0, dp(12), 0);
        txt.addView(label(s.title, 15, tfBold, active ? GREEN : WHITE));
        txt.addView(label(s.artist + " • " + s.folder, 12, tfMed, SOFT));
        row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView dur = label(Library.time(s.duration), 12, tfMed, active ? WHITE : SOFT);
        dur.setFontFeatureSettings("tnum");
        row.addView(dur);

        pressable(row, tap);
        return row;
    }

    // ---- BOTTOM MINI-PLAYER ----
    private View buildMiniPlayer() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(BAR);

        miniProg = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProg.setMax(1000);
        miniProg.setProgressTintList(ColorStateList.valueOf(GREEN));
        miniProg.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF2C2C2C));
        wrap.addView(miniProg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(3), dp(18), 0);

        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArt.setBackground(roundRect(0xFF2C2C2C, dp(8), 0));
        miniArt.setClipToOutline(true);
        bar.addView(miniArt, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), 0, dp(12), 0);
        miniTitle = label("Select a song", 14, tfBold, WHITE);
        miniArtist = label("Music", 12, tfMed, SOFT);
        info.addView(miniTitle);
        info.addView(miniArtist);
        bar.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(iconBtn(R.drawable.ic_prev, 24, 44, WHITE, () -> { if (svc != null) svc.prev(); }));
        miniPlay = iconBtn(R.drawable.ic_play, 28, 48, WHITE, () -> { if (svc != null) svc.togglePlay(); });
        bar.addView(miniPlay);
        bar.addView(iconBtn(R.drawable.ic_next, 24, 44, WHITE, () -> { if (svc != null) svc.next(); }));

        pressable(bar, () -> { if (svc != null && svc.current() != null) showNowPlaying(); });
        wrap.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return wrap;
    }

    // ---- NOW PLAYING FULL-SCREEN ----
    private FrameLayout buildNowPlaying() {
        FrameLayout np = new FrameLayout(this);
        npBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xFF1E3264, BG});
        np.setBackground(npBg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(14), dp(24), dp(20));

        // Header bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(iconBtn(R.drawable.ic_down, 28, 44, WHITE, this::hideNowPlaying));
        npSource = label("PLAYING FROM PENDRIVE", 12, tfBold, 0xCCFFFFFF);
        npSource.setGravity(Gravity.CENTER);
        top.addView(npSource, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        npFav = iconBtn(R.drawable.ic_heart, 24, 44, WHITE, () -> {
            if (svc != null && svc.current() != null) {
                boolean liked = Library.toggleFav(this, svc.current());
                npFav.setImageResource(liked ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
                npFav.setImageTintList(ColorStateList.valueOf(liked ? GREEN : WHITE));
            }
        });
        top.addView(npFav);
        npQueueBtn = iconBtn(R.drawable.ic_queue, 24, 44, WHITE, () -> toggleQueue(!queueOpen));
        top.addView(npQueueBtn);
        col.addView(top);

        // Main horizontal split: Large square cover | Controls (or Queue)
        LinearLayout mainRow = new LinearLayout(this);
        mainRow.setOrientation(LinearLayout.HORIZONTAL);
        mainRow.setGravity(Gravity.CENTER_VERTICAL);
        mainRow.setPadding(0, dp(10), 0, 0);

        FrameLayout coverWrap = new FrameLayout(this);
        coverWrap.setBackground(roundRect(0x30000000, dp(16), 0x24FFFFFF));
        npArt = new ImageView(this);
        npArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        npArt.setBackground(roundRect(0xFF282828, dp(16), 0));
        npArt.setClipToOutline(true);
        coverWrap.addView(npArt, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(290), dp(290));
        clp.rightMargin = dp(32);
        mainRow.addView(coverWrap, clp);

        // Right container holding Info+Controls OR Queue
        FrameLayout right = new FrameLayout(this);
        mainRow.addView(right, new LinearLayout.LayoutParams(0, dp(310), 1f));

        // Info + Controls
        npRightInfo = new LinearLayout(this);
        npRightInfo.setOrientation(LinearLayout.VERTICAL);
        npRightInfo.setGravity(Gravity.CENTER_VERTICAL);
        npTitle = label("Track Title", 28, tfBold, WHITE);
        npTitle.setLetterSpacing(-0.02f);
        npRightInfo.addView(npTitle);
        npArtist = label("Artist", 17, tfMed, 0xCCFFFFFF);
        npArtist.setPadding(0, dp(4), 0, dp(26));
        npRightInfo.addView(npArtist);

        // SeekBar + timestamps
        npSeek = new SeekBar(this);
        npSeek.setMax(1000);
        npSeek.setProgressTintList(ColorStateList.valueOf(WHITE));
        npSeek.setThumbTintList(ColorStateList.valueOf(WHITE));
        npSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0x4DFFFFFF));
        npSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int prog, boolean fromUser) {
                if (fromUser && svc != null) {
                    int dur = svc.duration();
                    npPos.setText(Library.time((long) prog * dur / 1000L));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                seeking = false;
                if (svc != null) svc.seekTo((int) ((long) sb.getProgress() * svc.duration() / 1000L));
            }
        });
        npRightInfo.addView(npSeek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        npPos = label("0:00", 12, tfMed, 0xCCFFFFFF);
        npPos.setFontFeatureSettings("tnum");
        npDur = label("0:00", 12, tfMed, 0xCCFFFFFF);
        npDur.setFontFeatureSettings("tnum");
        npDur.setGravity(Gravity.END);
        times.addView(npPos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(npDur, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        npRightInfo.addView(times);

        // Transport row: Shuffle | Prev | Big White Circular Play/Pause | Next | Repeat
        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER);
        ctrl.setPadding(0, dp(24), 0, 0);

        npShuffle = iconBtn(R.drawable.ic_shuffle, 24, 52, SOFT, () -> { if (svc != null) svc.toggleShuffle(); });
        ctrl.addView(npShuffle);
        ctrl.addView(iconBtn(R.drawable.ic_prev, 32, 60, WHITE, () -> { if (svc != null) svc.prev(); }));

        FrameLayout bigBtn = new FrameLayout(this);
        bigBtn.setContentDescription("Play or pause");
        bigBtn.setBackground(roundRect(WHITE, dp(36), 0));
        npPlay = new ImageView(this);
        npPlay.setImageResource(R.drawable.ic_play);
        npPlay.setImageTintList(ColorStateList.valueOf(Color.BLACK));
        bigBtn.addView(npPlay, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
        pressable(bigBtn, () -> { if (svc != null) svc.togglePlay(); });
        LinearLayout.LayoutParams bplp = new LinearLayout.LayoutParams(dp(72), dp(72));
        bplp.leftMargin = dp(16);
        bplp.rightMargin = dp(16);
        ctrl.addView(bigBtn, bplp);

        ctrl.addView(iconBtn(R.drawable.ic_next, 32, 60, WHITE, () -> { if (svc != null) svc.next(); }));
        npRepeat = iconBtn(R.drawable.ic_repeat, 24, 52, SOFT, () -> { if (svc != null) svc.cycleRepeat(); });
        ctrl.addView(npRepeat);
        npRightInfo.addView(ctrl);

        right.addView(npRightInfo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Queue Panel
        npQueuePanel = new LinearLayout(this);
        npQueuePanel.setOrientation(LinearLayout.VERTICAL);
        npQueuePanel.setBackground(roundRect(0x40000000, dp(16), 0x1AFFFFFF));
        npQueuePanel.setPadding(dp(12), dp(12), dp(12), dp(12));
        npQueuePanel.setVisibility(View.GONE);
        TextView qh = label("Up Next", 16, tfBold, WHITE);
        qh.setPadding(dp(8), 0, 0, dp(8));
        npQueuePanel.addView(qh);
        ScrollView qsv = new ScrollView(this);
        npQueueList = new LinearLayout(this);
        npQueueList.setOrientation(LinearLayout.VERTICAL);
        qsv.addView(npQueueList);
        npQueuePanel.addView(qsv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        right.addView(npQueuePanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        col.addView(mainRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        np.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return np;
    }

    private void showNowPlaying() {
        if (nowPlaying.getVisibility() == View.VISIBLE) return;
        toggleQueue(false);
        nowPlaying.setVisibility(View.VISIBLE);
        nowPlaying.setAlpha(0f);
        nowPlaying.setTranslationY(dp(48));
        nowPlaying.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(new PathInterpolator(.22f, .61f, .36f, 1f)).withLayer();
        refreshPlayback();
    }

    private void hideNowPlaying() {
        nowPlaying.animate().alpha(0f).translationY(dp(48)).setDuration(200).withLayer()
                .withEndAction(() -> nowPlaying.setVisibility(View.GONE));
    }

    private void toggleQueue(boolean open) {
        queueOpen = open;
        npRightInfo.setVisibility(open ? View.GONE : View.VISIBLE);
        npQueuePanel.setVisibility(open ? View.VISIBLE : View.GONE);
        npQueueBtn.setImageTintList(ColorStateList.valueOf(open ? GREEN : WHITE));
        if (open) populateQueue();
    }

    private void populateQueue() {
        npQueueList.removeAllViews();
        if (svc == null) return;
        List<Library.Song> q = svc.queue();
        for (int i = 0; i < q.size(); i++) {
            int idx = i;
            npQueueList.addView(songRow(q.get(i), () -> {
                svc.playAt(idx);
                toggleQueue(false);
            }));
        }
    }

    private void refreshPlayback() {
        Library.Song s = svc != null ? svc.current() : null;
        boolean playing = svc != null && svc.isPlaying();
        if (s == null) {
            miniTitle.setText("Select a song");
            miniArtist.setText("Music");
            miniPlay.setImageResource(R.drawable.ic_play);
            miniPlay.setContentDescription("Play");
            return;
        }
        miniTitle.setText(s.title);
        miniArtist.setText(s.artist);
        miniPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        miniPlay.setContentDescription(playing ? "Pause" : "Play");
        loadArtAsync(s, miniArt, 96);

        npSource.setText("PLAYING FROM " + svc.sourceLabel().toUpperCase(Locale.ROOT));
        npTitle.setText(s.title);
        npArtist.setText(s.artist + " • " + s.album);
        npPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        ((View) npPlay.getParent()).setContentDescription(playing ? "Pause" : "Play");
        npShuffle.setImageTintList(ColorStateList.valueOf(svc.isShuffle() ? GREEN : SOFT));
        npShuffle.setSelected(svc.isShuffle());
        int rep = svc.repeatMode();
        npRepeat.setImageResource(rep == MusicService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        npRepeat.setImageTintList(ColorStateList.valueOf(rep == MusicService.REPEAT_OFF ? SOFT : GREEN));
        npRepeat.setContentDescription(rep == MusicService.REPEAT_ONE ? "Repeat one" : rep == MusicService.REPEAT_ALL ? "Repeat all" : "Repeat off");

        boolean liked = Library.isFav(this, s);
        npFav.setImageResource(liked ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
        npFav.setImageTintList(ColorStateList.valueOf(liked ? GREEN : WHITE));
        npFav.setContentDescription(liked ? "Remove from liked songs" : "Like song");

        loadArtAsync(s, npArt, 320);
        int dom = Library.accentFor(this, s);
        npBg.setColors(new int[] {dom, BG});
        updateProgress();
    }

    private void updateProgress() {
        if (svc == null || svc.current() == null) return;
        int pos = svc.position(), dur = Math.max(1, svc.duration());
        int pct = (int) Math.min(1000L, (long) pos * 1000L / dur);
        miniProg.setProgress(pct);
        if (!seeking) npSeek.setProgress(pct);
        npPos.setText(Library.time(pos));
        npDur.setText(Library.time(dur));
    }

    // ---- Helpers ----
    private void loadArtAsync(Library.Song s, ImageView img, int size) {
        if (s == null) return;
        img.setTag(s.id);
        bg.execute(() -> {
            Bitmap bm = Library.art(getApplicationContext(), s, size);
            main.post(() -> {
                if (Long.valueOf(s.id).equals(img.getTag())) img.setImageBitmap(bm);
            });
        });
    }

    private boolean installed(String pkg) {
        return getPackageManager().getLaunchIntentForPackage(pkg) != null;
    }

    private void openExternal(String pkg, String name) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) Toast.makeText(this, name + " is not installed", Toast.LENGTH_SHORT).show();
        else startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
    }

    private TextView label(String text, float sp, Typeface tf, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }

    private ImageView iconBtn(int res, int iconDp, int boxDp, int tint, Runnable tap) {
        ImageView iv = new ImageView(this);
        String label = res == R.drawable.ic_prev ? "Previous song" : res == R.drawable.ic_next ? "Next song"
                : res == R.drawable.ic_play ? "Play or pause" : res == R.drawable.ic_down ? "Close now playing"
                : res == R.drawable.ic_heart ? "Like song" : res == R.drawable.ic_queue ? "Queue"
                : res == R.drawable.ic_shuffle ? "Shuffle" : res == R.drawable.ic_repeat ? "Repeat" : "";
        if (!label.isEmpty()) iv.setContentDescription(label);
        iv.setImageResource(res);
        iv.setImageTintList(ColorStateList.valueOf(tint));
        int pad = dp((boxDp - iconDp) / 2f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(boxDp), dp(boxDp)));
        pressable(iv, tap);
        return iv;
    }

    private LinearLayout.LayoutParams lpWeighted(int leftDp, int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        return lp;
    }

    private GradientDrawable roundRect(int color, int radiusPx, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        if (strokeColor != 0) g.setStroke(Math.max(1, dp(1)), strokeColor);
        return g;
    }

    private void pressable(View v, Runnable tap) {
        v.setOnClickListener(x -> tap.run());
        v.setOnTouchListener((x, e) -> {
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return false;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                x.animate().cancel();
                x.animate().scaleX(0.96f).scaleY(0.96f).setDuration(100).start();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                x.animate().cancel();
                x.animate().scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(new OvershootInterpolator(1.3f)).start();
            }
            return false;
        });
    }
}
