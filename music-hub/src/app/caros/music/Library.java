package app.caros.music;

import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Lightweight MediaStore scanner covering internal storage and mounted USB/pendrive volumes. */
final class Library {
    static final class Song {
        final long id, albumId, duration;
        final String title, artist, album, folder, path;
        final Uri uri;
        final int colorA, colorB;

        Song(long id, long albumId, String title, String artist, String album,
             long duration, String path, String folder) {
            this.id = id;
            this.albumId = albumId;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.duration = duration;
            this.path = path;
            this.folder = folder;
            this.uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
            int[] pair = paletteFor(id, title);
            this.colorA = pair[0];
            this.colorB = pair[1];
        }
    }

    static final class Group {
        final String name, subtitle;
        final List<Song> songs;
        final Song cover;

        Group(String name, String subtitle, List<Song> songs) {
            this.name = name;
            this.subtitle = subtitle;
            this.songs = songs;
            this.cover = songs.isEmpty() ? null : songs.get(0);
        }
    }

    private static final int[][] COVER_PALETTES = {
        {0xFF1DB954, 0xFF0A4721},
        {0xFF2E77D0, 0xFF102A4E},
        {0xFFE8115B, 0xFF4F0721},
        {0xFF8D67AB, 0xFF2E1E3D},
        {0xFFE13300, 0xFF521300},
        {0xFF148A08, 0xFF073103},
        {0xFF503750, 0xFF1D131D},
        {0xFF0D73EC, 0xFF062C5C},
        {0xFFBC5900, 0xFF421F00},
        {0xFF1E3264, 0xFF0B1329},
    };

    /** Keeps memory tiny on 1 GB RAM displays (~32 small bitmaps). */
    private static final LruCache<String, Bitmap> ART = new LruCache<>(32);
    private static final LruCache<Long, Integer> COLORS = new LruCache<>(64);

    static int[] paletteFor(long id, String key) {
        int h = (key == null ? 0 : key.hashCode()) ^ (int) (id * 2654435761L);
        int idx = (h & 0x7FFFFFFF) % COVER_PALETTES.length;
        return COVER_PALETTES[idx];
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("musichub", Context.MODE_PRIVATE);
    }

    static List<Song> scan(Context c) {
        List<Song> out = new ArrayList<>();
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] cols = {
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
        };
        String where = MediaStore.Audio.Media.IS_MUSIC + "!=0";
        try (Cursor q = c.getContentResolver().query(base, cols, where, null,
                MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            if (q == null) return out;
            while (q.moveToNext()) {
                long id = q.getLong(0);
                String path = q.getString(6);
                String title = displayTitle(clean(q.getString(1), "Unknown Track"), path);
                String artist = clean(q.getString(2), "Unknown Artist");
                String album = clean(q.getString(3), "Pendrive");
                long albumId = q.getLong(4);
                long dur = q.getLong(5);
                String folder = folderName(path);
                if (dur <= 0 && path == null) continue;
                out.add(new Song(id, albumId, title, artist, album, Math.max(0, dur),
                        path == null ? "" : path, folder));
            }
        } catch (RuntimeException e) {
            /* Permission not granted yet. */
        }
        return out;
    }

    private static String clean(String s, String fallback) {
        if (s == null) return fallback;
        String t = s.trim();
        return t.isEmpty() || t.equals("<unknown>") ? fallback : t;
    }

    /** Format a filename-derived title without changing an independently tagged title. */
    static String displayTitle(String title, String path) {
        if (path == null || path.isEmpty()) return title;
        String name = new File(path).getName();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return title.equals(name) && name.indexOf('_') >= 0 ? name.replace('_', ' ').trim().replaceAll(" +", " ") : title;
    }

    private static String folderName(String path) {
        if (path == null || path.isEmpty()) return "Music";
        File parent = new File(path).getParentFile();
        return parent == null || parent.getName().isEmpty() ? "Music" : parent.getName();
    }

