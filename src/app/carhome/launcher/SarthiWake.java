package app.carhome.launcher;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Offline, speaker-enrolled wake detector. Uses short-time mel cepstra and
 * dynamic time warping. Three recordings are required before listening.
 * This is a local template detector, so accuracy depends on the speaker and cabin.
 */
final class SarthiWake {
    private static final int RATE = 16000, CHUNK = 320, NFFT = 512, BANDS = 24, COEFF = 12;
    private static final String PREFIX = "sarthi_wake_";
    interface Listener {
        void sample(float[][] features);
        void detected();
        void error(String message);
        void timeout();
    }
    private volatile boolean running;
    private volatile AudioRecord recorder;
    private final Context context;
    SarthiWake(Context c) { context = c.getApplicationContext(); }

    static int count(Context c) { return Store.prefs(c).getInt(PREFIX + "count", 0); }
    static void clear(Context c) {
        Store.prefs(c).edit().remove(PREFIX + "0").remove(PREFIX + "1")
                .remove(PREFIX + "2").putInt(PREFIX + "count", 0).apply();
    }
    static void save(Context c, float[][] f) {
        int n = count(c);
        if (n >= 3) return;
        ByteBuffer b = ByteBuffer.allocate(4 + f.length * COEFF * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(f.length);
        for (float[] row : f) for (float x : row) b.putFloat(x);
        Store.prefs(c).edit().putString(PREFIX + n, Base64.encodeToString(b.array(), Base64.NO_WRAP))
                .putInt(PREFIX + "count", n + 1).apply();
    }
    private static List<float[][]> templates(Context c) {
        List<float[][]> out = new ArrayList<>();
        try {
            for (int n = 0; n < count(c); n++) {
                ByteBuffer b = ByteBuffer.wrap(Base64.decode(Store.prefs(c).getString(PREFIX + n, ""), Base64.DEFAULT))
                        .order(ByteOrder.LITTLE_ENDIAN);
                int len = b.getInt();
                if (len < 15 || len > 260 || b.remaining() != len * COEFF * 4) return new ArrayList<>();
                float[][] f = new float[len][COEFF];
                for (float[] row : f) for (int j = 0; j < COEFF; j++) row[j] = b.getFloat();
                out.add(f);
            }
        } catch (RuntimeException e) { out.clear(); }
        return out;
    }

    void start(boolean enrollment, Listener listener) {
        if (running) return;
        running = true;
        new Thread(() -> capture(enrollment, listener), "Sarthi wake").start();
    }
    void stop() {
        running = false;
        AudioRecord r = recorder;
        if (r != null) try { r.stop(); } catch (IllegalStateException ignored) {}
    }
    private void capture(boolean enrollment, Listener listener) {
        AudioRecord r = null;
        float[][] result = null;
        String error = null;
        boolean timedOut = false;
        try {
            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Microphone permission denied");
            List<float[][]> models = templates(context);
            if (!enrollment && models.size() != 3) return;
            if (!running) return;
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) throw new IllegalStateException("Microphone format unavailable");
            r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 8));
            recorder = r;
            if (r.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Microphone unavailable");
            r.startRecording();
            short[] block = new short[CHUNK];
            ArrayDeque<short[]> pre = new ArrayDeque<>();
            List<short[]> utterance = new ArrayList<>();
            double noise = 180;
            int voiced = 0, quiet = 0, frames = 0;
            boolean active = false;
            while (running) {
                int n = r.read(block, 0, block.length);
                if (n <= 0) { if (running) throw new IllegalStateException("Microphone read failed"); break; }
                frames++;
                double energy = 0;
                for (int j = 0; j < n; j++) energy += (double) block[j] * block[j];
                energy = Math.sqrt(energy / n);
                boolean speech = energy > Math.max(380, noise * 2.8);
                if (!active) {
                    if (!speech) noise = noise * .97 + Math.min(energy, 900) * .03;
                    pre.addLast(Arrays.copyOf(block, n));
                    if (pre.size() > 10) pre.removeFirst();
                    voiced = speech ? voiced + 1 : 0;
                    if (voiced >= 2) {
                        utterance.addAll(pre); pre.clear(); active = true; quiet = 0;
                    } else if (enrollment && frames > 300) { timedOut = true; break; }
                } else {
                    utterance.add(Arrays.copyOf(block, n));
                    quiet = speech ? 0 : quiet + 1;
                    if (quiet >= 22 || utterance.size() >= 125) {
                        int end = Math.max(0, utterance.size() - Math.max(0, quiet - 4));
                        int length = 0;
                        for (int j = 0; j < end; j++) length += utterance.get(j).length;
                        if (length >= RATE * .35 && length <= RATE * 2.5) {
                            short[] pcm = new short[length];
                            int pos = 0;
                            for (int j = 0; j < end; j++) {
                                short[] part = utterance.get(j);
                                System.arraycopy(part, 0, pcm, pos, part.length); pos += part.length;
                            }
                            float[][] f = features(pcm);
                            if (enrollment || matches(f, models)) { result = f; break; }
                        }
                        utterance.clear(); active = false; voiced = quiet = 0;
                        if (enrollment) { timedOut = true; break; }
                    }
                }
            }
        } catch (RuntimeException e) { if (running) error = e.getMessage() == null ? "Microphone unavailable" : e.getMessage(); }
        finally {
            recorder = null;
            if (r != null) { try { r.stop(); } catch (IllegalStateException ignored) {} r.release(); }
        }
        boolean notify = running;
        running = false;
        if (!notify) return;
        if (error != null) listener.error(error);
        else if (timedOut) listener.timeout();
        else if (result != null) { if (enrollment) listener.sample(result); else listener.detected(); }
    }

    private static boolean matches(float[][] f, List<float[][]> models) {
        if (f.length < 20 || models.size() != 3) return false;
        double spread = 0, best = Double.MAX_VALUE;
        for (int i = 0; i < models.size(); i++) {
            float[][] a = models.get(i);
            if (f.length < a.length * .65 || f.length > a.length * 1.55) continue;
            best = Math.min(best, distance(f, a));
            for (int j = 0; j < i; j++) spread = Math.max(spread, distance(a, models.get(j)));
        }
        return best < Math.max(.58, Math.min(1.30, spread * 1.20));
    }
    static double distance(float[][] a, float[][] b) {
        double[] prev = new double[b.length + 1], cur = new double[b.length + 1];
        Arrays.fill(prev, Double.POSITIVE_INFINITY); prev[0] = 0;
        for (int i = 1; i <= a.length; i++) {
            Arrays.fill(cur, Double.POSITIVE_INFINITY);
            int lo = Math.max(1, (int) (i * (double) b.length / a.length) - 18);
            int hi = Math.min(b.length, (int) (i * (double) b.length / a.length) + 18);
            for (int j = lo; j <= hi; j++) {
                double d = 0;
                for (int k = 0; k < COEFF; k++) { double x = a[i-1][k] - b[j-1][k]; d += x*x; }
                cur[j] = d / COEFF + Math.min(prev[j-1], Math.min(prev[j], cur[j-1]));
            }
            double[] t = prev; prev = cur; cur = t;
        }
        return Math.sqrt(prev[b.length] / Math.max(a.length, b.length));
    }

    /** FFT power spectrum, mel filter bank and a 12-coefficient DCT. */
    static float[][] features(short[] pcm) {
        int frames = Math.max(1, 1 + (pcm.length - 400) / 160);
        float[][] out = new float[frames][COEFF];
        double[] re = new double[NFFT], im = new double[NFFT], power = new double[NFFT/2+1], mel = new double[BANDS];
        int[] bins = new int[BANDS + 2];
        double maxMel = 2595 * Math.log10(1 + 7600.0 / 700);
        for (int i = 0; i < bins.length; i++)
            bins[i] = Math.min(NFFT/2, (int) ((NFFT + 1) * (700 * (Math.pow(10, maxMel*i/(BANDS+1)/2595) - 1)) / RATE));
        for (int t = 0; t < frames; t++) {
            Arrays.fill(re, 0); Arrays.fill(im, 0);
            for (int j = 0; j < 400 && t*160+j < pcm.length; j++) {
                int n = t*160+j;
                double x = pcm[n] - .97 * (n > 0 ? pcm[n-1] : 0);
                re[j] = x * (.54 - .46 * Math.cos(2 * Math.PI * j / 399));
            }
            for (int i = 1, j = 0; i < NFFT; i++) {
                int bit = NFFT >> 1;
                for (; (j & bit) != 0; bit >>= 1) j ^= bit;
                j ^= bit;
                if (i < j) { double x = re[i]; re[i] = re[j]; re[j] = x; }
            }
            for (int len = 2; len <= NFFT; len <<= 1) {
                double wr0 = Math.cos(-2*Math.PI/len), wi0 = Math.sin(-2*Math.PI/len);
                for (int i = 0; i < NFFT; i += len) {
                    double wr = 1, wi = 0;
                    for (int j = 0; j < len/2; j++) {
                        int a = i+j, b = a+len/2;
                        double tr = wr*re[b]-wi*im[b], ti = wr*im[b]+wi*re[b];
                        re[b] = re[a]-tr; im[b] = im[a]-ti; re[a] += tr; im[a] += ti;
                        double w = wr*wr0-wi*wi0; wi = wr*wi0+wi*wr0; wr = w;
                    }
                }
            }
            for (int i = 0; i < power.length; i++) power[i] = re[i]*re[i]+im[i]*im[i];
            for (int m = 0; m < BANDS; m++) {
                int l = bins[m], c = bins[m+1], h = bins[m+2];
                double sum = 0;
                for (int j = l; j < c; j++) sum += power[j] * (j-l)/(double)Math.max(1,c-l);
                for (int j = c; j < h; j++) sum += power[j] * (h-j)/(double)Math.max(1,h-c);
                mel[m] = Math.log(Math.max(1, sum));
            }
            for (int k = 0; k < COEFF; k++) {
                double sum = 0;
                for (int m = 0; m < BANDS; m++) sum += mel[m] * Math.cos(Math.PI*(k+1)*(m+.5)/BANDS);
                out[t][k] = (float) sum;
            }
        }
        for (int k = 0; k < COEFF; k++) {
            double mean = 0, variance = 0;
            for (float[] row : out) mean += row[k] / frames;
            for (float[] row : out) variance += (row[k]-mean)*(row[k]-mean)/frames;
            double sd = Math.max(1, Math.sqrt(variance));
            for (float[] row : out) row[k] = (float) ((row[k]-mean)/sd);
        }
        return out;
    }
}
