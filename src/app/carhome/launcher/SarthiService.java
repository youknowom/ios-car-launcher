package app.carhome.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.AssetFileDescriptor;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.ResultReceiver;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Locale;

/** Owns microphone capture, speech and audio focus for the launcher. */
public final class SarthiService extends Service {
    interface Host {
        void sarthiState(String state, String text);
        boolean sarthiAction(SarthiCommand command);
    }
    private static WeakReference<Host> host = new WeakReference<>(null);
    private static SarthiService instance;
    static void attach(Host h) { host = new WeakReference<>(h); }
    static Host currentHost() { return host.get(); }
    static ResultReceiver musicResult() {
        SarthiService s = instance;
        if (s == null) return null;
        s.awaitingMusic = true;
        int request = ++s.musicRequest;
        return new ResultReceiver(s.main) {
            @Override protected void onReceiveResult(int code, Bundle data) {
                if (instance == s && s.awaitingMusic && request == s.musicRequest) s.musicConfirmed(code == 1);
            }
        };
    }
    static void detach(Host h) { if (host.get() == h) host.clear(); }
    static boolean enabled(Context c) { return Store.prefs(c).getBoolean("sarthi_enabled", false); }
    static boolean permitted(Context c) { return c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    static void request(Context c, String action) {
        if (!enabled(c) || !permitted(c)) return;
        try { c.startForegroundService(new Intent(c, SarthiService.class).setAction(action)); }
        catch (RuntimeException e) { Host h = host.get(); if (h != null) h.sarthiState("error", "Microphone service could not start"); }
    }
    static void disable(Context c) { c.stopService(new Intent(c, SarthiService.class)); }
    private final Handler main = new Handler(Looper.getMainLooper());
    private SarthiWake wake;
    private int generation;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady, screen, destroyed, busy, foreground, awaitingMusic;
    private int musicRequest;
    private MediaPlayer player;
    private AudioFocusRequest focus;
    private final ArrayDeque<Line> lines = new ArrayDeque<>();
    private Runnable afterSpeech;
    private int utterance, speechVersion;
    private final AudioAttributes speechAttributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private static final class Line {
        final String file, marathi, english;
        Line(String file, String mr, String en) { this.file = file; marathi = mr; english = en; }
    }
    private boolean mr() { return Store.prefs(this).getBoolean("sarthi_marathi", true); }
    private void state(String state, String text) {
        Host h = host.get(); if (h != null) h.sarthiState(state, text);
    }
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            screen = Intent.ACTION_SCREEN_ON.equals(i.getAction());
            if (!screen) { cancelSession(); state("hidden", ""); }
            else resumeWake();
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        screen = getSystemService(PowerManager.class).isInteractive();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenReceiver, f);
        tts = new TextToSpeech(this, status -> main.post(() -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) {
                tts.setAudioAttributes(speechAttributes);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { main.post(() -> utteranceDone(id)); }
                    @Override public void onError(String id) { main.post(() -> utteranceDone(id)); }
                });
            }
        }));
    }
    private void notification() {
        if (foreground) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("sarthi_mic", "Sarthi microphone", NotificationManager.IMPORTANCE_LOW));
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, HomeActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, "sarthi_mic")
                .setSmallIcon(R.drawable.ic_sarthi_mono).setContentTitle("Sarthi")
                .setContentText("Microphone ready while the display is on")
                .setContentIntent(pi).setOngoing(true);
        startForeground(72, b.build()); foreground = true;
    }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (!enabled(this) || !permitted(this)) { stopSelf(); return START_NOT_STICKY; }
        try { notification(); } catch (RuntimeException e) {
            state("error", "Android blocked microphone service"); stopSelf(); return START_NOT_STICKY;
        }
        String action = i == null ? "refresh" : i.getAction();
        if ("cancel".equals(action)) { cancelSession(); finishSession(); }
        else if ("listen".equals(action)) beginInteraction();
        else if ("enroll".equals(action)) enroll();
        else if (!busy && greetingDue()) greet();
        else if (!busy) {
            resumeWake();
            if (!Store.prefs(this).getBoolean("sarthi_wake_enabled", false) || SarthiWake.count(this) != 3) stopSelf();
        }
        return START_NOT_STICKY;
    }
    private boolean greetingDue() {
        if (!Store.prefs(this).getBoolean("sarthi_greeting", true)) return false;
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        if (Store.prefs(this).getInt("sarthi_greet_boot", -2) == boot) return false;
        Store.prefs(this).edit().putInt("sarthi_greet_boot", boot).apply();
        return true;
    }
    private void greet() {
        String name = Store.prefs(this).getString("sarthi_name", "Omkar").trim();
        if (name.isEmpty()) name = "Omkar";
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String period = hour < 5 ? "night" : hour < 12 ? "morning" : hour < 17 ? "afternoon" : hour < 21 ? "evening" : "night";
        String en = "Good " + period + " " + name + ". Where would you like to go today?";
        String m = "Good " + period + " " + name + ", आज कुठे जायचं आहे?";
        speak(null, new Line("welcome", "Welcome to i20! तुमचा आजचा दिवस चांगला जावो!", "Welcome to i20! Have a good day."),
                new Line(name.equalsIgnoreCase("Omkar") ? period : "", m, en));
    }
    private void stopWake() {
        generation++;
        if (wake != null) { wake.stop(); wake = null; }
    }
    private void resumeWake() {
        if (!busy) stopWake();
        if (destroyed || busy || !screen || !enabled(this) || !permitted(this)
                || !Store.prefs(this).getBoolean("sarthi_wake_enabled", false) || SarthiWake.count(this) != 3) return;
        final int token = generation;
        wake = new SarthiWake(this);
        wake.start(false, new SarthiWake.Listener() {
            public void sample(float[][] f) {}
            public void timeout() {}
            public void detected() { main.post(() -> { if (token == generation && !busy) beginInteraction(); }); }
            public void error(String message) { main.post(() -> { if (token == generation) state("error", message); }); }
        });
    }
    private void enroll() {
        cancelSession(); busy = true;
        state("listening", "Say Hey Sarthi");
        final int token = generation;
        wake = new SarthiWake(this);
        wake.start(true, new SarthiWake.Listener() {
            public void detected() {}
            public void sample(float[][] f) { main.post(() -> {
                if (token != generation) return;
                SarthiWake.save(SarthiService.this, f); busy = false;
                state("done", "Wake sample " + SarthiWake.count(SarthiService.this) + "/3 saved");
                main.postDelayed(() -> { if (!busy) finishSession(); }, 1400);
            }); }
            public void timeout() { main.post(() -> enrollmentFailed(token, "No voice detected. Try again.")); }
            public void error(String m) { main.post(() -> enrollmentFailed(token, m)); }
        });
    }
    private void enrollmentFailed(int token, String message) {
        if (token != generation) return;
        busy = false; state("error", message);
        main.postDelayed(() -> { if (!busy) { state("hidden", ""); resumeWake(); } }, 2000);
    }
    private void beginInteraction() {
        cancelSession(); busy = true;
        state("speaking", "Ha, sanga?");
        speak(this::listen, new Line("wake", "हां, सांगा?", "Yes, go ahead?"));
    }
    private void listen() {
        if (destroyed || !screen || !permitted(this)) { finishSession(); return; }
        state("listening", "Listening…");
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { failure("Speech recognition unavailable"); return; }
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(android.os.Bundle b) {}
                public void onBeginningOfSpeech() {}
                public void onRmsChanged(float rms) { Host h = host.get(); if (h != null) h.sarthiState("level", Float.toString(rms)); }
                public void onBufferReceived(byte[] b) {}
                public void onEndOfSpeech() {}
                public void onEvent(int t, android.os.Bundle b) {}
                public void onPartialResults(android.os.Bundle b) {
                    ArrayList<String> a = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (a != null && !a.isEmpty()) state("listening", a.get(0));
                }
                public void onResults(android.os.Bundle b) {
                    ArrayList<String> a = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    closeRecognizer();
                    SarthiCommand cmd = SarthiCommand.parse(a == null || a.isEmpty() ? "" : a.get(0));
                    if (cmd.kind == SarthiCommand.Kind.UNKNOWN) { unknown(); return; }
                    Host h = host.get();
                    boolean ok = h != null && h.sarthiAction(cmd);
                    if (!ok) { awaitingMusic = false; failure("That action is unavailable"); return; }
                    if (awaitingMusic) {
                        state("speaking", "Opening Music Hub…");
                        int request = musicRequest;
                        main.postDelayed(() -> {
                            if (awaitingMusic && request == musicRequest) musicConfirmed(false);
                        }, 8000);
                        return;
                    }
                    Line line = reply(cmd);
                    state("speaking", mr() ? line.marathi : line.english);
                    speak(() -> done(), line);
                }
                public void onError(int e) {
                    closeRecognizer();
                    if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) unknown();
                    else failure(e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "Microphone permission denied" : "Speech recognition unavailable");
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, mr() ? "mr-IN" : "en-IN")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            recognizer.startListening(i);
        } catch (RuntimeException e) { closeRecognizer(); failure("Speech recognition unavailable"); }
    }
    private Line reply(SarthiCommand c) {
        switch (c.kind) {
            case NAV: case HOME: case WORK: return new Line("map", "मॅप लावत आहे.", "Opening navigation.");
            case PLAY: return new Line("", "म्युझिकला विनंती पाठवली.", "Music playback requested.");
            case UP: return new Line("volume_up", "आवाज वाढवत आहे.", "Volume up.");
            case DOWN: return new Line("volume_down", "आवाज कमी करत आहे.", "Volume down.");
            case MUTE: return new Line("mute", "आवाज बंद केला.", "Muted.");
            case CALL: return new Line("done", "डायलर उघडत आहे.", "Opening the dialer.");
            case GOODBYE: return new Line("goodbye", "पुन्हा भेटू.", "Goodbye.");
            default: return new Line("done", "झालं.", "Done.");
        }
    }
    private void musicConfirmed(boolean ok) {
        awaitingMusic = false;
        if (!ok) { failure("No matching song or playback failed"); return; }
        state("speaking", mr() ? "गाणं लावत आहे." : "Playing music.");
        speak(this::done, new Line("music", "गाणं लावत आहे.", "Playing music."));
    }
    private void unknown() {
        state("speaking", "Samajla nahi, parat sanga na.");
        speak(() -> finishSession(), new Line("unknown", "समजलं नाही, परत सांगा ना.", "I didn't catch that. Please try again."));
    }
    private void failure(String why) {
        state("error", why);
        speak(() -> finishSession(), new Line("", "हे आत्ता उपलब्ध नाही.", "That action is unavailable."));
    }
    private void done() {
        state("done", "Done");
        main.postDelayed(() -> { if (busy) finishSession(); }, 800);
    }
    private void finishSession() {
        busy = false; state("hidden", ""); resumeWake();
        if (!Store.prefs(this).getBoolean("sarthi_wake_enabled", false) || SarthiWake.count(this) != 3) stopSelf();
    }
    private void closeRecognizer() {
        if (recognizer != null) { SpeechRecognizer r = recognizer; recognizer = null; r.destroy(); }
    }
    private void speak(Runnable after, Line... prompts) {
        stopWake();
        stopSpeech();
        busy = true; afterSpeech = after;
        for (Line p : prompts) lines.add(p);
        AudioManager am = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(speechAttributes).setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS) { stopSpeech(); finishSession(); }
                }, main).build();
        if (am.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { focus = null; }
        playNext(0);
    }
    private void playNext(int retries) {
        if (destroyed) return;
        if (lines.isEmpty()) {
            releaseFocus(); Runnable r = afterSpeech; afterSpeech = null;
            if (r != null) r.run(); else finishSession();
            return;
        }
        Line l = lines.peek();
        String text = mr() ? l.marathi : l.english;
        String lang = mr() ? "mr" : "en";
        state("speaking", text);
        if (!l.file.isEmpty()) for (String ext : new String[]{".mp3", ".wav", ".ogg"}) {
            try (AssetFileDescriptor fd = getAssets().openFd("sarthi/" + lang + "/" + l.file + ext)) {
                MediaPlayer p = new MediaPlayer();
                p.setAudioAttributes(speechAttributes);
                p.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                p.setOnCompletionListener(x -> { x.release(); player = null; nextLine(); });
                p.setOnErrorListener((x, a, b) -> { x.release(); player = null; nextLine(); return true; });
                p.prepare(); player = p; p.start();
                if (speed() != 1f) try { p.setPlaybackParams(new android.media.PlaybackParams().setSpeed(speed())); }
                    catch (RuntimeException ignored) {}
                return;
            } catch (Exception ignored) {}
        }
        final int version = speechVersion;
        if (!ttsReady && retries < 10) {
            main.postDelayed(() -> { if (version == speechVersion) playNext(retries + 1); }, 250); return;
        }
        if (ttsReady) {
            Locale locale = Locale.forLanguageTag(mr() ? "mr-IN" : "en-IN");
            if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE && tts.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE) {
                tts.setSpeechRate(speed());
                String id = "sarthi-" + (++utterance);
                if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS) return;
            }
        }
        // The text remains visible when a suitable voice is missing.
        state("error", "Voice unavailable; check Android text-to-speech");
        main.postDelayed(() -> { if (version == speechVersion && !lines.isEmpty()) nextLine(); }, 900);
    }
    private float speed() { return Store.prefs(this).getFloat("sarthi_speed", 1f); }
    private void utteranceDone(String id) { if (!destroyed && id.equals("sarthi-" + utterance) && !lines.isEmpty()) nextLine(); }
    private void nextLine() {
        if (!lines.isEmpty()) lines.remove();
        int version = speechVersion;
        if (!lines.isEmpty()) main.postDelayed(() -> { if (version == speechVersion) playNext(0); }, 450);
        else playNext(0);
    }
    private void releaseFocus() {
        if (focus != null) { getSystemService(AudioManager.class).abandonAudioFocusRequest(focus); focus = null; }
    }
    private void stopSpeech() {
        lines.clear(); afterSpeech = null; utterance++; speechVersion++;
        if (player != null) { player.release(); player = null; }
        if (tts != null) tts.stop();
        releaseFocus();
    }
    private void cancelSession() {
        awaitingMusic = false; musicRequest++;
        stopWake(); closeRecognizer(); stopSpeech(); busy = false;
    }
    @Override public void onDestroy() {
        destroyed = true; instance = null; cancelSession(); main.removeCallbacksAndMessages(null);
        if (tts != null) tts.shutdown();
        unregisterReceiver(screenReceiver); state("hidden", ""); super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
