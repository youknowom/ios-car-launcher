package app.caros.music;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Foreground playback service publishing a system MediaSession so Car OS controls work seamlessly. */
public class MusicService extends Service {
    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;
    private static final String CHANNEL = "playback";

    interface Listener { void onPlaybackChanged(); }

    final class LocalBinder extends Binder {
        MusicService get() { return MusicService.this; }
    }

    private final IBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Library.Song> baseQueue = new ArrayList<>();
    private final List<Library.Song> queue = new ArrayList<>();

    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focusRequest;
    private Listener listener;

    private int index = -1;
    private boolean playing, shuffle, resumeOnFocus;
    private int repeat = REPEAT_ALL;
    private String sourceLabel = "Pendrive";

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (playing) {
                resumeOnFocus = true;
                pauseInternal(false);
            }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            resumeOnFocus = false;
            pauseInternal(false);
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && resumeOnFocus) {
            resumeOnFocus = false;
            resumeInternal();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        audio = getSystemService(AudioManager.class);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Music playback", NotificationManager.IMPORTANCE_LOW));

        session = new MediaSession(this, "CarOSMusicHub");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { togglePlay(true); }
            @Override public void onPause() { pauseInternal(true); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onSkipToPrevious() { prev(); }
            @Override public void onSeekTo(long pos) { seekTo((int) pos); }
        });
        session.setActive(true);
        publishState();
    }

    @Override public IBinder onBind(Intent i) { return binder; }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }

    @Override public void onDestroy() {
        releasePlayer();
        if (focusRequest != null) audio.abandonAudioFocusRequest(focusRequest);
        if (session != null) {
            session.setActive(false);
            session.release();
        }
        super.onDestroy();
    }

    void setListener(Listener l) { this.listener = l; }

    List<Library.Song> queue() { return queue; }
    int index() { return index; }
    Library.Song current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }
    boolean isPlaying() { return playing; }
    boolean isShuffle() { return shuffle; }
    int repeatMode() { return repeat; }
    String sourceLabel() { return sourceLabel; }

    int position() {
        try { return player != null ? player.getCurrentPosition() : 0; } catch (RuntimeException e) { return 0; }
    }

    int duration() {
        try {
            if (player != null && player.getDuration() > 0) return player.getDuration();
        } catch (RuntimeException ignored) {}
        Library.Song s = current();
        return s != null ? (int) s.duration : 0;
    }

    void playQueue(List<Library.Song> songs, int startIndex, String label) {
        if (songs == null || songs.isEmpty()) return;
        sourceLabel = label == null ? "Pendrive" : label;
        baseQueue.clear();
        baseQueue.addAll(songs);
        Library.Song target = songs.get(Math.max(0, Math.min(startIndex, songs.size() - 1)));
        rebuildQueue(target);
        startCurrent();
    }

    private void rebuildQueue(Library.Song keepFirst) {
        queue.clear();
        queue.addAll(baseQueue);
        if (shuffle) {
            Collections.shuffle(queue);
            if (keepFirst != null && queue.remove(keepFirst)) queue.add(0, keepFirst);
            index = 0;
        } else {
            index = keepFirst == null ? 0 : Math.max(0, queue.indexOf(keepFirst));
        }
    }

    void toggleShuffle() {
        shuffle = !shuffle;
        if (!baseQueue.isEmpty()) rebuildQueue(current());
        notifyUI();
    }

    void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        notifyUI();
    }

    void playAt(int newIndex) {
        if (newIndex < 0 || newIndex >= queue.size()) return;
        index = newIndex;
        startCurrent();
    }

    void togglePlay() {
        if (current() == null) return;
        if (playing) pauseInternal(true); else resumeInternal();
    }

    private void togglePlay(boolean fromSession) {
        if (current() == null) return;
        if (!playing) resumeInternal();
    }

    void next() {
        if (queue.isEmpty()) return;
        if (index + 1 < queue.size()) index++;
        else if (repeat == REPEAT_ALL) index = 0;
        else { pauseInternal(true); seekTo(0); return; }
        startCurrent();
    }

    void prev() {
        if (queue.isEmpty()) return;
        if (position() > 4000) { seekTo(0); return; }
        index = index > 0 ? index - 1 : queue.size() - 1;
        startCurrent();
    }

    void seekTo(int ms) {
        try {
            if (player != null) player.seekTo(Math.max(0, Math.min(ms, duration())));
        } catch (RuntimeException ignored) {}
        publishState();
        notifyUI();
    }

    private boolean requestFocus() {
        if (focusRequest == null) {
            AudioAttributes attr = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attr)
                    .setOnAudioFocusChangeListener(focusListener)
                    .build();
        }
        return audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void startCurrent() {
        Library.Song s = current();
        if (s == null) return;
        playing = false;
        releasePlayer();
        if (!requestFocus()) {
            publishState(); notifyUI();
            android.widget.Toast.makeText(this, "Audio is in use by another app", android.widget.Toast.LENGTH_LONG).show();
            return;
        }

        player = new MediaPlayer();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
        try {
            player.setDataSource(this, s.uri);
            player.setOnCompletionListener(mp -> {
                if (player != mp) return;
                if (repeat == REPEAT_ONE) startCurrent();
                else next();
            });
            player.setOnPreparedListener(mp -> {
                if (player != mp) return;
                try { mp.start(); } catch (RuntimeException e) { playbackFailed(); return; }
                playing = true;
                Library.recordRecent(getApplicationContext(), s);
                publishMetadata(s);
                publishState();
                updateNotification(s);
                notifyUI();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                if (player == mp) playbackFailed();
                return true;
            });
            player.prepareAsync();
        } catch (IOException | RuntimeException e) {
            playbackFailed();
        }
    }

    private void playbackFailed() {
        playing = false;
        releasePlayer();
        if (focusRequest != null) audio.abandonAudioFocusRequest(focusRequest);
        publishState();
        notifyUI();
        android.widget.Toast.makeText(this, "Could not play this song", android.widget.Toast.LENGTH_LONG).show();
    }

    private void resumeInternal() {
        if (player == null) { startCurrent(); return; }
        if (!requestFocus()) return;
        try {
            player.start();
            playing = true;
            publishState();
            updateNotification(current());
            notifyUI();
        } catch (RuntimeException ignored) {}
    }

    private void pauseInternal(boolean abandonFocus) {
        try {
            if (player != null && player.isPlaying()) player.pause();
        } catch (RuntimeException ignored) {}
        playing = false;
        if (abandonFocus && focusRequest != null) audio.abandonAudioFocusRequest(focusRequest);
        publishState();
        updateNotification(current());
        notifyUI();
    }

    private void releasePlayer() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
    }

    private void publishMetadata(Library.Song s) {
        if (session == null || s == null) return;
        Bitmap art = Library.art(this, s, 256);
        android.media.MediaMetadata.Builder b = new android.media.MediaMetadata.Builder()
                .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, s.title)
                .putString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE, s.title)
                .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                .putString(android.media.MediaMetadata.METADATA_KEY_ALBUM, s.album)
                .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, s.duration);
        if (art != null) b.putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(b.build());
    }

    private void publishState() {
        if (session == null) return;
        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO;
        PlaybackState state = new PlaybackState.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position(), playing ? 1f : 0f)
                .build();
        session.setPlaybackState(state);
    }

    private void updateNotification(Library.Song s) {
        if (s == null) return;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MusicHubActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_music)
                .setContentTitle(s.title)
                .setContentText(s.artist)
                .setContentIntent(open)
                .setOngoing(playing)
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()))
                .build();
        try {
            startForeground(10, n);
        } catch (RuntimeException e) {
            getSystemService(NotificationManager.class).notify(10, n);
        }
    }

    private void notifyUI() {
        main.post(() -> { if (listener != null) listener.onPlaybackChanged(); });
    }
}
