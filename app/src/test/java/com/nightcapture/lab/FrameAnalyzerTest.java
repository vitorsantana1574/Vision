package com.nightcapture.lab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import org.junit.Test;

public class FrameAnalyzerTest {
    private static final int W = 90, H = 160;

    /** Smooth random texture, value at (x,y) with an integer shift applied. */
    private static float[] scene(double shiftX, double shiftY, float brightness, float noise, long seed) {
        float[] img = new float[W * H];
        Random r = new Random(seed);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                double u = x + shiftX, v = y + shiftY;
                double s = Math.sin(u * 0.21) * Math.cos(v * 0.17) + 0.5 * Math.sin((u + v) * 0.09)
                        + 0.3 * Math.cos(u * 0.05 - v * 0.11);
                img[y * W + x] = (float) Math.max(0, Math.min(1, brightness * (0.5 + 0.3 * s) + noise * r.nextGaussian()));
            }
        return img;
    }

    @Test public void detectsGlobalShift() {
        FrameAnalyzer a = new FrameAnalyzer();
        a.motion(scene(0, 0, 0.6f, 0.01f, 1), W, H);
        // cur(x) = prev(x + d) with d = (6, -4)
        FrameAnalyzer.Motion m = a.motion(scene(6, -4, 0.6f, 0.01f, 2), W, H);
        assertTrue(m.valid);
        assertEquals(6f, m.dx, 1.0f);
        assertEquals(-4f, m.dy, 1.0f);
    }

    @Test public void measuresSubPixelShift() {
        FrameAnalyzer a = new FrameAnalyzer();
        a.motion(scene(0, 0, 0.6f, 0.005f, 11), W, H);
        FrameAnalyzer.Motion m = a.motion(scene(2.5, 0.75, 0.6f, 0.005f, 12), W, H);
        assertTrue(m.valid);
        assertEquals(2.5f, m.dx, 0.3f);
        assertEquals(0.75f, m.dy, 0.3f);
    }

    @Test public void staticSceneHasNoShift() {
        FrameAnalyzer a = new FrameAnalyzer();
        a.motion(scene(0, 0, 0.4f, 0.01f, 3), W, H);
        FrameAnalyzer.Motion m = a.motion(scene(0, 0, 0.4f, 0.01f, 4), W, H);
        assertTrue(m.valid);
        assertEquals(0f, m.dx, 0.6f);
        assertEquals(0f, m.dy, 0.6f);
    }

    @Test public void pureNoiseIsNotTrusted() {
        FrameAnalyzer a = new FrameAnalyzer();
        a.motion(scene(0, 0, 0f, 0.05f, 5), W, H);
        FrameAnalyzer.Motion m = a.motion(scene(0, 0, 0f, 0.05f, 6), W, H);
        assertFalse(m.valid);
        assertEquals(0f, m.dx, 0f);
    }

    @Test public void exposureChangeDoesNotFakeMotion() {
        FrameAnalyzer a = new FrameAnalyzer();
        a.motion(scene(0, 0, 0.4f, 0.005f, 7), W, H);
        FrameAnalyzer.Motion m = a.motion(scene(0, 0, 0.55f, 0.005f, 8), W, H);
        assertEquals(0f, m.dx, 1f);
        assertEquals(0f, m.dy, 1f);
    }

    @Test public void lightClassificationMatchesFieldTests() {
        // ESC01 (no extra light): mean ~3.75/255. ESC02 (extra light): mean ~22/255.
        float[] dark = new float[100], lit = new float[100];
        java.util.Arrays.fill(dark, 3.75f / 255f);
        java.util.Arrays.fill(lit, 22f / 255f);
        assertEquals(FrameAnalyzer.LIGHT_NONE, FrameAnalyzer.stats(dark, 100).light);
        assertEquals(FrameAnalyzer.LIGHT_LOW, FrameAnalyzer.stats(lit, 100).light);
        float[] day = new float[100];
        java.util.Arrays.fill(day, 0.5f);
        assertEquals(FrameAnalyzer.LIGHT_OK, FrameAnalyzer.stats(day, 100).light);
    }

    @Test public void gainRisesSlowlyAndRespectsLimit() {
        FrameAnalyzer a = new FrameAnalyzer();
        float[] img = new float[100];
        java.util.Arrays.fill(img, 0.05f);
        FrameAnalyzer.Stats s = FrameAnalyzer.stats(img, 100);
        a.updateExposure(s, 4f);
        assertTrue("no jump on first frame", a.gain() < 1.5f);
        for (int i = 0; i < 200; i++) a.updateExposure(s, 4f);
        assertEquals(4f, a.gain(), 0.05f);
        assertTrue(a.black() >= 0f && a.black() <= 0.04f);
    }

    @Test public void brightSceneKeepsUnitGain() {
        FrameAnalyzer a = new FrameAnalyzer();
        float[] img = new float[100];
        java.util.Arrays.fill(img, 0.6f);
        FrameAnalyzer.Stats s = FrameAnalyzer.stats(img, 100);
        for (int i = 0; i < 100; i++) a.updateExposure(s, 8f);
        assertEquals(1f, a.gain(), 0.01f);
    }
}