    static List<Group> albums(List<Song> songs) {
        Map<String, List<Song>> map = new LinkedHashMap<>();
        for (Song s : songs) map.computeIfAbsent(s.album, k -> new ArrayList<>()).add(s);
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, List<Song>> e : map.entrySet()) {
            String sub = e.getValue().size() + (e.getValue().size() == 1 ? " song" : " songs");
            out.add(new Group(e.getKey(), sub, e.getValue()));
        }
        return out;
    }

    static List<Group> folders(List<Song> songs) {
        Map<String, List<Song>> map = new LinkedHashMap<>();
        for (Song s : songs) map.computeIfAbsent(s.folder, k -> new ArrayList<>()).add(s);
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, List<Song>> e : map.entrySet()) {
            String sub = e.getValue().size() + (e.getValue().size() == 1 ? " song" : " songs");
            out.add(new Group(e.getKey(), sub, e.getValue()));
        }
        return out;
    }

    static List<Group> playlists(Context c, List<Song> songs) {
        List<Group> out = new ArrayList<>();
        out.add(new Group("All Songs", songs.size() + " tracks", new ArrayList<>(songs)));
        List<Song> recent = recent(c, songs);
        if (!recent.isEmpty()) {
            out.add(new Group("Recently Played", recent.size() + " tracks", recent));
        }
        Set<String> favIds = prefs(c).getStringSet("favs", new LinkedHashSet<>());
        List<Song> favs = new ArrayList<>();
        for (Song s : songs) if (favIds.contains(String.valueOf(s.id))) favs.add(s);
        out.add(new Group("Liked Songs", favs.size() + " tracks", favs));
        return out;
    }

    static boolean isFav(Context c, Song s) {
        if (s == null) return false;
        return prefs(c).getStringSet("favs", new LinkedHashSet<>()).contains(String.valueOf(s.id));
    }

    static boolean toggleFav(Context c, Song s) {
        if (s == null) return false;
        Set<String> set = new LinkedHashSet<>(prefs(c).getStringSet("favs", new LinkedHashSet<>()));
        String key = String.valueOf(s.id);
        boolean added = set.add(key);
        if (!added) set.remove(key);
        prefs(c).edit().putStringSet("favs", set).apply();
        return added;
    }

    static void recordRecent(Context c, Song s) {
        if (s == null) return;
        String raw = prefs(c).getString("recent", "");
        List<String> ids = new ArrayList<>();
        ids.add(String.valueOf(s.id));
        if (!raw.isEmpty()) {
            for (String p : raw.split(",")) {
                if (!p.isEmpty() && !ids.contains(p) && ids.size() < 12) ids.add(p);
            }
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) b.append(',');
            b.append(ids.get(i));
        }
        prefs(c).edit().putString("recent", b.toString()).apply();
    }

    static List<Song> recent(Context c, List<Song> songs) {
        String raw = prefs(c).getString("recent", "");
        List<Song> out = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String idStr : raw.split(",")) {
                for (Song s : songs) {
                    if (String.valueOf(s.id).equals(idStr)) {
                        out.add(s);
                        break;
                    }
                }
            }
        }
        if (out.isEmpty()) {
            for (int i = 0; i < Math.min(songs.size(), 6); i++) out.add(songs.get(i));
        }
        return out;
    }

    static Bitmap art(Context c, Song s, int size) {
        if (s == null) return null;
        String key = s.id + "_" + size;
        Bitmap cached = ART.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        Bitmap bm = null;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                bm = c.getContentResolver().loadThumbnail(s.uri, new Size(size, size), null);
            }
        } catch (Exception ignored) { /* Try fallback below. */ }

        if (bm == null && !s.path.isEmpty()) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(s.path);
                byte[] data = r.getEmbeddedPicture();
                if (data != null && data.length > 0) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    o.inSampleSize = 1;
                    while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > size * 2) o.inSampleSize *= 2;
                    o.inJustDecodeBounds = false;
                    Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    if (raw != null) bm = Bitmap.createScaledBitmap(raw, size, size, true);
                }
            } catch (Exception ignored) { /* Use generated cover. */ }
            finally {
                try { r.release(); } catch (Exception ignored) {}
            }
        }

        if (bm == null) bm = generatedCover(s, size);
        ART.put(key, bm);
        COLORS.put(s.id, dominantColor(bm, s.colorA));
        return bm;
    }

    static int accentFor(Context c, Song s) {
        if (s == null) return 0xFF1E3264;
        Integer cached = COLORS.get(s.id);
        if (cached != null) return cached;
        return s.colorA;
    }

    private static int dominantColor(Bitmap bm, int fallback) {
        try {
            int w = bm.getWidth(), h = bm.getHeight();
            long r = 0, g = 0, b = 0, n = 0;
            int stepX = Math.max(1, w / 12), stepY = Math.max(1, h / 12);
            for (int y = 0; y < h; y += stepY) {
                for (int x = 0; x < w; x += stepX) {
                    int px = bm.getPixel(x, y);
                    r += Color.red(px);
                    g += Color.green(px);
                    b += Color.blue(px);
                    n++;
                }
            }
            if (n == 0) return fallback;
            float[] hsv = new float[3];
            Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (b / n), hsv);
            hsv[1] = Math.min(0.75f, Math.max(0.35f, hsv[1]));
            hsv[2] = Math.min(0.58f, Math.max(0.28f, hsv[2]));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static Bitmap generatedCover(Song s, int size) {
        Bitmap bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, size, size, s.colorA, s.colorB, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, size, size, p);
        p.setShader(null);
        // Subtle diagonal geometric sheen.
        p.setColor(0x18FFFFFF);
        cv.drawCircle(size * 0.85f, size * 0.18f, size * 0.45f, p);
        p.setColor(0x14000000);
        cv.drawCircle(size * 0.15f, size * 0.88f, size * 0.50f, p);
        // Minimal crisp music monogram bars.
        p.setColor(0xE6FFFFFF);
        float bw = size * 0.08f, gap = size * 0.06f, cx = size / 2f, cy = size * 0.52f;
        float[] hs = {0.26f, 0.42f, 0.30f};
        for (int i = 0; i < 3; i++) {
            float x = cx + (i - 1) * (bw + gap) - bw / 2f;
            float h = size * hs[i];
            cv.drawRoundRect(new RectF(x, cy - h / 2f, x + bw, cy + h / 2f), bw / 2f, bw / 2f, p);
        }
        return bm;
    }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
