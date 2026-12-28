package app.carhome.launcher;

import org.junit.Test;
import static org.junit.Assert.*;

public class SarthiWakeTest {
    private short[] signal(double start, double slope) {
        short[] pcm = new short[16000];
        double phase = 0;
        for (int i = 0; i < pcm.length; i++) {
            double f = start + slope * i / pcm.length;
            phase += 2 * Math.PI * f / 16000;
            pcm[i] = (short)(9000 * Math.sin(phase) + 3000 * Math.sin(phase * 2));
        }
        return pcm;
    }
    @Test public void featuresAndWarpingAreFiniteAndDistinguishSignals() {
        float[][] a = SarthiWake.features(signal(180, 600));
        float[][] b = SarthiWake.features(signal(900, -500));
        assertTrue(a.length > 90);
        assertEquals(0, SarthiWake.distance(a, a), 1e-6);
        assertTrue(SarthiWake.distance(a, b) > .2);
    }
}
